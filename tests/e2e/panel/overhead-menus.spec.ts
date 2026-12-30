import { rules } from "../../platforms/game-rules";
import { expect, test, type TestInfo } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { isHittable, panelElements, waitForElement } from "../../ldlib2";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../../shared/combat/overhead";
import { FREE, HOUSED, MARKS, MENUS, SET_UP, type Mark, type Menu } from "../../shared/combat/readings";
import { PREPARE_RESIDENTS, type Vec } from "../../shared/combat/rts-fixtures";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";

const ALL = [...FREE, ...HOUSED];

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
    for (const command of ["difficulty peaceful", rules.noMobSpawning, rules.fixedTime,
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

    // Only the title and gear command occupy rows. The readings belong to the title hover.
    await input.click(client, { x: port.x, y: port.y }, { button: "left" });
    await expect.poll(open).toEqual(["Port"]);
    await waitForElement(client, { id: "folkways.card.choice.gear.open" });
    const elements = await panelElements(client);
    const visible = elements.filter(element => isHittable(element, elements));
    expect(visible.some(element => element.text === "Port")).toBe(true);
    expect(visible.some(element => element.id === "folkways.window.close.folkways_menu")).toBe(false);
    expect(visible.some(element => element.text === "Idle" || element.text?.startsWith("Running:"))).toBe(false);
    // The menu takes its final size a few frames after it opens.
    const readPortMenu = async () => (await menus()).find(menu => menu.title === "Port")!;
    await expect.poll(async () => { const menu = await readPortMenu(); return menu.bottom - menu.top; }).toBeLessThan(50);
    const portMenu = await readPortMenu();
    expect(Math.hypot(Math.max(portMenu.left - port.x, 0, port.x - portMenu.right),
      Math.max(portMenu.top - port.y, 0, port.y - portMenu.bottom)),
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

const LOOK_AT = defineTask<Vec, boolean>({
  name: "folkways.overhead-readings.look-at", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.world.phys.Vec3"],
    body: `var a = Args.of(ctx); Overhead.lookAt(new Vec3(a.number("x"), a.number("y"), a.number("z"))); return true;`,
  }),
});

