import { expect, test, type TestInfo } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { waitForElement } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { PREPARE_RESIDENTS, type Vec } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const FREE = ["Port", "Left", "Gearbox", "Right", "Starboard"];
const HOUSED = ["Pump 1", "Pump 2", "Pump 3", "Pump 4"];
const ALL = [...FREE, ...HOUSED];

type Mark = { id: string; name: string; edge: boolean; controls: boolean; open: boolean; hidden: boolean; x: number;
  y: number };
type Menu = { id: string; title: string; displayed: boolean; left: number; top: number; right: number; bottom: number };

const overlap = (one: Menu, other: Menu) =>
  one.left < other.right && other.left < one.right && one.top < other.bottom && other.top < one.bottom;

// Control mode from above: every facility worked there wears a mark; a click on one opens its menu beside it, which
// stays open as others open, until a menu opened over it closes it. Escape closes the last opened; an open menu's
// facility off the screen is marked at the edge, and that marker brings the camera back.
test("overhead marks open menus that stay, close those a new one would cover, and mark the edge", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `overhead-menus-server-${run}` },
      client: { instance: `overhead-menus-client-${run}` },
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

    const marks = async () => {
      await frames(client, 3);
      return client.run(MARKS, {});
    };
    const menus = async () => {
      await frames(client, 3);
      return client.run(MENUS, {});
    };
    const mark = async (name: string) => {
      const found = (await marks()).find(one => one.name === name && !one.edge);
      expect(found, `${name} is marked`).toBeDefined();
      return found!;
    };
    const open = async () => (await menus()).filter(menu => menu.displayed).map(menu => menu.title);

    // Every facility wears a mark that says it can be worked, and nothing else stands over the world for it.
    await expect.poll(async () => {
      const shown = await marks();
      return ALL.filter(name => shown.some(one => one.name === name && !one.edge && one.controls)).length;
    }, { timeout: 20_000 }).toBe(ALL.length);
    await shoot(client, testInfo, "marks");

    // The pointer over a mark tells its card in one line.
    const port = await mark("Port");
    await input.move(client, { x: port.x, y: port.y });
    await frames(client, 5);
    await shoot(client, testInfo, "mark-hover");

    // A click opens its menu beside the mark: its words and its controls.
    await input.click(client, { x: port.x, y: port.y }, { button: "left" });
    await expect.poll(open).toEqual(["Port"]);
    await waitForElement(client, { id: "folkways.card.choice.gear.low" });
    const portMenu = (await menus()).find(menu => menu.title === "Port")!;
    expect(Math.min(Math.abs(portMenu.left - port.x), Math.abs(portMenu.right - port.x)),
      "the menu stands by its mark").toBeLessThan(24);
    await input.move(client, { x: 4, y: 360 });
    await shoot(client, testInfo, "menu-one");

    // A click on the ground keeps it open; another mark opens a second menu beside the first.
    await input.click(client, { x: 640, y: 650 }, { button: "left" });
    await frames(client, 5);
    expect(await open()).toEqual(["Port"]);
    const starboard = await mark("Starboard");
    await input.click(client, { x: starboard.x, y: starboard.y }, { button: "left" });
    await expect.poll(open).toEqual(["Port", "Starboard"]);
    await input.move(client, { x: 4, y: 360 });
    await shoot(client, testInfo, "menu-two");

    // Opening the rest, one after another, each whose mark no menu covers: a menu never stands over another, so a new
    // one closes those it would cover.
    let opened = 2;
    for (const name of ["Left", "Gearbox", "Right", ...HOUSED]) {
      const at = await mark(name);
      const shown = (await menus()).filter(menu => menu.displayed);
      if (at.open || shown.some(menu => menu.left - 4 <= at.x && at.x < menu.right + 4 && menu.top - 4 <= at.y
          && at.y < menu.bottom + 4)) {
        continue;
      }
      await input.click(client, { x: at.x, y: at.y }, { button: "left" });
      await expect.poll(async () => (await open()).at(-1), { message: `${name} opened` }).toBe(name);
      opened++;
      const now = (await menus()).filter(menu => menu.displayed);
      for (const one of now) {
        for (const other of now) {
          if (one !== other) {
            expect(overlap(one, other), `${one.title} and ${other.title} overlap`).toBe(false);
          }
        }
      }
    }
    const crowded = await open();
    expect(crowded.length, "some menus gave way").toBeLessThan(opened);
    await input.move(client, { x: 4, y: 360 });
    await shoot(client, testInfo, "menus-crowded");

    // Escape closes the menu opened last, and only it.
    await input.key(client, { keyCode: 256 });
    await expect.poll(open).toEqual(crowded.slice(0, -1));

    // A click on an open menu's mark closes it.
    const last = crowded.at(-2)!;
    const lastMark = await mark(last);
    await input.click(client, { x: lastMark.x, y: lastMark.y }, { button: "left" });
    await expect.poll(open).toEqual(crowded.slice(0, -2));

    // Off the screen, an open menu's facility is marked at the edge, and the marker brings the camera back.
    const kept = crowded.slice(0, -2);
    await client.run(LOOK_AT, { x: site.x + 120, y: site.y, z: site.z });
    let edge: Mark | undefined;
    await expect.poll(async () => {
      edge = (await marks()).find(one => one.edge && kept.includes(one.name));
      return edge !== undefined;
    }).toBe(true);
    expect((await menus()).filter(menu => menu.displayed)).toEqual([]);
    await shoot(client, testInfo, "menus-edge");
    await input.click(client, { x: edge!.x, y: edge!.y }, { button: "left" });
    await expect.poll(async () => (await open()).length).toBe(kept.length);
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

const MARKS = defineTask<Record<string, never>, Mark[]>({
  name: "folkways.overhead-menus.marks", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMarks",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var out = new ArrayList<Object>();
for (var mark : ControlMarks.shown()) {
  var row = new HashMap<String, Object>();
  row.put("id", mark.id().toString());
  row.put("name", ClientUnits.unit(mark.id()).map(unit -> unit.name().getString()).orElse(""));
  row.put("edge", mark.edge()); row.put("controls", mark.controls()); row.put("open", mark.open());
  row.put("hidden", mark.hidden()); row.put("x", mark.x()); row.put("y", mark.y());
  out.add(row);
}
return out;`,
  }),
});

const MENUS = defineTask<Record<string, never>, Menu[]>({
  name: "folkways.overhead-menus.menus", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMenus"],
    body: `
var out = new ArrayList<Object>();
for (var menu : ControlMenus.shown()) {
  var row = new HashMap<String, Object>();
  row.put("id", menu.id().toString()); row.put("title", menu.title()); row.put("displayed", menu.displayed());
  row.put("left", menu.left()); row.put("top", menu.top()); row.put("right", menu.right());
  row.put("bottom", menu.bottom());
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

