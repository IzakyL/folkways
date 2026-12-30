import { combat } from "../../platforms/combat";
import { hasSeatBlocks } from "../../platforms/create";
import { java } from "../../platforms/java";
import { rules } from "../../platforms/game-rules";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, hoverElement, panelElements, selectElement, waitForElement } from "../../ldlib2";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool, pickBuildMode } from "../../shared/combat/overhead";
import { PREPARE_RESIDENTS, PROJECT, PROJECT_POINT, type Vec } from "../../shared/combat/rts-fixtures";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";
import { SET_UP_GATE, SET_EDGE_SCROLL, READ_HOTKEYS, IS_PICKING_TARGET, SERVER_IMPORTS, GATE_SCENE } from "../../shared/combat/rts-gate";

const FACILITY = "folkways.card.";
const OPEN = { id: FACILITY + "button.open" };
const CLOSE = { id: FACILITY + "button.close" };
const TARGET = { id: FACILITY + "target.pick" };
const NIGHT = { id: FACILITY + "toggle.night" };
const CREW = "folkways.rts.facility.crew";

test("RTS facility card opens and closes a gate with both camera layouts; building, its settings are set", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `rts-facility-server-${run}` },
      client: { instance: `rts-facility-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    for (const command of ["difficulty peaceful", rules.noMobSpawning, rules.fixedTime,
      "time set noon"]) {
      await mustCommand(server, command);
    }
    await layFloor(server, { x: origin.x - 16, z: origin.z - 10 }, { x: origin.x + 16, z: origin.z + 24 }, origin.y);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    expect(await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 1 })).toHaveLength(1);
    const gate = { ...origin, z: origin.z + 10, colony };
    await server.run(SET_UP_GATE, gate);
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
    await client.run(SET_EDGE_SCROLL, { enabled: false });
    await tick.sprint(server, 10);
    await frames(client, 10);
    await openRtsTool(client);
    await tick.sprint(server, 20);
    await frames(client, 5);

    const at = await client.run(PROJECT, { ...gate, y: gate.y + 1, entity: "" });
    await input.click(client, { x: at.x, y: at.y }, { button: "left" });
    // The gate's menu opens beside its mark.
    await waitForElement(client, { id: "folkways.window.folkways_menu" });
    await waitForElement(client, OPEN);

    const card = () => panelElements(client);
    async function waitForGate(routine: string, open: boolean) {
      await expect.poll(async () => {
        await tick.sprint(server, 15);
        await frames(client, 3);
        const elements = await card();
        const gateState = await server.run(READ_GATE, gate);
        return {
          lever: gateState.lever, door: gateState.door, night: gateState.night,
          completed: gateState.completed,
          disabled: selectElement(elements, open ? OPEN : CLOSE)?.active === false,
          other: selectElement(elements, open ? CLOSE : OPEN)?.active === true,
        };
      }, { timeout: 45_000 }).toEqual({
        lever: open, door: open, night: open, completed: routine, disabled: true, other: true,
      });
    }

    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      return selectElement(await card(), CLOSE)?.active;
    }).toBe(false);
    expect(selectElement(await card(), OPEN)?.active).toBe(true);
    // The control card holds the gate's commands alone, keyed from the first slot; its settings are building's.
    const elements = await card();
    const rows = [OPEN, CLOSE, NIGHT, TARGET].map(selector => selectElement(elements, selector)!);
    for (const [i, row] of rows.entries()) {
      expect(row.x).toBe(rows[0].x);
      expect(row.width).toBe(rows[0].width);
      expect(row.height).toBeLessThan(20);
      expect(row.width).toBeGreaterThan(row.height * 2);
      if (i > 0) expect(row.y).toBeGreaterThanOrEqual(rows[i - 1].y + rows[i - 1].height);
    }
    expect(await client.run(READ_HOTKEYS)).toEqual(["R", "T", "Y", "U"]);
    expect(selectElement(await card(), { id: FACILITY + "choice.shell" }), "its settings are not on it").toBeUndefined();
    await input.key(client, { keyCode: 82 });
    await waitForGate("open", true);

    await clickElement(client, NIGHT);
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      const reading = await server.run(READ_GATE, gate);
      return { night: reading.night, chosen: selectElement(await card(), NIGHT)?.classes?.includes("folkways_chosen") };
    }).toEqual({ night: false, chosen: false });

    await client.run(SET_EDGE_SCROLL, { enabled: true });
    await frames(client, 5);
    expect(await client.run(READ_HOTKEYS)).toEqual(["Q", "W", "E", "R"]);
    await input.key(client, { keyCode: 87 });
    await waitForGate("close", false);

    const worldPoint = (dx: number) => client.run(PROJECT, { ...gate, x: gate.x + dx, entity: "" });
    await clickElement(client, TARGET);
    expect(await client.run(IS_PICKING_TARGET)).toBe(true);
    await input.key(client, { keyCode: 256 });
    expect(await client.run(IS_PICKING_TARGET)).toBe(false);
    expect(selectElement(await card(), TARGET)).toBeDefined();

    await clickElement(client, TARGET);
    await input.click(client, await worldPoint(3), { button: "left" });
    expect(await client.run(IS_PICKING_TARGET)).toBe(false);
    async function waitForTargetRun(open: boolean) {
      await expect.poll(async () => {
        await tick.sprint(server, 15);
        await frames(client, 3);
        const { lever, door, completed } = await server.run(READ_GATE, gate);
        return { lever, door, completed };
      }, { timeout: 45_000 }).toEqual({ lever: open, door: open, completed: "pick" });
    }
    await waitForTargetRun(true);
    await input.click(client, await worldPoint(-3), { button: "right" });
    await waitForTargetRun(false);

    // A pool: a click goes through the water to its bed, or stops at the surface when the target says so.
    await mustCommand(server, `fill ${gate.x + 1} ${gate.y} ${gate.z - 3} ${gate.x + 6} ${gate.y} ${gate.z + 4} minecraft:stone`);
    await mustCommand(server, `fill ${gate.x + 2} ${gate.y} ${gate.z - 2} ${gate.x + 5} ${gate.y} ${gate.z + 3} minecraft:water`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    await input.click(client, await worldPoint(3), { button: "right" });
    await waitForTargetRun(true);
    await server.run(STOP_AT_WATER, gate);
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      return client.run(STOPS_AT_WATER);
    }).toBe(true);
    await input.click(client, await worldPoint(3), { button: "right" });
    await waitForTargetRun(false);

    // Without posts the card has no crew group. A seat post gives it one: Board calls a resident to the post,
    // Disembark sends it back to work, and the release setting is kept on the facility.
    expect(selectElement(await card(), { id: CREW })).toBeUndefined();
    if (hasSeatBlocks()) {
      await server.run(ADD_POST, gate);
      await waitForElement(client, { id: CREW });
      const crew = async () => {
        await tick.sprint(server, 10);
        await frames(client, 3);
        return server.run(READ_CREW, gate);
      };
      expect(await crew()).toEqual({ posts: 1, staffed: 0, releaseIdle: false });
      const crewCommand = async (command: string) => {
        await hoverElement(client, { id: CREW });
        const row = { id: CREW + "." + command };
        await waitForElement(client, row);
        await clickElement(client, row);
        await waitForElement(client, row, { state: "absent" });
      };
      await crewCommand("board");
      await expect.poll(async () => (await crew()).staffed, { timeout: 60_000 }).toBe(1);
      await hoverElement(client, { id: CREW });
      await expect.poll(async () => selectElement(await card(), { id: CREW + ".disembark" })?.active).toBe(true);
      await frames(client, 5);
      await media.screenshot(client, { path: testInfo.outputPath("shots", "facility-crew-group.png") });
      await crewCommand("disembark");
      await expect.poll(async () => (await crew()).staffed, { timeout: 30_000 }).toBe(0);
      await crewCommand("release_idle");
      await expect.poll(async () => (await crew()).releaseIdle).toBe(true);
    }

    // Building, the gate clicked stands its settings beside it instead.
    await pickBuildMode(client);
    await frames(client, 5);
    // Building, a click opens the card of the block it lands on: the door's leaf, closed along the west of its block.
    const leaf = await client.run(PROJECT_POINT, { at: { x: gate.x + 0.1, y: gate.y + 1.5, z: gate.z + 0.5 } });
    await input.click(client, { x: leaf.x, y: leaf.y }, { button: "left" });
    // The card stands small: the shell is picked from a list its button opens.
    await waitForElement(client, { id: FACILITY + "choice.shell.open" });
    expect(selectElement(await card(), OPEN), "the gate's commands are the control mode's").toBeUndefined();
    await clickElement(client, { id: FACILITY + "choice.shell.open" });
    await waitForElement(client, { text: "Explosive" });
    await clickElement(client, { text: "Explosive" });
    await clickElement(client, { text: "Confirm" });
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      return (await server.run(READ_GATE, gate)).shell;
    }).toBe("he");
    await clickElement(client, { id: FACILITY + "number.charges.increase" });
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      const { shell, charges } = await server.run(READ_GATE, gate);
      return { shell, charges };
    }).toEqual({ shell: "he", charges: 2 });
    await clickElement(client, { id: FACILITY + "number.charges.decrease" });
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      return (await server.run(READ_GATE, gate)).charges;
    }).toBe(1);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

const READ_GATE = defineTask<Vec & { colony: string }, {
  lever: boolean; door: boolean; night: boolean; shell: string; charges: number; completed: string;
}>({
  name: "folkways.rts-facility-card.read-gate", side: "server",
  source: javaTask({ imports: SERVER_IMPORTS, body: GATE_SCENE + `
var view = facilities.read(name).orElseThrow();
var parameters = (Map<?, ?>) view.data().get("parameters");
return Map.of("shell", parameters.get("shell"), "charges", parameters.get("charges"),
  "lever", level.getBlockState(lever).getValue(LeverBlock.POWERED),
  "door", level.getBlockState(door).getValue(DoorBlock.OPEN),
  "completed", view.recent().filter(result -> result.ending().equals("done")).map(result -> result.routine()).orElse(""),
  "night", view.triggers().get("night"));
` }),
});

// A create seat west of the lever becomes an on-demand post of the gate.
const STOP_AT_WATER = defineTask<Vec & { colony: string }, boolean>({
  name: "folkways.rts-facility-card.stop-at-water", side: "server",
  source: javaTask({ imports: SERVER_IMPORTS, body: GATE_SCENE + `
var data = new LinkedHashMap<String, Object>(facilities.read(name).orElseThrow().data());
var card = (Map<?, ?>) ((Map<?, ?>) data.get("ui")).get("card");
var control = new ArrayList<Object>();
for (var element : (List<?>) card.get("control")) {
  control.add(((Map<?, ?>) element).containsKey("target")
    ? Map.of("target", "pick", "pick", "ground", "default", true, "through_liquids", false) : element);
}
data.put("ui", Map.of("card", Map.of("build", card.get("build"), "control", control)));
var problems = facilities.apply(facilities.preview(name, Optional.of(data)));
if (!problems.isEmpty()) {
  throw new IllegalStateException(problems.toString());
}
return true;
` }),
});

// The card the client picks by, which hears of a changed facility a little later.
const STOPS_AT_WATER = defineTask<void, boolean>({
  name: "folkways.rts-facility-card.stops-at-water", side: "client",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.card.api.Card", "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"], body: `
return ClientUnits.units().stream().flatMap(unit -> unit.facility().stream())
  .flatMap(facility -> facility.card().elements().stream())
  .anyMatch(element -> element instanceof Card.Element.Target target && !target.throughLiquids());
` }),
});

const ADD_POST = defineTask<Vec & { colony: string }, boolean>({
  name: "folkways.rts-facility-card.add-post", side: "server",
  source: javaTask({ imports: [...SERVER_IMPORTS, "net.minecraft.core.registries.BuiltInRegistries",
    "net.minecraft.resources.ResourceLocation"], body: GATE_SCENE + `
var seat = lever.west();
level.setBlockAndUpdate(seat, BuiltInRegistries.BLOCK.get(${java.parseId}("create:white_seat")).defaultBlockState());
var data = new LinkedHashMap<String, Object>(facilities.read(name).orElseThrow().data());
data.put("extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", level.dimension().${combat.dimensionId}.toString()),
  "min", List.of(x - 2, y, z), "max", List.of(x, y + 1, z)))));
data.put("anchor", List.of(x - 1, y, z));
data.remove("anchor_space");
data.put("posts", Map.of("watch", Map.of("stance", Map.of("seat_block", List.of(-1, 0, 0)), "staffing", "on_demand")));
var problems = facilities.apply(facilities.preview(name, Optional.of(data)));
if (!problems.isEmpty()) {
  throw new IllegalStateException(problems.toString());
}
return true;
` }),
});

const READ_CREW = defineTask<Vec & { colony: string }, { posts: number; staffed: number; releaseIdle: boolean }>({
  name: "folkways.rts-facility-card.read-crew", side: "server",
  source: javaTask({ imports: SERVER_IMPORTS, body: GATE_SCENE + `
var facility = facilities.facilities().stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
var crew = facilities.crew(facility.id()).orElseThrow();
return Map.of("posts", crew.posts(level), "staffed", crew.staffed(level), "releaseIdle", crew.releaseIdle());
` }),
});
