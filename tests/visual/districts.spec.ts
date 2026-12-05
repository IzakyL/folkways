import { expect, test } from "@playwright/test";
import {
  defineTask, input, javaTask, screen, tick, type MinecraftClient, type MinecraftServer,
} from "@izakyl/blockwright-minecraft";
import { clickElement, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { tryCommand, waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { BIND_COLONY, runColonyTask } from "../shared/colony/colony-tasks";
import { layFloor, tapV } from "../shared/combat/overhead";
import { BUDGET } from "../shared/harness/budgets";
import { commandPos, frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import {
  DISTRICT_BRUSH, DISTRICT_CAMERA, DISTRICT_PROJECT, HELD_DISTRICTS, buttonLabels, paintResidentialBlock, pressButton, wheelBrush,
} from "../shared/colony/district-tool";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { newRunId } from "../shared/harness/run-id";

const BOOK_ITEM = "folkways_core:colony_book";
const CARD = "folkways.district.card";
const CONFIRM = "Paint over them";
const OVERRIDE = "Paint over districts";
const COMPLETE = "Complete immediately";
const KEY_ENTER = 257;
const KEY_ESCAPE = 256;

// How much of the Districts lens the view draws: markings and cards, markings only, or nothing.
const LAYER = defineTask<void, string>({
  name: "folkways.visual.districts.layer", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Lens"],
    body: `
return Lens.general() ? "GENERAL" : "DISTRICTS";
`,
  }),
});

test("view from above: the district tool's brush, eraser and line, a conflict to confirm, the card and the lens", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("districts");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "districts-server"), instance: `visual-districts-server-${runId}` },
      client: { trace: tracePath("visual", "districts-client"), instance: `visual-districts-client-${runId}` },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const grounded = await waitForGroundedPlayer(server);
    const at = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    await tryCommand(server, "gamerule doMobSpawning false");
    await tryCommand(server, "time set noon");
    await layFloor(server, { x: at.x - 40, z: at.z - 40 }, { x: at.x + 40, z: at.z + 40 }, at.y,
      "minecraft:grass_block", 8);
    await tryCommand(server, `tp ${grounded.name} ${at.x + 0.5} ${at.y} ${at.z + 0.5} 0 0`);
    await tryCommand(server, `item replace entity ${grounded.name} weapon.mainhand with ${BOOK_ITEM}`);
    await tick.sprint(server, 5);
    await runColonyTask(server, BIND_COLONY, { player: grounded.name });

    // The ground painted on: a plain of grass north of the player, seen from above at a steep tilt.
    const centre = { x: at.x, y: at.y, z: at.z - 14 };
    const cell = (dx: number, dz: number) => ({ x: centre.x + dx + 0.5, y: centre.y, z: centre.z + dz + 0.5 });
    const onScreen = async (...spots: Vec[]) => {
      const seen = await client.run(DISTRICT_PROJECT, { points: spots.flatMap(spot => [spot.x, spot.y, spot.z]) });
      return seen.at.map((point, index) => {
        if (!(point.x > 8 && point.x < seen.width - 8 && point.y > 40 && point.y < seen.height - 24)) {
          throw new Error(`${JSON.stringify(spots[index])} is off the picture at ${JSON.stringify(point)}`);
        }
        return { x: Math.round(point.x), y: Math.round(point.y) };
      });
    };
    const settle = async (ticks = 10) => {
      await tick.sprint(server, ticks);
      await frames(client, 5);
    };
    const park = async () => {
      const seen = await client.run(DISTRICT_PROJECT, { points: [] });
      await input.move(client, { x: Math.round(seen.width / 2), y: 4 });
      await frames(client, 3);
    };
    const press = (label: string) => pressButton(client, label);

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await client.run(DISTRICT_CAMERA, { at: centre, yaw: 0, pitch: 62, distance: 24 });
    await client.run(QUIET_TOASTS);
    await pressButton(client, "Districts");
    await settle(20);
    // The tool's settings hang under it as the toolbars above do: the kinds by layer, then how the brush paints.
    const labels = await buttonLabels(client);
    for (const label of ["Farm", "Residential", "Road", "Paint", "Erase", "Auto damage control", OVERRIDE]) {
      expect(labels, `the tool offers ${label}`).toContain(label);
    }
    expect(labels, "finishing at once is for creative only").not.toContain(COMPLETE);
    await press("Residential");
    expect(await buttonLabels(client)).toContain("Settings");
    await press("Wall");
    await press("Settings");
    expect(await waitForElement(client, { id: "folkways.district.knob.height" })).toBeTruthy();
    await frames(client, 5);
    await run.shot(client, "01a-wall-settings", {
      subject: "Wall settings: height, tower spacing, gate and building materials, but not the painted band width",
      worldState: { kind: "wall" }, hard: true,
    });
    await clickElement(client, { id: "folkways.district.settings.apply" });
    await settle(5);
    await press("Road");
    await settle(5);
    await press("Settings");
    expect(await waitForElement(client, { id: "folkways.district.knob.arch" })).toBeTruthy();
    await frames(client, 5);
    await run.shot(client, "01b-road-settings", {
      subject: "Road and bridge settings, including lamp spacing, road and bridge materials",
      worldState: { kind: "road" }, hard: true,
    });
    await clickElement(client, { id: "folkways.district.settings.apply" });
    await settle(5);
    await press("Residential");
    await settle(5);
    await press("Settings");
    expect(await waitForElement(client, { id: "folkways.district.knob.style" })).toBeTruthy();
    await frames(client, 5);
    await run.shot(client, "01c-residential-settings", {
      subject: "Residential style and the settings for its buildings",
      worldState: { kind: "residential" }, hard: true,
    });
    await clickElement(client, { id: "folkways.district.knob.style" });
    await waitForElement(client, { id: "folkways.choice.cancel" });
    await run.shot(client, "01d-style-choice", {
      subject: "The residential style picker over the district settings window",
      worldState: { kind: "residential" }, hard: true,
    });
    await clickElement(client, { idPattern: "folkways.choice.option.*.jp" }, { scrollIntoView: true });
    await clickElement(client, { id: "folkways.choice.confirm" });
    await waitForElement(client, { text: "Japanese" });
    await input.key(client, { keyCode: KEY_ESCAPE });
    await frames(client, 5);
    await settle(5);
    // Ctrl and the wheel over the ground: three notches grow the brush from 3 to 9, its outline on the ground.
    const [hover] = await onScreen(cell(0, 0));
    await wheelBrush(client, hover, 3);
    expect((await client.run(DISTRICT_BRUSH, undefined)).brush, "three notches up make a brush of 9").toBe(9);
    await input.move(client, hover);
    await frames(client, 5);
    await run.shot(client, "01-tool-options", {
      subject: "The district tool picked: its settings hang under it in the view's own buttons, the kinds by layer "
        + "then Paint or Erase, Settings, Auto damage control and Paint over districts; the brush of 9 outlined on "
        + "the ground, the status bar naming the kind and brush and the hints saying Ctrl and the wheel size it",
      worldState: { centre, brush: 9 },
      hard: true,
    });

    // A stroke of the brush, dragged across the plain: the cells it lays and the lots the server would plan.
    const [from, to] = await onScreen(cell(-6, 0), cell(6, 0));
    await input.move(client, from);
    await frames(client, 2);
    await input.button(client, { button: "left", action: "press" });
    for (let step = 1; step <= 8; step++) {
      await input.move(client, { x: Math.round(from.x + (to.x - from.x) * step / 8),
        y: Math.round(from.y + (to.y - from.y) * step / 8) });
      await frames(client, 2);
    }
    await settle(15);
    await run.shot(client, "02-brush-stroke", {
      subject: "A residential stroke being dragged: the cells painted so far and the preview's lots; the status bar "
        + "counts the cells painted and the lots planned",
      worldState: { from: cell(-6, 0), to: cell(6, 0), brush: 9 },
      hard: true,
    });
    await input.button(client, { button: "left", action: "release" });
    await settle(20);
    expect(await waitForElement(client, { id: CARD }, { timeoutMs: 10_000 }), "the painted district shows its card")
      .toBeTruthy();
    expect(await waitForElement(client, { text: "Residential" }), "the card is the residential district's")
      .toBeTruthy();
    await park();
    await run.shot(client, "03-district-card", {
      subject: "The residential district painted, its lots laid out on the ground and its card standing beside the district",
      worldState: { kind: "residential" },
      hard: true,
    });

    await clickElement(client, { id: "folkways.district.card.settings" });
    await input.move(client, { x: 480, y: 250 });
    // The panel reader picks the dock while the card is open, not the separate settings desk.
    await frames(client, 5);
    await run.shot(client, "03a-card-settings", {
      subject: "The same settings window opened from the district's own card",
      worldState: { kind: "residential" }, hard: true,
    });
    await input.key(client, { keyCode: KEY_ESCAPE });
    await settle(5);
    expect(await waitForElement(client, { id: CARD }), "closing settings leaves the card open").toBeTruthy();

    // Escape puts the card away: the panels read on the view are the first that shows, the card before the palette.
    await input.key(client, { keyCode: KEY_ESCAPE });
    await settle(5);
    await waitForElement(client, { id: CARD }, { state: "absent", timeoutMs: 8_000 });

    // The eraser: the pen set to erase, the brush wheeled down to 3 and dragged in from the district's western end.
    await press("Erase");
    const [eraseFrom, eraseTo] = await onScreen(cell(-4, 0), cell(-11, 0));
    await wheelBrush(client, eraseFrom, -3);
    expect((await client.run(DISTRICT_BRUSH, undefined)).brush, "three notches down make a brush of 3").toBe(3);
    await input.move(client, eraseFrom);
    await frames(client, 2);
    await input.button(client, { button: "left", action: "press" });
    for (let step = 1; step <= 6; step++) {
      await input.move(client, { x: Math.round(eraseFrom.x + (eraseTo.x - eraseFrom.x) * step / 6),
        y: Math.round(eraseFrom.y + (eraseTo.y - eraseFrom.y) * step / 6) });
      await frames(client, 2);
    }
    await settle(15);
    await run.shot(client, "04-erase-stroke", {
      subject: "The pen set to Erase: a stroke taking cells back from the district; the status bar counts the cells "
        + "erased and the hint reads Erase",
      worldState: { from: cell(-4, 0), to: cell(-11, 0), brush: 3 },
      hard: true,
    });
    await input.button(client, { button: "left", action: "release" });
    await settle(20);
    await press("Paint");

    // Farm dragged down past the district's eastern end: by default it stops at the residential district.
    await press("Farm");
    const [farmFrom, farmTo] = await onScreen(cell(11, -8), cell(11, 8));
    await wheelBrush(client, farmFrom, 2);
    await input.move(client, farmFrom);
    await frames(client, 2);
    await input.button(client, { button: "left", action: "press" });
    for (let step = 1; step <= 8; step++) {
      await input.move(client, { x: Math.round(farmFrom.x + (farmTo.x - farmFrom.x) * step / 8),
        y: Math.round(farmFrom.y + (farmTo.y - farmFrom.y) * step / 8) });
      await frames(client, 2);
    }
    await input.button(client, { button: "left", action: "release" });
    await settle(20);
    const held = await server.run(HELD_DISTRICTS, { player: grounded.name, floor: at.y, above: 1 });
    const residential = held.find(district => district.kind.endsWith("residential"));
    const farmland = held.find(district => district.kind.endsWith("farm"));
    expect(residential && farmland, "both districts are held").toBeTruthy();
    expect(farmland!.columns.filter(column => residential!.columns.includes(column)),
      "the farmland stops at the residential district").toEqual([]);
    expect(farmland!.columns.some(column => column === `${centre.x + 11},${centre.z}`),
      "the farmland keeps the ground outside it").toBeTruthy();
    await input.key(client, { keyCode: KEY_ESCAPE });
    await settle(5);
    await park();
    await run.shot(client, "05-blocked-stroke", {
      subject: "Farm dragged over the residential district's eastern end with Paint over districts off: it stops "
        + "at the residential district's edge",
      worldState: { from: cell(11, -8), to: cell(11, 8), brush: 7 },
      hard: true,
    });

    // Planks laid flush in the ground across the district: cells that already hold something for a road to cross.
    await tryCommand(server, `fill ${commandPos({ x: centre.x + 3, y: centre.y - 1, z: centre.z - 3 })} `
      + `${commandPos({ x: centre.x + 7, y: centre.y - 1, z: centre.z + 3 })} minecraft:oak_planks`);
    await settle(5);

    // A right of way is set down as a line: a corner clicked at each end, then finished. It runs beside the
    // district's own street, which a road along it would share rather than cross. It cuts through the residential
    // district once Paint over districts is enabled.
    await press("Road");
    await waitForButton(client, OVERRIDE, true);
    await press(OVERRIDE);
    await settle(5);
    await park();
    const [north, south] = await onScreen(cell(5, -9), cell(5, 9));
    for (const corner of [north, south]) {
      await input.move(client, corner);
      await frames(client, 2);
      await input.click(client, corner);
      await settle(10);
    }
    await park();
    await run.shot(client, "06-line", {
      subject: "A road drawn as a line: two corners set, Finish, Undo and Discard "
        + "along the bottom, the width in the status bar, and the hints for the next corner and Enter to finish",
      worldState: { corners: [cell(5, -9), cell(5, 9)] },
      hard: true,
    });
    await input.key(client, { keyCode: KEY_ENTER });
    await settle(20);
    await waitForButton(client, CONFIRM, true);
    await park();
    await run.shot(client, "07-conflict-confirm", {
      subject: "The road would cross cells already holding planks: they show red on the ground, the status bar counts "
        + "them and the buttons along the bottom ask Paint over them or Cancel",
      worldState: { planks: { min: cell(3, -3), max: cell(7, 3) } },
      hard: true,
    });
    await press(CONFIRM);
    await settle(20);
    await waitForButton(client, CONFIRM, false);
    expect(await waitForElement(client, { text: "Road" }, { timeoutMs: 10_000 }), "the road's card opens once painted")
      .toBeTruthy();

    // Out of the tool, the districts stay drawn on the ground as their layer shows them.
    await input.key(client, { keyCode: KEY_ESCAPE });
    await settle(5);
    await waitForElement(client, { id: CARD }, { state: "absent", timeoutMs: 8_000 });
    const [aside] = await onScreen(cell(12, -6));
    await input.move(client, aside);
    await frames(client, 2);
    await input.click(client, aside, { button: "right" });
    await settle(10);
    await waitForButton(client, OVERRIDE, false);
    expect(await client.run(LAYER, undefined), "leaving the tool restores General").toBe("GENERAL");
    await clickLayer(client, server, "Districts");
    await park();
    await run.shot(client, "08-districts-lens", {
      subject: "Out of the tool, the Districts lens: the residential district cut by the road, their bounds, lots "
        + "and names over the ground",
      worldState: { lens: "districts" },
      hard: true,
    });
    expect(await client.run(LAYER, undefined), "the Districts lens is active").toBe("DISTRICTS");
    await clickLayer(client, server, "General");
    expect(await client.run(LAYER, undefined), "General hides districts").toBe("GENERAL");
    await park();
    await run.shot(client, "09-general-lens", {
      subject: "General selected: the district markings and their names are hidden",
      worldState: { lens: "general" },
      hard: true,
    });

    // In creative the tool offers to finish what is painted at once, as Build now does; it starts on.
    await tryCommand(server, `gamemode creative ${grounded.name}`);
    await settle(5);
    await pressButton(client, "Districts");
    await settle(10);
    await waitForButton(client, COMPLETE, true);
    await press("Residential");
    const creative = { x: at.x, y: at.y, z: at.z + 42 };
    await layFloor(server, { x: creative.x - 30, z: creative.z - 30 },
      { x: creative.x + 30, z: creative.z + 30 }, at.y, "minecraft:grass_block", 6);
    const previous = new Set((await server.run(HELD_DISTRICTS,
      { player: grounded.name, floor: at.y, above: 8 })).map(district => district.id));
    await paintResidentialBlock(client, creative);
    await settle(20);
    await waitForElement(client, { id: CARD }, { timeoutMs: 10_000 });
    await input.key(client, { keyCode: KEY_ESCAPE });
    await settle(5);
    let completed;
    for (let waited = 0; waited < 1200; waited += 40) {
      completed = (await server.run(HELD_DISTRICTS, { player: grounded.name, floor: at.y, above: 8 }))
        .find(district => !previous.has(district.id));
      if (completed && completed.lots > 0 && completed.buildings === completed.lots) {
        break;
      }
      await settle(40);
    }
    expect(completed?.lots, "creative district has planned houses").toBeGreaterThan(0);
    expect(completed?.buildings, "all lot buildings stand").toBe(completed?.lots);
    expect(completed?.houses, "houses stand").toBeGreaterThan(0);
    await park();
    await run.shot(client, "10-creative-options", {
      subject: "The district tool in creative with Complete immediately lit and the newly painted district fully "
        + "built, streets and houses included",
      worldState: { gamemode: "creative", completed },
      hard: true,
    });
    const [creativeAside] = await onScreen({ x: creative.x + 30, y: creative.y, z: creative.z });
    await input.click(client, creativeAside, { button: "right" });
    await settle(10);
    await waitForButton(client, COMPLETE, false);
    await tryCommand(server, `gamemode survival ${grounded.name}`);

    // The search at the far left of the band finds tools in every group.
    const search = (await screen.widgets(client)).find((widget: any) => /EditBox/.test(`${widget.className} ${widget.superClassName ?? ""}`));
    expect(search, "the build band has its search").toBeTruthy();
    await input.click(client, { x: Math.round(search!.x + search!.width / 2), y: Math.round(search!.y + search!.height / 2) });
    await frames(client, 2);
    await input.key(client, { text: "ro" });
    await frames(client, 5);
    await park();
    await run.shot(client, "11-overhead-search", {
      subject: "Search typed into the view's band: the tools of every group whose name matches hang under the groups",
      worldState: { query: "ro" },
      hard: true,
    });

    run.expectTaken(["01-tool-options", "02-brush-stroke", "03-district-card", "04-erase-stroke", "05-blocked-stroke",
      "06-line", "07-conflict-confirm", "08-districts-lens", "09-general-lens", "10-creative-options",
      "11-overhead-search"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// The layers stand down the right edge; a tool of the same name stands in the band, further left.
async function clickLayer(client: MinecraftClient, server: MinecraftServer, label: string) {
  const chips = (await screen.widgets(client)).filter((widget: any) => widget.label === label);
  expect(chips.length, `a ${label} layer chip on the right edge`).toBeGreaterThan(0);
  const chip = chips.reduce((right: any, one: any) => one.x > right.x ? one : right);
  await input.click(client, { x: Math.round(chip.x + chip.width / 2), y: Math.round(chip.y + chip.height / 2) });
  await tick.sprint(server, 3);
  await frames(client, 4);
}

// Waits for a button of the view, by its label, to show or to be gone.
async function waitForButton(client: MinecraftClient, label: string, shown: boolean) {
  const until = Date.now() + 10_000;
  while (Date.now() < until) {
    if ((await buttonLabels(client)).includes(label) === shown) {
      return;
    }
    await frames(client, 5);
  }
  throw new Error(`the ${label} button is ${shown ? "not shown" : "still shown"}`);
}
