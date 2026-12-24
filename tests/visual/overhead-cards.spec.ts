import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, pickRtsTool, tapV } from "../shared/combat/overhead";
import { PROJECT, PROJECT_POINT, RESIZE } from "../shared/combat/rts-fixtures";
import { SET_UP_GATE } from "../shared/combat/rts-gate";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { waitForPresent } from "../shared/ui/book-cards";
import { mustCommand } from "../shared/ui/world-ui";
import { commissionAll } from "../shared/colony/commission";

const DOCK = "folkways.window.folkways_dock";
const MENU = "folkways.window.folkways_menu";
const CARD_BODY = "folkways.card.body";
const KEY_ENTER = 257;
const KEY_ESCAPE = 256;

// A finished building of the colony's, standing on these blocks: what a pattern or a blueprint leaves behind.
const RAISE_BUILDING = defineTask<{ colony: string; x: number; y: number; z: number }, string>({
  name: "folkways.visual.overhead-cards.raise-building", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Building", "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.Marks", "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.world.api.WorldPos", "net.minecraft.core.BlockPos", "net.minecraft.core.Direction",
      "net.minecraft.nbt.CompoundTag", "net.minecraft.world.level.block.Blocks",
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround", "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.level.block.BedBlock", "net.minecraft.world.level.block.state.properties.BedPart",
    ],
    body: `
var a = Args.of(ctx);
var server = ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(a.string("colony"))).orElseThrow();
var anchor = new BlockPos((int) a.integer("x"), (int) a.integer("y"), (int) a.integer("z"));
var cells = new ArrayList<BlockPos>();
for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) for (int dy = 0; dy < 2; dy++) {
    var at = anchor.offset(dx, dy, dz);
    level.setBlockAndUpdate(at, Blocks.BRICKS.defaultBlockState());
    cells.add(at);
}
Buildings.completed(colony, new Building(UUID.randomUUID(), "pattern:folkways_core:test/workshop",
    new CompoundTag(), "Workshop", WorldPos.of(level, anchor), Direction.NORTH, cells, Marks.EMPTY,
    level.getGameTime()));
var foot = anchor.above(2).east().south();
var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
level.setBlockAndUpdate(foot.east(), bed.setValue(BedBlock.PART, BedPart.HEAD));
var facility = ColonyGround.hold(level, colony, ResourceLocation.parse("folkways_vanilla:bed"), foot).orElseThrow();
return facility.id().toString();
`,
  }),
});

// The rest of a colony about the gate: a farm field and a storage chest, each a facility of its
// own with a card to wear.
const FURNISH = defineTask<{ colony: string; player: string; farm: { min: Vec; max: Vec }; chest: Vec }, boolean>({
  name: "folkways.visual.overhead-cards.furnish", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts",
      "io.github.izakyl.folkways.core.front.engine.colony.ColonySettings",
      "io.github.izakyl.folkways.core.front.engine.colony.MemberToggle", "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation", "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var a = Args.of(ctx);
var server = ctx.server();
var level = server.overworld();
var player = server.getPlayerList().getPlayerByName(a.string("player"));
var colony = Colonies.of(server, UUID.fromString(a.string("colony"))).orElseThrow();
var farm = a.object("farm");
ZoneDrafts.zone(level, colony, ResourceLocation.parse("folkways_vanilla:farm"), farm.blockPos("min"), farm.blockPos("max"),
    ColonySettings.empty()).orElseThrow();
var chest = a.blockPos("chest");
level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
var held = MemberToggle.toggleAt(level, colony, chest, player);
if (held.refusal().isPresent()) {
    throw new IllegalStateException(held.refusal().get().key());
}
return true;
`,
  }),
});

type Vec = { x: number; y: number; z: number };

// What the client was told of the colony's zones and cards, for a failure to say what was missing.
const TOLD = defineTask<void, Record<string, unknown>>({
  name: "folkways.visual.overhead-cards.told", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ColonyHighlightState"],
    body: `
var notes = ColonyHighlightState.class.getDeclaredField("NOTES");
notes.setAccessible(true);
var control = ColonyHighlightState.class.getDeclaredField("CONTROL_NOTES");
control.setAccessible(true);
return Map.of("zones", ColonyHighlightState.zones().stream().map(zone -> zone.delegation().toString()).toList(),
    "build", String.valueOf(notes.get(null)), "control", String.valueOf(control.get(null)));
`,
  }),
});

// Brings the view from above round to look at a spot, from the distance it stands off by.
const LOOK_AT = defineTask<{ at: Vec }, boolean>({
  name: "folkways.visual.overhead-cards.look-at", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead"],
    body: `Overhead.lookAt(Args.of(ctx).vec3("at")); return true;`,
  }),
});


// Opens the card window of the unit of this name the command view knows.
const OPEN_CARD_WINDOW = defineTask<{ name: string }, boolean>({
  name: "folkways.visual.overhead-cards.open-card-window", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.card.client.CardWindow",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var name = Args.of(ctx).string("name");
for (var unit : ClientUnits.units()) {
  if (unit.name().getString().equals(name) && unit.owner().isPresent()) {
    CardWindow.open(unit.owner().get(), unit.id());
    return true;
  }
}
return false;`,
  }),
});

// Where control mode's marks stand, in GUI pixels.
const MARKS = defineTask<void, { edge: boolean; controls: boolean; x: number; y: number }[]>({
  name: "folkways.visual.overhead-cards.marks", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMarks"],
    body: `
var out = new ArrayList<Object>();
for (var mark : ControlMarks.shown()) {
  out.add(Map.of("edge", mark.edge(), "controls", mark.controls(), "x", mark.x(), "y", mark.y()));
}
return out;`,
  }),
});


async function standingCard(client: MinecraftClient, timeoutMs = 8_000, window = DOCK) {
  const until = Date.now() + timeoutMs;
  for (;;) {
    const elements = await panelElements(client);
    const dock = elements.find(element => element.id === window && element.visible);
    const body = elements.find(element => element.id === CARD_BODY && element.visible);
    if (dock && body) {
      return { dock, body, elements };
    }
    if (Date.now() > until) {
      throw new Error(`no standing card: ${elements.filter(element => element.id).map(element => element.id).join(", ")}`);
    }
    await frames(client, 4);
  }
}

/**
 * Waits for the card standing beside the facility seen where `where` projects it: centred over it, or under it, never
 * on it. Selecting a facility centres the camera on it, so where it is seen is asked again each frame.
 */
async function standsBeside(client: MinecraftClient, where: () => Promise<{ x: number; y: number }>) {
  let stood = await standingCard(client);
  let at = await where();
  for (const until = Date.now() + 8_000; Date.now() < until; stood = await standingCard(client), at = await where()) {
    if (Math.abs(stood.dock.x + stood.dock.width / 2 - at.x) < 24) {
      break;
    }
    await frames(client, 4);
  }
  expect(Math.abs(stood.dock.x + stood.dock.width / 2 - at.x), "the card stands centred over the facility")
    .toBeLessThan(24);
  expect(at.y < stood.dock.y || at.y > stood.dock.y + stood.dock.height,
    "the card stands over the facility, or under it where there is no room, never on it").toBe(true);
  expect(stood.dock.width, "the card standing beside a facility is compact").toBeLessThanOrEqual(170);
  return { ...stood, at };
}

/** Waits for the menu opened beside the facility seen at `at`: close by it, never over it. */
async function menuBeside(client: MinecraftClient, at: { x: number; y: number }) {
  const stood = await standingCard(client, 8_000, MENU);
  const menu = stood.dock;
  const dx = Math.max(menu.x - at.x, 0, at.x - (menu.x + menu.width));
  const dy = Math.max(menu.y - at.y, 0, at.y - (menu.y + menu.height));
  expect(Math.hypot(dx, dy), "the menu stands by the facility").toBeLessThan(60);
  expect(menu.width, "the menu is compact").toBeLessThanOrEqual(240);
  return stood;
}

/** How far a point on the screen stands from the middle of the 1280x720 view at GUI scale 2. */
const offCentre = (at: { x: number; y: number }) => Math.hypot(at.x - 320, at.y - 180);

const has = (elements: any[], id: string) => elements.some(element => element.id === id && element.visible);

test("view from above: each mode wears its info cards, and a facility picked stands its compact card beside it",
  async ({}, testInfo) => {
    test.setTimeout(BUDGET.heavy);
    const id = newRunId();
    const run = new VisualRun("overhead-cards");
    let pair: E2EPair | undefined;
    try {
      pair = await launchPair({
        config: "blockwright.toml#visual-overhead",
        server: { instance: `visual-overhead-cards-server-${id}`, trace: tracePath("visual", "overhead-cards-server") },
        client: { instance: `visual-overhead-cards-client-${id}`, trace: tracePath("visual", "overhead-cards-client") },
      });
      const { server, client } = pair;
      const player = await waitForGroundedPlayer(server);
      const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
      await mustCommand(server, "gamerule doMobSpawning false");
      await mustCommand(server, "gamerule doDaylightCycle false");
      await mustCommand(server, "time set noon");
      await layFloor(server, { x: origin.x - 16, z: origin.z - 10 }, { x: origin.x + 16, z: origin.z + 20 },
        origin.y, "minecraft:smooth_stone", 8);
      const { colony } = await foundBookColony(server, client, player.name, origin, 1);
      // A house with a bed on its roof, a gate, a farm field, a storage chest and a well still to be built.
      const site = { x: origin.x - 2, y: origin.y, z: origin.z + 6 };
      const house = await server.run(RAISE_BUILDING, { colony, ...site });
      expect(house).toMatch(/^[0-9a-f-]{36}$/);
      const gate = { x: origin.x + 6, y: origin.y, z: origin.z + 12, colony };
      expect(await server.run(SET_UP_GATE, gate)).toBe(true);
      const farm = { min: { x: origin.x - 7, y: origin.y, z: origin.z + 1 }, max: { x: origin.x - 4, y: origin.y, z: origin.z + 4 } };
      const chest = { x: origin.x + 2, y: origin.y, z: origin.z + 9 };
      expect(await server.run(FURNISH, { colony, player: player.name, farm, chest })).toBe(true);
      const well = await commissionAll(server, colony, [{ pattern: "folkways_vanilla:nordic/well", name: "Well",
        min: { x: origin.x + 8, y: origin.y, z: origin.z + 1 }, max: { x: origin.x + 14, y: origin.y, z: origin.z + 7 } }]);
      expect(well.said[0]?.filed, `the well is filed: ${well.said[0]?.said}`).toBe(true);
      await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z - 2.5} 0 0`);
      await tick.sprint(server, 40);
      await client.run(RESIZE, { width: 1280, height: 720, scale: 2 });
      await client.run(QUIET_TOASTS);

      await tapV(client);
      await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
      const overview = { x: origin.x + 1, y: origin.y, z: origin.z + 6 };
      await client.run(LOOK_AT, { at: overview });
      await input.scroll(client, { at: { x: 320, y: 180 }, yOffset: 1, count: 1 });
      // Every facility's card has come: the fields', and the gate's reading for the control mode.
      await expect.poll(async () => {
        await tick.sprint(server, 10);
        await frames(client, 3);
        const told = await client.run(TOLD);
        return (told.zones as string[]).length > 0 && String(told.control).includes("Gate open");
      }, { timeout: 30_000, message: "the colony's cards reach the client" }).toBe(true);
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      // Building, every facility wears what its build side tells: a field its yield, a house its room, a site its work.
      await run.shot(client, "build-info", { subject: "Build mode: every facility wears its build side's information",
        worldState: { mode: "build" }, hard: true });

      // Building, a facility clicked stands its settings beside it, small, and the camera comes round to it.
      // The door's leaf, closed along the west of its block.
      const leaf = { at: { x: gate.x + 0.1, y: gate.y + 1.5, z: gate.z + 0.5 } };
      const door = await client.run(PROJECT_POINT, leaf);
      await input.click(client, { x: Math.round(door.x), y: Math.round(door.y) });
      await tick.sprint(server, 10);
      const beside = await standsBeside(client, () => client.run(PROJECT_POINT, leaf));
      let stood: Awaited<ReturnType<typeof standingCard>> = beside;
      await expect.poll(async () => {
        await frames(client, 3);
        stood = await standingCard(client);
        return has(stood.elements, "folkways.card.choice.shell");
      }, { message: "building, the gate's card holds its settings" }).toBe(true);
      expect(has(stood.elements, "folkways.card.button.open"), "its commands are the control mode's").toBe(false);
      expect(has(stood.elements, "folkways.card.readout.lever"), "what it tells is worn, not stood").toBe(false);
      expect(offCentre(beside.at), `the click brings the gate to the middle of the view, from ${Math.round(offCentre(door))}px off`)
        .toBeLessThan(Math.min(40, offCentre(door)));
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "build-control", { subject: "Build mode: the gate's settings stand beside it",
        worldState: { mode: "build", facility: "gate" }, hard: true });
      // A picker it opens over the view stands on the same dark glass as every desk window.
      await clickElement(client, { id: "folkways.card.choice.shell.open" });
      await waitForElement(client, { id: "folkways.choice.cancel" });
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "build-control-picker", { subject: "Build mode: a picker opened from the standing card, on the plate",
        worldState: { mode: "build", facility: "gate", picker: "shell" }, hard: true });
      await clickElement(client, { id: "folkways.choice.cancel" });
      await frames(client, 3);
      await input.key(client, { keyCode: KEY_ESCAPE });
      await frames(client, 4);

      await client.run(LOOK_AT, { at: overview });
      await frames(client, 4);
      if (process.env.OVERHEAD_CARDS_INSPECTOR !== "0") {
        await inspect(server, client, run, origin);
      }

      // In control mode every facility it can work wears a mark, and the pointer over one tells its card in a line.
      await pickRtsTool(client);
      await client.run(LOOK_AT, { at: overview });
      await tick.sprint(server, 25);
      await frames(client, 6);
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "control-info", { subject: "Control mode: every facility worked from above wears a mark",
        worldState: { mode: "control" }, hard: true });

      // The pointer over a mark tells its card in a line beside it.
      const marks = await client.run(MARKS);
      const hovered = marks.find(mark => !mark.edge && !mark.controls) ?? marks.find(mark => !mark.edge);
      expect(hovered, "control mode marks the colony's facilities").toBeDefined();
      await input.move(client, { x: Math.round(hovered!.x), y: Math.round(hovered!.y) });
      await frames(client, 4);
      await run.shot(client, "control-hover", { subject: "Control mode: the pointer over a mark tells its card in a line",
        worldState: { mode: "control", hover: true }, hard: true });

      // Clicked, the gate opens its menu beside it, its commands with their hotkeys, above every card of the world.
      const at = await client.run(PROJECT, { ...gate, y: gate.y + 1, entity: "" });
      await input.click(client, at, { button: "left" });
      await waitForPresent(server, client, "folkways.card.button.open");
      stood = await menuBeside(client, at);
      expect(has(stood.elements, "folkways.card.choice.shell"), "its settings are building's").toBe(false);
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "control-card", { subject: "Control mode: the gate's menu stands beside its mark",
        worldState: { mode: "control", facility: "gate" }, hard: true });

      // Walled off from the camera, the gate keeps its menu open over the wall, its mark faint behind it.
      await mustCommand(server, `fill ${gate.x - 4} ${gate.y} ${gate.z - 2} ${gate.x + 3} ${gate.y + 4} ${gate.z - 2} minecraft:stone_bricks`);
      await tick.sprint(server, 5);
      await frames(client, 6);
      stood = await menuBeside(client, at);
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "control-card-hidden", { subject: "Control mode: a gate hidden behind a wall keeps its menu on top",
        worldState: { mode: "control", facility: "gate", hidden: true }, hard: true });

      // The gate's whole card in a window of its own over the view, on the same plate as its menu.
      await input.key(client, { keyCode: KEY_ESCAPE });
      await frames(client, 4);
      expect(await client.run(OPEN_CARD_WINDOW, { name: "North gate" }), "the gate's card window opens").toBe(true);
      await waitForPresent(server, client, "folkways.card.window");
      await waitForPresent(server, client, CARD_BODY);
      await tick.sprint(server, 10);
      await frames(client, 6);
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 3);
      await run.shot(client, "card-window", { subject: "The gate's card in a window of its own over the view",
        worldState: { mode: "control", facility: "gate", window: true }, hard: true });
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });

/** Picks the farm, draws a box, and hands it over with Enter from the inspector, which then gives way. */
async function inspect(server: any, client: MinecraftClient, run: VisualRun, origin: { x: number; y: number; z: number }) {
  await screen.clickWidget(client, { label: "Food & farming" });
  await frames(client, 4);
  await screen.clickWidget(client, { label: "Farm" });
  await frames(client, 4);
  const from = await client.run(PROJECT, { x: origin.x + 4, y: origin.y, z: origin.z + 4, entity: "" });
  const corner = { x: origin.x + 7, y: origin.y, z: origin.z + 8 };
  const to = await client.run(PROJECT, { ...corner, entity: "" });
  await input.click(client, { x: Math.round(from.x), y: Math.round(from.y) });
  await tick.sprint(server, 3);
  await input.click(client, { x: Math.round(to.x), y: Math.round(to.y) });
  await tick.sprint(server, 3);
  await frames(client, 6);
  const until = Date.now() + 8_000;
  let inspector;
  let shown: any[] = [];
  for (;;) {
    shown = await panelElements(client);
    inspector = shown.find(element => element.id === "folkways.inspector.confirm" && element.visible);
    if (inspector || Date.now() > until) {
      break;
    }
    await frames(client, 4);
  }
  expect(inspector, "a whole box opens the inspector beside the drawing").toBeTruthy();
  const dock = shown.find(element => element.id === DOCK && element.visible);
  const marked = await client.run(PROJECT, { ...corner, entity: "" });
  expect(Math.abs(dock!.x + dock!.width / 2 - marked.x), "the inspector follows the last marked corner")
    .toBeLessThan(30);
  const ask = shown.find(element => element.id === "folkways.inspector.offer.folkways_assistant:ask" && element.visible);
  expect(ask, "the assistant's hand-over stands in the inspector's title bar").toBeTruthy();
  expect(ask!.x + ask!.width, "it stands left of the close button, inside the dock").toBeLessThan(dock!.x + dock!.width);
  expect(ask!.y, "it stands in the title bar, above the inspector's body").toBeLessThan(inspector.y);
  const labels = (await screen.widgets(client)).map((widget: any) => widget.label);
  expect(labels, "the drawing bar gives way to the inspector").not.toContain("Discard");
  await input.move(client, { x: 2, y: 2 });
  await run.shot(client, "inspector", { subject: "The inspector of a farm being drawn, standing beside the drawing", worldState: { kind: "farm" }, hard: true });
  await input.key(client, { keyCode: KEY_ENTER });
  await tick.sprint(server, 20);
  await frames(client, 6);
  const handed = await panelElements(client);
  expect(handed.some(element => element.id === "folkways.inspector.confirm" && element.visible),
    "the inspector gives way once the farm is handed over").toBe(false);
  // Handed over, the new field stands its settings beside it, as a field clicked while building does.
  await standingCard(client);
  await input.move(client, { x: 2, y: 2 });
  await frames(client, 3);
  await run.shot(client, "inspector-handed", { subject: "The view from above once the farm is handed over: its settings stand beside it", worldState: { kind: "farm" }, hard: true });
  await input.key(client, { keyCode: KEY_ESCAPE });
  await frames(client, 4);
}
