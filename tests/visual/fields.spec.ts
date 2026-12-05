import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { tryCommand, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BIND_COLONY, runColonyTask } from "../shared/colony/colony-tasks";
import { DISTRICT_CAMERA, DISTRICT_PROJECT, pressButton } from "../shared/colony/district-tool";
import { layFloor, tapV } from "../shared/combat/overhead";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";

const BOOK_ITEM = "folkways_core:colony_book";
const KEY_F8 = 297;

type Field = { index: number; kind: string; samples: number; positive: number; negative: number; lens: number };

// The heatmap the client last drew from: which field it was told, how many samples above and below zero, and which
// field the view from above has chosen (its lens is kept apart from the first-person shortcut).
const FIELD = defineTask<void, Field>({
  name: "folkways.visual.fields.seen", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.engine.net.LookAtSnapshotPacket", "io.github.izakyl.folkways.core.world.api.Fields"],
    body: `
var state = Class.forName("io.github.izakyl.folkways.core.front.client.ColonyLookState");
var latestField = state.getDeclaredField("latest");
latestField.setAccessible(true);
var latest = (LookAtSnapshotPacket) latestField.get(null);
var lensMethod = Class.forName("io.github.izakyl.folkways.core.front.client.Lens").getDeclaredMethod("field");
lensMethod.setAccessible(true);
int lens = (int) lensMethod.invoke(null);
if (latest == null) {
    return Map.of("index", -1, "kind", "", "samples", 0, "positive", 0, "negative", 0, "lens", lens);
}
int positive = 0, negative = 0;
for (var sample : latest.field()) {
    if (sample.value() > 0.05F) positive++;
    if (sample.value() < -0.05F) negative++;
}
var kinds = Fields.all();
String kind = latest.fieldIndex() >= 0 && latest.fieldIndex() < kinds.size() ? kinds.get(latest.fieldIndex()).name() : "";
return Map.of("index", latest.fieldIndex(), "kind", kind, "samples", latest.field().size(),
    "positive", positive, "negative", negative, "lens", lens);
`,
  }),
});

test("heatmaps: Comfort and Safety over pleasant and grim ground, from above and with F8 in first person", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("fields");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "fields-server"), instance: `visual-fields-server-${runId}` },
      client: { trace: tracePath("visual", "fields-client"), instance: `visual-fields-client-${runId}` },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const grounded = await waitForGroundedPlayer(server);
    const at = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    await tryCommand(server, "gamerule doMobSpawning false");
    await tryCommand(server, "gamerule doDaylightCycle false");
    await tryCommand(server, "time set noon");
    await layFloor(server, { x: at.x - 30, z: at.z - 34 }, { x: at.x + 30, z: at.z + 6 }, at.y, "minecraft:smooth_stone", 8);
    // Two plots 18 blocks apart, so their fields (8 blocks each way) never meet: a reading corner of bookshelves,
    // flower pots and carpet to the west, a yard of composters, cobwebs and workbenches to the east. Lanterns light
    // only the west plot, so Safety reads lit there and dark over the yard.
    const centre = { x: at.x, y: at.y, z: at.z - 16 };
    const west = { x: centre.x - 9, z: centre.z };
    const east = { x: centre.x + 9, z: centre.z };
    const commands: string[] = [];
    for (let dx = -2; dx <= 2; dx++) {
      for (let dz = -2; dz <= 2; dz++) {
        const pleasant = (dx + dz) % 3 === 0 ? "minecraft:bookshelf" : (dx + dz) % 3 === 1 || (dx + dz) % 3 === -2
          ? "minecraft:potted_red_tulip" : "minecraft:red_carpet";
        const grim = (dx + dz) % 3 === 0 ? "minecraft:composter" : (dx + dz) % 3 === 1 || (dx + dz) % 3 === -2
          ? "minecraft:cobweb" : "minecraft:crafting_table";
        commands.push(`setblock ${west.x + dx} ${at.y} ${west.z + dz} ${pleasant}`);
        commands.push(`setblock ${east.x + dx} ${at.y} ${east.z + dz} ${grim}`);
      }
    }
    for (const [dx, dz] of [[-4, -4], [4, -4], [-4, 4], [4, 4]]) {
      commands.push(`setblock ${west.x + dx} ${at.y} ${west.z + dz} minecraft:lantern`);
    }
    for (const command of commands) {
      await tryCommand(server, command);
    }
    await tryCommand(server, `tp ${grounded.name} ${at.x + 0.5} ${at.y} ${at.z + 3.5} 180 0`);
    await tryCommand(server, `item replace entity ${grounded.name} weapon.mainhand with ${BOOK_ITEM}`);
    await tick.sprint(server, 5);
    await runColonyTask(server, BIND_COLONY, { player: grounded.name });

    // Waits until the client has drawn the wanted field with samples on both sides as asked.
    const settle = async (index: number, want: { positive: boolean; negative: boolean }) => {
      let seen: Field | undefined;
      for (let attempt = 0; attempt < 30; attempt++) {
        await tick.sprint(server, 10);
        await frames(client, 15);
        seen = await client.run(FIELD, undefined);
        if (seen.index === index && seen.samples > 0 && (seen.positive > 0) === want.positive
          && (seen.negative > 0) === want.negative) {
          break;
        }
      }
      return seen!;
    };
    const park = async () => {
      const seen = await client.run(DISTRICT_PROJECT, { points: [] });
      await input.move(client, { x: Math.round(seen.width / 2), y: 4 });
      await frames(client, 3);
    };

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await client.run(DISTRICT_CAMERA, { at: { x: centre.x + 0.5, y: centre.y, z: centre.z + 0.5 }, yaw: 180, pitch: 70, distance: 34 });
    await client.run(QUIET_TOASTS);

    await pressButton(client, "Comfort");
    const comfort = await settle(1, { positive: true, negative: true });
    expect(comfort.kind, `the Comfort field reached the client: ${JSON.stringify(comfort)}`).toBe("comfort");
    expect(comfort.lens, "the view from above has Comfort chosen").toBe(1);
    expect(comfort.positive, "comfortable ground about the reading corner").toBeGreaterThan(0);
    expect(comfort.negative, "uncomfortable ground about the yard").toBeGreaterThan(0);
    run.note("comfort", comfort);
    await park();
    await run.shot(client, "01-comfort", {
      subject: "Comfort heatmap from above: green over the bookshelves, flower pots and carpet, red over the composters, cobwebs and workbenches",
      worldState: { lens: "comfort", ...comfort }, hard: true,
    });
    const [lensButton] = (await screen.widgets(client)).filter(widget => widget.label === "Comfort");
    await input.move(client, { x: Math.round(lensButton.x + lensButton.width / 2), y: Math.round(lensButton.y + lensButton.height / 2) });
    await frames(client, 10);
    await run.shot(client, "02-comfort-tooltip", {
      subject: "The Comfort lens button's tooltip over the heatmap",
      worldState: { lens: "comfort" }, hard: true,
    });

    await pressButton(client, "Safety");
    const safety = await settle(0, { positive: true, negative: false });
    expect(safety.kind, `the Safety field reached the client: ${JSON.stringify(safety)}`).toBe("safety");
    expect(safety.positive, "lit, safe ground about the lanterns").toBeGreaterThan(0);
    expect(safety.negative, "Safety never goes below zero").toBe(0);
    expect(safety.samples - safety.positive, "unlit ground over the yard reads as no safety").toBeGreaterThan(0);
    run.note("safety", safety);
    await park();
    await run.shot(client, "03-safety", {
      subject: "Safety heatmap from above: blue about the lanterns of the west plot, fading out over the unlit yard",
      worldState: { lens: "safety", ...safety }, hard: true,
    });
    // Leave the view on Comfort, to show the first-person shortcut does not move it.
    await pressButton(client, "Comfort");
    await settle(1, { positive: true, negative: true });
    await tapV(client);
    await expect.poll(async () => (await screen.current(client))?.className ?? "", { timeout: 8_000 }).not.toContain("Overhead");

    // First person, standing between the plots: the shortcut samples the ground about the player, out to 8 blocks.
    await tryCommand(server, `tp ${grounded.name} ${centre.x + 0.5} ${at.y} ${centre.z + 5.5} 180 30`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    const sequence: Field[] = [];
    for (let press = 0; press < 3; press++) {
      await input.key(client, { keyCode: KEY_F8, action: "press" });
      await input.key(client, { keyCode: KEY_F8, action: "release" });
      const want = press === 0 ? 0 : press === 1 ? 1 : -1;
      let seen: Field;
      if (want >= 0) {
        seen = await settle(want, want === 1 ? { positive: true, negative: true } : { positive: true, negative: false });
        expect(seen.index, `F8 press ${press + 1} shows ${want === 0 ? "Safety" : "Comfort"}: ${JSON.stringify(seen)}`).toBe(want);
        expect(seen.samples, "first-person samples reached the client").toBeGreaterThan(0);
        expect(seen.positive, "the first-person field reads above zero toward the west plot").toBeGreaterThan(0);
        if (want === 1) {
          expect(seen.negative, "and below zero toward the yard").toBeGreaterThan(0);
        }
      } else {
        await tick.sprint(server, 20);
        await frames(client, 20);
        seen = await client.run(FIELD, undefined);
        expect(seen.index, `a third F8 turns the Comfort shortcut off: ${JSON.stringify(seen)}`).not.toBe(1);
      }
      sequence.push(seen);
      await run.shot(client, `0${4 + press}-first-person-f8-${press + 1}`, {
        subject: want === 0 ? "First person, F8 once: the Safety field about the player, lit toward the west plot's lanterns"
          : want === 1 ? "First person, F8 twice: the Comfort field, green west and red east"
          : "First person, F8 a third time: the shortcut is off again (the book's box gesture may still show its default)",
        worldState: { f8: press + 1, ...seen }, hard: true,
      });
    }
    run.note("f8-sequence", sequence);
    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await frames(client, 5);
    expect((await client.run(FIELD, undefined)).lens, "the view from above kept Comfort through the F8 presses").toBe(1);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});
