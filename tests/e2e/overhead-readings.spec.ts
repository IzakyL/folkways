import { expect, test, type TestInfo } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, selectElement, waitForElement } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { PREPARE_RESIDENTS, type Vec } from "../shared/combat/rts-fixtures";
import { SET_UP, SHOWN, type Shown } from "../shared/combat/readings";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const DOCK = "folkways.window.folkways_dock";
const FREE = ["Port", "Left", "Gearbox", "Right", "Starboard"];
const HOUSED = ["Pump 1", "Pump 2", "Pump 3", "Pump 4"];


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

const LOOK_AT = defineTask<Vec, boolean>({
  name: "folkways.overhead-readings.look-at", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.world.phys.Vec3"],
    body: `var a = Args.of(ctx); Overhead.lookAt(new Vec3(a.number("x"), a.number("y"), a.number("z"))); return true;`,
  }),
});

