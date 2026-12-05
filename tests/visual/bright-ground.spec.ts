import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, clickElement, panelElements, waitForElement, type Element } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { DISTRICT_CAMERA } from "../shared/colony/district-tool";
import { tapV } from "../shared/combat/overhead";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { CARD_WINDOW, facilityAt, openBlockCard, openCardOf } from "../shared/ui/book-cards";
import { clickTab } from "../shared/ui/colony-pages";

const OPEN_SELECTOR = defineTask<void, boolean>({
  name: "folkways.visual.bright-ground.selector", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.SelectorWindow"],
    body: `SelectorWindow.open(null, stack -> {}); return true;`,
  }),
});

// Whether an element is whole on screen: inside every ancestor that clips what it holds, none of it scrolled or cut off.
function whole(elements: Element[], id: string): { whole: boolean; element?: Element; cutBy?: string } {
  const element = elements.find(each => each.id === id);
  if (!element || !element.displayed) return { whole: false };
  const bottom = element.y + element.height;
  const right = element.x + element.width;
  for (const ancestor of ancestorsOf(elements, element)) {
    if (ancestor.overflowVisible) continue;
    if (element.x < ancestor.x - 0.5 || element.y < ancestor.y - 0.5
        || right > ancestor.x + ancestor.width + 0.5 || bottom > ancestor.y + ancestor.height + 0.5) {
      return { whole: false, element, cutBy: ancestor.id ?? ancestor.className };
    }
  }
  return { whole: true, element };
}

// Dark glass over the brightest ground there is: a field of snow under a noon sky. The colony panel, a facility
// card, the item picker and the HUD each over it, so a reader can judge their words against the glare.
test("dark glass over snow at noon: desk window, facility card, picker and HUD stay readable", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("bright-ground");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "bright-ground-server"), instance: seededOffThreadServer(`visual-bright-ground-server-${runId}`) },
      client: { trace: tracePath("visual", "bright-ground-client"), instance: `visual-bright-ground-client-${runId}` },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const grounded = await waitForGroundedPlayer(server);
    const player = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founding = await foundColonyFast(server, client, player, { origin, residentCount: 2 });
    for (const command of ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "weather clear", "time set noon"]) {
      await world.command(server, command);
    }
    // Snow everywhere about the colony, the pad's walls and all, so nothing dark sits behind the glass.
    await world.command(server, `fill ${origin.x - 40} ${origin.y - 1} ${origin.z - 40} ${origin.x + 40} ${origin.y - 1} ${origin.z + 40} minecraft:snow_block`);
    await world.command(server, `fill ${origin.x - 40} ${origin.y} ${origin.z - 40} ${origin.x + 40} ${origin.y} ${origin.z + 40} minecraft:snow[layers=1] replace minecraft:air`);
    await world.command(server, `fill ${origin.x - 40} ${origin.y} ${origin.z - 40} ${origin.x + 40} ${origin.y + 3} ${origin.z + 40} minecraft:snow_block replace minecraft:smooth_stone`);
    await client.run(QUIET_TOASTS);
    await world.command(server, `tp ${player} ${origin.x - 3.5} ${origin.y} ${origin.z + 6.5} 200 35`);
    await tick.sprint(server, 10);
    await frames(client, 20);

    const shot = async (name: string, subject: string) => {
      await frames(client, 5);
      await run.shot(client, name, { subject, worldState: { ground: "snow", time: "noon" }, hard: true });
    };
    await shot("01-hud-first-person", "First person over snow: the book's key hints, the movement hint and the hotbar");

    await openColonyPanelViaBook(server, client, player, founding.standBlock);
    await clickTab(client, "folkways.tab.residents");
    await input.move(client, { x: 0, y: 0 });
    await shot("02-desk-residents", "The colony panel's Workforce page over the snowfield");
    await screen.dismiss(client);
    await tick.sprint(server, 3);

    await openBlockCard(server, client, player, founding.foodChest);
    expect(await waitForElement(client, { id: CARD_WINDOW }), "the food chest's card opened").toBeTruthy();
    await input.move(client, { x: 0, y: 0 });
    // The window grows to the whole card: its last row, Release, is not cut in half at the bottom.
    await frames(client, 10);
    const release = whole(await panelElements(client), "folkways.card.button.release");
    run.note("release-at-chest", release);
    expect(release.whole, `Release is whole on screen (${JSON.stringify(release)})`).toBe(true);
    await shot("03-facility-card-at-chest", "The food store's card opened with the book beside the chest, as a player does: "
      + "the chest's own world placard keeps away from behind the window, and the card shows down to Release");
    await screen.dismiss(client);
    await tick.sprint(server, 3);
    // The same card from out on the snow, looking away from the colony, so only glare stands behind it.
    const lookAtSnow = `tp ${player} ${origin.x - 3.5} ${origin.y} ${origin.z + 6.5} 200 35`;
    await world.command(server, lookAtSnow);
    await tick.sprint(server, 5);
    const store = await facilityAt(server, player, founding.foodChest);
    expect(store, "the food chest is a held facility").toBeTruthy();
    await openCardOf(server, client, player, store!);
    await input.move(client, { x: 0, y: 0 });
    await shot("03-facility-card", "The food store's facility card over the snowfield");
    await screen.dismiss(client);
    await tick.sprint(server, 3);
    await world.command(server, lookAtSnow);
    await tick.sprint(server, 3);

    await client.run(OPEN_SELECTOR);
    await tick.sprint(server, 3);
    await frames(client, 5);
    expect((await panelElements(client)).some(element => element.id === "folkways.selector.search"), "the picker opened").toBe(true);
    await input.move(client, { x: 0, y: 0 });
    await shot("04-picker", "The item picker over snow: search field, item grid, folders");
    await clickElement(client, { id: "folkways.selector.close" });
    await tick.sprint(server, 3);

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await client.run(DISTRICT_CAMERA, { at: { x: origin.x + 0.5, y: origin.y, z: origin.z + 0.5 }, yaw: 180, pitch: 60, distance: 24 });
    await input.move(client, { x: 480, y: 4 });
    await shot("05-overhead-hud", "The view from above over snow: tools, the View panel and the key hints on dark glass");
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});
