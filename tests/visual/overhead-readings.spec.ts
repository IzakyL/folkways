import { expect, test } from "@playwright/test";
import { input, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, selectElement, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { brightness, detail, picture, type Box } from "../shared/capture/pixels";
import { VisualRun } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { FREE, HOUSED, PLACE_LEVERS, SET_UP, SHOWN, VIEW_FROM, type Shown } from "../shared/combat/readings";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const DOCK = "folkways.window.folkways_dock";
const CARD_BODY = "folkways.card.body";
const SCALE = 2;
const GUI = { width: 640, height: 360 };
const CROWD = Array.from({ length: 16 }, (_, at) => `Crate ${at + 1}`);

const boxOf = (card: Shown): Box => ({ left: card.left, top: card.top, right: card.right, bottom: card.bottom });
const grown = (area: Box, by: number): Box =>
  ({ left: area.left - by, top: area.top - by, right: area.right + by, bottom: area.bottom + by });
const centre = (card: Shown) => ({ x: Math.round((card.left + card.right) / 2), y: Math.round((card.top + card.bottom) / 2) });
const named = (cards: Shown[], name: string) => cards.find(card => card.name === name && card.kind === "facility");
const onScreen = (card: Shown) => card.left >= 0 && card.top >= 0 && card.right <= GUI.width && card.bottom <= GUI.height;

function expectApart(cards: Shown[], what: string) {
  for (const one of cards) {
    for (const other of cards) {
      if (one !== other && one.kind !== "edge" && other.kind !== "edge") {
        expect(one.left < other.right && other.left < one.right && one.top < other.bottom && other.top < one.bottom,
          `${what}: ${one.name || one.kind} and ${other.name || other.kind} overlap`).toBe(false);
      }
    }
  }
}

// The readings control mode wears from above, photographed tier by tier: far off a dot, nearer a line, near a whole
// card; a building's facilities folded into one card and opened; a crowd counted as +N; the rest dimmed beside a
// selection; the dock's tabs for several selected; and the marker at the edge for one off the screen.
test("view from above: control readings by distance, folded, crowded, dimmed, tabbed and marked at the edge",
  async ({}, testInfo) => {
    test.setTimeout(BUDGET.heavy);
    const id = newRunId();
    const run = new VisualRun("overhead-readings");
    let pair: E2EPair | undefined;
    try {
      pair = await launchPair({
        config: "blockwright.toml#rts",
        server: { instance: `visual-overhead-readings-server-${id}`, trace: tracePath("visual", "overhead-readings-server") },
        client: { instance: `visual-overhead-readings-client-${id}`, trace: tracePath("visual", "overhead-readings-client") },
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
      const site = { ...origin, z: origin.z + 10, colony };
      expect(await server.run(SET_UP, site)).toBe(true);
      // A crowd of sixteen levers a block apart, well away from the rest, for the readings that do not fit.
      const crowd = { x: origin.x + 48, y: origin.y, z: origin.z + 10 };
      await layFloor(server, { x: crowd.x - 8, z: crowd.z - 8 }, { x: crowd.x + 8, z: crowd.z + 8 }, origin.y);
      expect(await server.run(PLACE_LEVERS, { colony, x: crowd.x - 2, y: crowd.y, z: crowd.z - 2, count: CROWD.length,
        columns: 4, prefix: "Crate" })).toBe(true);
      await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
      await tick.sprint(server, 10);
      await client.run(RESIZE, { width: 1280, height: 720, scale: SCALE });
      await client.run(QUIET_TOASTS);
      await frames(client, 10);
      await openRtsTool(client);
      await tick.sprint(server, 40);

      const shown = async () => {
        await frames(client, 3);
        return client.run(SHOWN, {});
      };
      const settle = async () => {
        await input.move(client, { x: 2, y: 2 });
        await frames(client, 4);
      };
      const shoot = async (name: string, subject: string, worldState: Record<string, unknown>) => {
        await settle();
        const cards = await shown();
        await run.shot(client, name, { subject, worldState, hard: true });
        run.note(`${name}.cards`, cards);
        return { cards, picture: picture(run.rel(`${name}.png`), SCALE) };
      };
      const view = async (at: { x: number; y: number; z: number }, distance: number) => {
        const stood = await client.run(VIEW_FROM, { at, distance });
        expect(Math.abs(stood - distance), "the camera stands where it was put").toBeLessThan(1);
        await frames(client, 6);
      };
      const middle = { x: site.x - 2, y: site.y, z: site.z + 3 };

      // Far off, every reading is a dot.
      await view(middle, 100);
      await expect.poll(async () => {
        const cards = await shown();
        return FREE.filter(name => named(cards, name)?.tier === "dot").length
          + cards.filter(card => FREE.includes(card.name)).reduce((sum, card) => sum + card.more, 0);
      }, { timeout: 20_000, message: "far off, the free levers are dots" }).toBeGreaterThanOrEqual(FREE.length);
      const far = await shoot("readings-dots", "Control readings far off: each a dot over its anchor",
        { distance: 100 });
      expect(far.cards.filter(card => card.kind !== "edge").every(card => card.tier === "dot"),
        `far off no reading is more than a dot: ${JSON.stringify(far.cards.map(card => [card.name, card.tier]))}`).toBe(true);
      expectApart(far.cards, "dots");
      for (const card of far.cards.filter(card => card.kind !== "edge")) {
        expect(detail(far.picture, grown(boxOf(card), 1)), `the dot of ${card.name || card.kind} is drawn`)
          .toBeGreaterThan(6);
      }

      // Nearer, a line each.
      await view(middle, 50);
      await expect.poll(async () => (await shown())
        .filter(card => FREE.includes(card.name) && card.tier === "line").length,
        { message: "nearer, the free levers are lines" }).toBe(FREE.length);
      const mid = await shoot("readings-lines", "Control readings nearer: a line each, the building's folded into one",
        { distance: 50 });
      expect(mid.cards.filter(card => card.kind !== "edge").every(card => card.tier === "line"),
        `between ${28} and ${72} blocks every reading is a line: ${JSON.stringify(mid.cards.map(card => [card.name, card.tier]))}`)
        .toBe(true);
      expectApart(mid.cards, "lines");
      for (const card of mid.cards.filter(card => card.tier === "line")) {
        expect(card.right - card.left, `${card.name || card.kind}'s line is wider than it is tall`)
          .toBeGreaterThan(card.bottom - card.top);
        expect(detail(mid.picture, boxOf(card)), `${card.name || card.kind}'s line has words on it`).toBeGreaterThan(12);
      }

      // Near, whole cards where they fit and lines where they do not; the pumphouse's four fold into one that counts
      // them.
      await view(middle, 16);
      await expect.poll(async () => {
        const cards = await shown();
        const free = FREE.map(name => named(cards, name)?.tier);
        return { whole: free.filter(tier => tier === "full").length >= 3,
          shown: free.every(tier => tier === "full" || tier === "line"),
          group: cards.find(card => card.kind === "group")?.members };
      }, { message: "near, whole cards, and the building's readings folded" })
        .toEqual({ whole: true, shown: true, group: 4 });
      const near = await shoot("readings-cards", "Control readings near: whole cards; the pumphouse's four folded",
        { distance: 16 });
      expectApart(near.cards, "cards");
      const lineHeight = Math.max(...mid.cards.filter(one => one.tier === "line").map(one => one.bottom - one.top));
      for (const name of FREE) {
        const card = named(near.cards, name)!;
        if (card.tier === "full") {
          expect(card.bottom - card.top, `${name}'s whole card is taller than a line`).toBeGreaterThan(lineHeight);
        }
        expect(detail(near.picture, boxOf(card)), `${name}'s card has words on it`).toBeGreaterThan(12);
      }
      expect(HOUSED.some(name => named(near.cards, name)), "folded, the housed facilities do not show on their own")
        .toBe(false);

      // Opened, the group stands a heading and each of its readings.
      const group = near.cards.find(card => card.kind === "group")!;
      await input.click(client, centre(group), { button: "left" });
      await expect.poll(async () => {
        const cards = await shown();
        return HOUSED.filter(name => named(cards, name)).length + cards.reduce((sum, card) => sum + card.more, 0);
      }, { message: "the opened group shows or counts its four" }).toBeGreaterThanOrEqual(HOUSED.length);
      const opened = await shoot("readings-unfolded", "The pumphouse's group opened: a heading over its four readings",
        { distance: 16, unfolded: "Pumphouse" });
      expect(opened.cards.filter(card => card.kind === "group"), "one heading for the opened group").toHaveLength(1);
      expectApart(opened.cards, "opened group");

      // A crowd that cannot all be shown counts the rest as +N on the nearest card shown, dropping none.
      await view({ x: crowd.x - 0.5, y: crowd.y, z: crowd.z - 0.5 }, 24);
      let crowded: Shown[] = [];
      await expect.poll(async () => {
        crowded = (await shown()).filter(card => card.kind === "facility" && CROWD.includes(card.name));
        return crowded.length + crowded.reduce((sum, card) => sum + card.more, 0);
      }, { message: "every lever of the crowd is shown or counted" }).toBe(CROWD.length);
      const more = await shoot("readings-more", "A crowd of sixteen levers: what does not fit counted as +N",
        { distance: 24, crowd: CROWD.length });
      const counting = more.cards.filter(card => card.more > 0);
      expect(counting.length, "some card counts the crowd's rest as +N").toBeGreaterThan(0);
      expect(more.cards.filter(card => CROWD.includes(card.name)).length, "a crowd does not all fit")
        .toBeLessThan(CROWD.length);
      expectApart(more.cards, "crowd");
      for (const card of counting) {
        expect(onScreen(card), `${card.name}'s +${card.more} stands on the screen`).toBe(true);
      }

      // Selecting one dims the rest, which stay, never more than a line.
      await view(middle, 16);
      let before: Shown[] = [];
      await expect.poll(async () => {
        before = await shown();
        return FREE.every(name => named(before, name));
      }).toBe(true);
      const undimmed = await shoot("readings-before-select", "Control readings before one is selected",
        { distance: 16 });
      await input.click(client, centre(named(undimmed.cards, "Port")!), { button: "left" });
      await waitForElement(client, { id: DOCK });
      await waitForElement(client, { text: "Port" });
      await expect.poll(async () => {
        const cards = await shown();
        return FREE.filter(name => name !== "Port").every(name => named(cards, name)?.dimmed === true);
      }, { message: "beside the selection, the rest dim" }).toBe(true);
      const dimmed = await shoot("readings-dimmed", "Port selected: its card in the dock, the other readings dimmed",
        { distance: 16, selected: ["Port"] });
      for (const name of FREE.filter(name => name !== "Port")) {
        const card = named(dimmed.cards, name)!;
        expect(card.dimmed, `${name} dims`).toBe(true);
        expect(card.tier, `${name}, dimmed, is no more than a line`).not.toBe("full");
        const was = named(undimmed.cards, name)!;
        // Dimmed words stand out from their plate less than they did.
        expect(detail(dimmed.picture, boxOf(card)), `${name}'s dimmed reading is fainter than it was`)
          .toBeLessThan(detail(undimmed.picture, boxOf(was)));
      }

      // A shift-click adds another to the selection, a tab of the dock over its card.
      await input.click(client, centre(named(dimmed.cards, "Starboard")!), { button: "left", modifiers: ["shift"] });
      await waitForElement(client, { id: "folkways.dock.tab.2" });
      await clickElement(client, { id: "folkways.dock.tab.1" });
      await expect.poll(async () => selectElement(await panelElements(client), { id: "folkways.dock.tab.1" })
        ?.classes?.includes("folkways_chosen")).toBe(true);
      const tabs = await shoot("readings-tabs", "Port and Starboard selected: two tabs over the dock's card",
        { distance: 16, selected: ["Port", "Starboard"] });
      const elements = await panelElements(client);
      const tab1 = selectElement(elements, { id: "folkways.dock.tab.1" })!;
      const tab2 = selectElement(elements, { id: "folkways.dock.tab.2" })!;
      const body = elements.find(element => element.id === CARD_BODY && element.visible)!;
      run.note("tabs", { tab1, tab2, body });
      expect(tab1.x + tab1.width <= tab2.x || tab2.x + tab2.width <= tab1.x, "the tabs stand side by side").toBe(true);
      for (const tab of [tab1, tab2]) {
        expect(tab.y + tab.height, "the tabs stand over the card, not on it").toBeLessThanOrEqual(body.y + 1);
        expect(detail(tabs.picture, { left: tab.x, top: tab.y, right: tab.x + tab.width, bottom: tab.y + tab.height }),
          "each tab has its name on it").toBeGreaterThan(12);
      }
      expect(brightness(tabs.picture, { left: tab1.x, top: tab1.y, right: tab1.x + tab1.width, bottom: tab1.y + tab1.height }),
        "the chosen tab is lit brighter than the other")
        .toBeGreaterThan(brightness(tabs.picture, { left: tab2.x, top: tab2.y, right: tab2.x + tab2.width, bottom: tab2.y + tab2.height }));

      // Off the screen, a selected facility is a marker at the edge toward it, which brings the camera back.
      await view({ x: site.x + 120, y: site.y, z: site.z }, 16);
      let edge: Shown | undefined;
      await expect.poll(async () => {
        edge = (await shown()).find(card => card.kind === "edge" && ["Port", "Starboard"].includes(card.name));
        return edge !== undefined;
      }, { message: "a selected facility off the screen is marked at the edge" }).toBe(true);
      const marked = await shoot("readings-edge", "The selection off the screen: a marker at the edge toward it",
        { distance: 16, looking: "120 blocks east" });
      edge = marked.cards.find(card => card.kind === "edge")!;
      expect(onScreen(edge), "the marker stands on the screen").toBe(true);
      const fromEdge = Math.min(edge.left, edge.top, GUI.width - edge.right, GUI.height - edge.bottom);
      expect(fromEdge, "the marker stands along the screen's edge").toBeLessThan(40);
      expect(detail(marked.picture, boxOf(edge)), "the marker is drawn").toBeGreaterThan(12);
      expect(selectElement(await panelElements(client), { id: DOCK })?.displayed ?? false,
        "the dock gives way while its facility is off the screen").toBe(false);
      await input.click(client, centre(edge), { button: "left" });
      await expect.poll(async () => named(await shown(), "Gearbox") !== undefined,
        { message: "the marker brings the camera back" }).toBe(true);
      run.expectTaken(["readings-dots", "readings-lines", "readings-cards", "readings-unfolded", "readings-more",
        "readings-dimmed", "readings-tabs", "readings-edge"]);
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });

