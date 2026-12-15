import { expect, test, type TestInfo } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, selectElement, waitForElement } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { PREPARE_RESIDENTS, type Vec } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const DOCK = "folkways.window.folkways_dock";
const FREE = ["Port", "Left", "Gearbox", "Right", "Starboard"];
const HOUSED = ["Pump 1", "Pump 2", "Pump 3", "Pump 4"];

type Hit = { kind: "facility" | "group" | "edge"; id: string; name: string };
type Shown = Hit & { tier: string; members: number; more: number; dimmed: boolean; left: number; top: number;
  right: number; bottom: number };

// The readings of control mode from above: five facilities in a row, and four more inside a building, which fold
// into one card until it is opened. Selecting dims the rest; a shift-click adds a tab to the dock; a selected
// facility off the screen is marked at the edge, and the marker brings the camera back.
test("overhead readings fold by building, dim beside a selection, tab the dock and mark the edge", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `overhead-readings-server-${run}` },
      client: { instance: `overhead-readings-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    for (const command of ["difficulty peaceful", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
      "time set noon"]) {
      await mustCommand(server, command);
    }
    await layFloor(server, { x: origin.x - 16, z: origin.z - 10 }, { x: origin.x + 16, z: origin.z + 24 }, origin.y);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    expect(await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 1 })).toHaveLength(1);
    const site = { ...origin, z: origin.z + 10, colony };
    await server.run(SET_UP, site);
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    await openRtsTool(client);
    await tick.sprint(server, 40);

    const shown = async () => {
      await frames(client, 3);
      return client.run(SHOWN, {});
    };
    const centre = (card: Shown) => ({ x: (card.left + card.right) / 2, y: (card.top + card.bottom) / 2 });
    const named = (cards: Shown[], name: string) => cards.find(card => card.name === name);

    // Every facility is shown or counted, and the building's four fold into one card.
    await expect.poll(async () => {
      const cards = await shown();
      const group = cards.find(card => card.kind === "group");
      const free = FREE.filter(name => named(cards, name)).length;
      return { group: group?.members, free, more: cards.reduce((sum, card) => sum + card.more, 0) };
    }, { timeout: 20_000 }).toEqual({ group: 4, free: 5, more: 0 });
    await shoot(client, testInfo, "readings-folded");
    let cards = await shown();
    for (const one of cards) {
      for (const other of cards) {
        if (one !== other) {
          expect(one.left < other.right && other.left < one.right && one.top < other.bottom && other.top < one.bottom,
            `${one.name} and ${other.name} overlap`).toBe(false);
        }
      }
    }

    // A click on the group's card opens it: a heading and each of its readings.
    await input.click(client, centre(cards.find(card => card.kind === "group")!), { button: "left" });
    await expect.poll(async () => {
      const opened = await shown();
      return { headings: opened.filter(card => card.kind === "group").length,
        housed: HOUSED.filter(name => named(opened, name)).length + opened.reduce((sum, card) => sum + card.more, 0) };
    }).toEqual({ headings: 1, housed: 4 });
    await shoot(client, testInfo, "readings-opened");

    // Selecting one dims the rest, which stay on the screen.
    cards = await shown();
    await input.click(client, centre(named(cards, "Port")!), { button: "left" });
    await waitForElement(client, { id: DOCK });
    await waitForElement(client, { text: "Port" });
    await expect.poll(async () => {
      const dimmed = await shown();
      return FREE.filter(name => name !== "Port").every(name => named(dimmed, name)?.dimmed === true);
    }).toBe(true);
    await shoot(client, testInfo, "readings-selected");

    // A shift-click adds another to the selection, a tab of the dock; the tabs switch its card.
    cards = await shown();
    await input.click(client, centre(named(cards, "Starboard")!), { button: "left", modifiers: ["shift"] });
    await waitForElement(client, { id: "folkways.dock.tab.2" });
    await waitForElement(client, { text: "Starboard" });
    await clickElement(client, { id: "folkways.dock.tab.1" });
    await expect.poll(async () => selectElement(await panelElements(client), { id: "folkways.dock.tab.1" })
      ?.classes?.includes("folkways_chosen")).toBe(true);
    await shoot(client, testInfo, "readings-tabs");

    // Off the screen, the shown facility's card gives way to a marker at the edge for the selection, which brings the
    // camera back.
    await client.run(LOOK_AT, { x: site.x + 120, y: site.y, z: site.z });
    let edge: Shown | undefined;
    await expect.poll(async () => {
      edge = (await shown()).find(card => card.kind === "edge" && ["Port", "Starboard"].includes(card.name));
      return edge !== undefined;
    }).toBe(true);
    expect(selectElement(await panelElements(client), { id: DOCK })?.displayed ?? false).toBe(false);
    await shoot(client, testInfo, "readings-edge");
    await input.click(client, centre(edge!), { button: "left" });
    await expect.poll(async () => named(await shown(), "Gearbox") !== undefined).toBe(true);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function shoot(client: E2EPair["client"], testInfo: TestInfo, name: string) {
  const path = testInfo.outputPath(`${name}.png`);
  await media.screenshot(client, { path, hideGui: false });
  await testInfo.attach(name, { path, contentType: "image/png" });
}

// Five levers in a row, and four inside a finished building, each a facility whose control side reads its lever.
const SET_UP = defineTask<Vec & { colony: string }, boolean>({
  name: "folkways.overhead-readings.set-up", side: "server",
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos", "net.minecraft.core.Direction",
      "net.minecraft.nbt.CompoundTag", "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.LeverBlock", "net.minecraft.world.level.block.state.properties.AttachFace",
      "io.github.izakyl.folkways.core.build.Building", "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.Marks", "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
      "io.github.izakyl.folkways.core.world.api.WorldPos"],
    body: `
var args = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
int x = (int) args.integer("x"), y = (int) args.integer("y"), z = (int) args.integer("z");
var lever = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR);
var sites = new LinkedHashMap<String, BlockPos>();
var free = List.of("Port", "Left", "Gearbox", "Right", "Starboard");
for (int side = -2; side <= 2; side++) {
  sites.put(free.get(side + 2), new BlockPos(x + side, y, z));
}
var housed = new ArrayList<BlockPos>();
for (int at = 0; at < 4; at++) {
  var pos = new BlockPos(x - 6 + at % 2 * 2, y, z + 6 + at / 2 * 2);
  sites.put("Pump " + (at + 1), pos);
  housed.add(pos);
}
var cells = new ArrayList<BlockPos>();
for (int dx = -1; dx <= 3; dx++) for (int dz = -1; dz <= 3; dz++) {
  cells.add(new BlockPos(x - 6 + dx, y, z + 6 + dz));
}
Buildings.completed(colony, new Building(UUID.randomUUID(), "pattern:folkways_core:test/pumphouse", new CompoundTag(),
  "Pumphouse", WorldPos.of(level, new BlockPos(x - 7, y, z + 5)), Direction.NORTH, cells, Marks.EMPTY,
  level.getGameTime()));
for (var entry : sites.entrySet()) {
  var pos = entry.getValue();
  level.setBlockAndUpdate(pos, lever);
  var data = Map.of(
    "name", entry.getKey(),
    "extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", level.dimension().location().toString()),
      "min", List.of(pos.getX(), y, pos.getZ()), "max", List.of(pos.getX(), y, pos.getZ())))),
    "controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(0, 0, 0))),
    "parameters", Map.of("gear", "low"),
    "ui", Map.of("card", Map.of("control", List.of(Map.of("readout", "lever", "as", "light", "label", "Running"),
      Map.of("choice", "gear", "label", "Gear", "icon", "minecraft:repeater", "options", List.of("low", "high"),
        "labels", List.of("Low", "High"))))));
  var problems = facilities.apply(facilities.preview(entry.getKey(), Optional.of(data)));
  if (!problems.isEmpty()) {
    throw new IllegalStateException(problems.toString());
  }
}
return true;`,
  }),
});

const SHOWN = defineTask<Record<string, never>, Shown[]>({
  name: "folkways.overhead-readings.shown", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlReadings",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var out = new ArrayList<Object>();
for (var card : ControlReadings.shown()) {
  String kind;
  UUID id;
  if (card.hit() instanceof ControlReadings.Hit.Facility facility) {
    kind = "facility"; id = facility.id();
  } else if (card.hit() instanceof ControlReadings.Hit.Group group) {
    kind = "group"; id = group.id();
  } else {
    kind = "edge"; id = ((ControlReadings.Hit.Edge) card.hit()).id();
  }
  String name = ClientUnits.unit(id).map(unit -> unit.name().getString()).orElse("");
  var row = new HashMap<String, Object>();
  row.put("kind", kind); row.put("id", id.toString()); row.put("name", name); row.put("tier", card.tier());
  row.put("members", card.members()); row.put("more", card.more()); row.put("dimmed", card.dimmed());
  row.put("left", card.left()); row.put("top", card.top()); row.put("right", card.right());
  row.put("bottom", card.bottom());
  out.add(row);
}
return out;`,
  }),
});

const LOOK_AT = defineTask<Vec, boolean>({
  name: "folkways.overhead-readings.look-at", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.world.phys.Vec3"],
    body: `var a = Args.of(ctx); Overhead.lookAt(new Vec3(a.number("x"), a.number("y"), a.number("z"))); return true;`,
  }),
});

