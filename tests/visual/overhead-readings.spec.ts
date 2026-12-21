import { expect, test } from "@playwright/test";
import { input, tick } from "@izakyl/blockwright-minecraft";
import { hoverElement, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { box, detail, picture } from "../shared/capture/pixels";
import { VisualRun } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { FLATTEN, FREE, HOUSED, MARKS, MENUS, PLACE_LEVERS, SET_UP, VIEW_FROM, type Mark } from "../shared/combat/readings";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const SCALE = 2;
const GUI = { width: 640, height: 360 };
const CROWD = Array.from({ length: 16 }, (_, at) => `Crate ${at + 1}`);

const point = (mark: Mark) => ({ x: Math.round(mark.x), y: Math.round(mark.y) });
const area = (mark: Mark) => box(mark.x - 5, mark.y - 5, 10, 10);

// The same controls stay marked at every distance. Hover gives one line, a click the full menu.
test("view from above: control marks by distance, in a crowd, with menus and at the edge",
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
      // A crowd of sixteen levers a block apart, well away from the rest, to check crowded marks.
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
        return client.run(MARKS, {});
      };
      const shoot = async (name: string, subject: string, distance: number, hover?: Mark) => {
        await input.move(client, hover ? point(hover) : { x: 2, y: 2 });
        const marks = await shown();
        const menus = await client.run(MENUS, {});
        await run.shot(client, name, { subject, worldState: { distance, marks, menus }, hard: true });
        const image = picture(run.rel(`${name}.png`), SCALE);
        for (const menu of menus.filter(menu => menu.displayed)) {
          expect(detail(image, menu), `${menu.title}'s menu is drawn`).toBeGreaterThan(12);
        }
        return { marks, menus, image };
      };
      const view = async (at: { x: number; y: number; z: number }, distance: number) => {
        const stood = await client.run(VIEW_FROM, { at, distance });
        expect(Math.abs(stood - distance), "the camera stands where it was put").toBeLessThan(1);
        await frames(client, 6);
      };
      const middle = { x: site.x - 2, y: site.y, z: site.z + 3 };

      const waitForMarks = async (names: string[]) => {
        await expect.poll(async () => {
          const marks = await shown();
          return names.filter(name => marks.some(mark => mark.name === name && !mark.edge));
        }, { timeout: 20_000 }).toEqual(names);
      };
      const markOf = async (name: string) => (await shown()).find(mark => mark.name === name && !mark.edge)!;
      const levers = [...FREE, ...HOUSED];
      for (const distance of [100, 50, 16]) {
        await view(middle, distance);
        await waitForMarks(levers);
        const shot = await shoot(`marks-${distance}`, "Free and housed levers each wear a control mark", distance);
        for (const name of levers) {
          const mark = shot.marks.find(mark => mark.name === name)!;
          expect(mark.controls, name).toBe(true);
          expect(detail(shot.image, area(mark)), `${name}'s diamond is drawn`).toBeGreaterThan(6);
        }
      }
      // Zoomed out past the dolly, the lens flattens the view: the marks stay on their levers.
      const lever = { x: site.x + 0.5, y: site.y + 0.5, z: site.z + 0.5 };
      await client.run(FLATTEN, { zoom: 0.75, at: lever });
      await frames(client, 10);
      await waitForMarks(levers);
      const seen = await client.run(FLATTEN, { zoom: 0.75, at: lever });
      expect(seen.stretched).toBe(true);
      const gearbox = await markOf("Gearbox");
      expect(Math.hypot(gearbox.x - seen.x, gearbox.y - seen.y), "the mark stands on its lever").toBeLessThan(12);
      await shoot("marks-flattened", "The flattened view keeps the marks on their levers", 0);
      await view(middle, 16);
      await waitForMarks(levers);
      await shoot("marks-hover", "The pointer over a housed lever shows its reading", 16, await markOf("Pump 1"));

      await view({ x: crowd.x - 0.5, y: crowd.y, z: crowd.z - 0.5 }, 24);
      await waitForMarks(CROWD);
      const crowded = await shoot("marks-crowd", "Sixteen read-only levers marked with dots", 24);
      for (const mark of crowded.marks.filter(mark => CROWD.includes(mark.name))) {
        expect(mark.controls, mark.name).toBe(false);
        expect(detail(crowded.image, area(mark)), mark.name).toBeGreaterThan(6);
      }

      await view(middle, 16);
      await waitForMarks(levers);
      const open = async () => (await client.run(MENUS, {})).filter(menu => menu.displayed);
      await input.click(client, point(await markOf("Port")), { button: "left" });
      const gear = { id: "folkways.card.choice.gear.open" };
      await waitForElement(client, gear);
      await shoot("menu-one", "Port's menu stands by its mark", 16);
      await hoverElement(client, { text: "Port" });
      await frames(client, 12);
      await run.shot(client, "menu-status", { subject: "The title reveals the switch reading and idle state",
        worldState: { menus: await open() }, hard: true });
      await hoverElement(client, gear);
      const high = { id: "folkways.card.choice.gear.high" };
      await waitForElement(client, high);
      await hoverElement(client, high);
      await run.shot(client, "menu-choices", { subject: "The gear submenu stays open as the pointer moves onto High",
        worldState: { menus: await open() }, hard: true });
      await input.key(client, { keyCode: 256 });
      await waitForElement(client, high, { state: "absent" });
      await input.click(client, point(await markOf("Starboard")), { button: "left" });
      await expect.poll(async () => (await open()).map(menu => menu.title)).toEqual(["Port", "Starboard"]);
      const pairShot = await shoot("menu-two", "Port and Starboard keep separate menus", 16);
      const [a, b] = pairShot.menus.filter(menu => menu.displayed);
      expect(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top,
        "the menus do not overlap").toBe(true);

      await view({ x: site.x + 120, y: site.y, z: site.z }, 16);
      await expect.poll(async () => (await shown()).some(mark => mark.edge && mark.open)).toBe(true);
      const marked = await shoot("marks-edge", "Open menus give way to markers at the edge", 16);
      expect(await open()).toEqual([]);
      const edge = marked.marks.find(mark => mark.edge && mark.open)!;
      const inset = Math.min(edge.x, edge.y, GUI.width - edge.x, GUI.height - edge.y);
      expect(inset).toBeGreaterThan(0);
      expect(inset).toBeLessThan(40);
      expect(detail(marked.image, area(edge)), "the edge marker is drawn").toBeGreaterThan(6);
      await input.click(client, point(edge), { button: "left" });
      await expect.poll(open, { message: "the edge marker brings the camera back" }).toHaveLength(2);
      run.expectTaken(["marks-100", "marks-50", "marks-16", "marks-hover", "marks-crowd", "menu-one", "menu-status",
        "menu-choices", "menu-two", "marks-edge"]);
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });

