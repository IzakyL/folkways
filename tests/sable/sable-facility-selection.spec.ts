import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { waitForElement } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { driveShip } from "../shared/colony/sable-probe";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { PROJECT } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { aboard } from "../shared/harness/stage";
import { mustCommand } from "../shared/ui/world-ui";

const BUTTON = { id: "folkways.card.button.ready" };

test("RTS zooms aboard and selects a facility before and after its Sable deck moves", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  const stage = aboard();
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: stage.config,
      server: { instance: `sable-facility-server-${run}` },
      client: { instance: `sable-facility-client-${run}` },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    await layFloor(server, { x: origin.x - 12, z: origin.z - 10 }, { x: origin.x + 16, z: origin.z + 22 }, origin.y);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    const deck = { ...origin, y: origin.y + 2, z: origin.z + 11 };
    await stage.lay(server, {
      min: { x: deck.x - 1, y: deck.y + 1, z: deck.z - 1 },
      max: { x: deck.x + 1, y: deck.y + 3, z: deck.z + 1 },
    });
    const structure = stage.structure!;
    await server.run(SET_UP_FACILITY, { colony, structure });
    // Stand along the rear edge so the initial 45 degree centre ray meets the deck beyond the player.
    const stand = stage.stand({ x: deck.x + 1.5, y: deck.y + 1, z: deck.z - 0.5 });
    await mustCommand(server, `tp ${player.name} ${stand.x} ${stand.y} ${stand.z} 0 0`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    await openRtsTool(client);
    await tick.sprint(server, 20);
    await frames(client, 5);

    // Orbit and wheel zoom must keep the pivot on the visible deck, even though the blocks live in a remote plot.
    const before = await client.run(CAMERA);
    await input.scroll(client, { at: { x: before.x, y: before.y }, yOffset: 1 });
    await frames(client, 5);
    const zoomed = await client.run(CAMERA);
    expect(zoomed.focus.x).toBeCloseTo(stand.x, 1);
    expect(zoomed.focus.y).toBeCloseTo(deck.y + 1, 1);
    expect(zoomed.focus.z).toBeGreaterThan(deck.z - 1);
    expect(zoomed.focus.z).toBeLessThan(deck.z + 2);
    expect(zoomed.distance).toBeCloseTo(before.distance - 4, 1);

    const at = await client.run(PROJECT, { ...deck, entity: "" });
    await input.click(client, { x: at.x, y: at.y }, { button: "left" });
    await waitForElement(client, BUTTON);
    // A single icon must not squeeze the number off a facility's title.
    const caption = await waitForElement(client, { text: "载人舱 01" });
    expect(caption?.contentWidth).toBeGreaterThanOrEqual(await client.run(TITLE_WIDTH));
    await input.key(client, { keyCode: 256 });

    const move = await driveShip(server, structure, { x: 6, y: 1, z: 0 }, ticks => tick.sprint(server, ticks));
    expect(move.end.x - move.start.x).toBeGreaterThan(5);
    await tick.sprint(server, 10);
    await frames(client, 10);
    const movedDeck = {
      x: deck.x + Math.round(move.end.x - move.start.x),
      y: deck.y + Math.round(move.end.y - move.start.y),
      z: deck.z + Math.round(move.end.z - move.start.z),
      entity: "",
    };
    const moved = await client.run(PROJECT, movedDeck);
    await input.click(client, { x: moved.x, y: moved.y }, { button: "left" });
    await waitForElement(client, BUTTON);
    await input.key(client, { keyCode: 256 });
    await waitForElement(client, BUTTON, { state: "absent" });
    // Selecting the facility recentres the overhead camera. Its old screen position is now empty ground.
    await frames(client, 5);
    const centre = await client.run(PROJECT, movedDeck);
    // A menu opens from a click on its facility or mark only; a box over the deck picks troops, not the facility.
    await input.drag(client, {
      from: { x: centre.x - 18, y: centre.y - 18 },
      to: { x: centre.x + 18, y: centre.y + 18 },
      steps: 8, button: "left",
    });
    await frames(client, 10);
    await waitForElement(client, BUTTON, { state: "absent" });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

const TITLE_WIDTH = defineTask<void, number>({
  name: "folkways.sable-facility-selection.title-width", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    body: `return Minecraft.getInstance().font.width("载人舱 01");`,
  }),
});

const CAMERA = defineTask<void, {
  x: number; y: number; distance: number; focus: { x: number; y: number; z: number };
}>({
  name: "folkways.sable-facility-selection.camera", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.client.Minecraft"],
    body: `
var mc = Minecraft.getInstance();
var camera = Overhead.camera().orElseThrow();
var focus = Overhead.looksAt(mc).orElseThrow();
return Map.of("x", mc.getWindow().getGuiScaledWidth() / 2, "y", mc.getWindow().getGuiScaledHeight() / 2,
    "distance", camera.position().distanceTo(focus), "focus", Map.of("x", focus.x, "y", focus.y, "z", focus.z));
`,
  }),
});

const SET_UP_FACILITY = defineTask<{ colony: string; structure: string }, boolean>({
  name: "folkways.sable-facility-selection.install", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.facility.api.DefinitionCodec",
      "io.github.izakyl.folkways.core.facility.api.FacilityExtent",
      "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
      "io.github.izakyl.folkways.core.facility.api.Routines",
      "io.github.izakyl.folkways.core.facility.api.Routine",
      "io.github.izakyl.folkways.core.plan.api.Refinement",
      "net.minecraft.resources.ResourceLocation",
    ],
    body: `
var args = Args.of(ctx);
var server = ctx.server();
var colony = Colonies.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
var extent = FacilityExtent.structure(server.overworld(), UUID.fromString(args.string("structure"))).orElseThrow();
String name = "载人舱 01";
var ready = ResourceLocation.parse("folkways_core:e2e_deck_ready");
Routines.register(new Routine() {
    public ResourceLocation id() { return ready; }
    public Optional<Refinement.Change> expand(Call call) { return Optional.empty(); }
});
var data = Map.of("name", name, "extent", DefinitionCodec.extent(extent),
  "routines", Map.of("ready", Map.of("use", ready.toString())),
  "triggers", Map.of("ready", Map.of("kind", "manual", "routine", "ready")),
  "ui", Map.of("card", Map.of("control", List.of(Map.of("button", "ready", "icon", "minecraft:oak_boat")))));
var problems = facilities.apply(facilities.preview(name, Optional.of(data)));
if (!problems.isEmpty()) {
    throw new IllegalStateException(problems.toString());
}
return true;`,
  }),
});
