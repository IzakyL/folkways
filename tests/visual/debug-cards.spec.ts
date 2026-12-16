import { expect, test } from "@playwright/test";
import { screen, tick, world } from "@izakyl/blockwright-minecraft";
import { foundColonyFast, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { VisualRun } from "../shared/capture/visual-kit";
import { QUIET_TOASTS, SET_GUI_SCALE } from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";
import { enableDebug, readOverlay, rigMove, rigStop } from "../promo/debug-rig";

test("focused debug cards for a resident and a store", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("debug-cards");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "debug-cards-server"), instance: seededOffThreadServer(`debug-cards-server-${runId}`) },
      client: { trace: tracePath("visual", "debug-cards-client"), instance: `debug-cards-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const player = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await world.command(server, `gamemode creative ${player}`);
    const founding = await foundColonyFast(server, client, player, { origin, residentCount: 1 });
    await world.command(server, `gamemode survival ${player}`);
    await screen.dismiss(client);
    await client.run(SET_GUI_SCALE, { scale: 1 });
    await client.run(QUIET_TOASTS);
    const [resident] = (await world.entities(server, { types: ["folkways_vanilla:resident"], limit: 1 })).entities;
    expect(resident).toBeTruthy();
    await world.command(server, `data merge entity ${resident.uuid} {NoAI:1b}`);
    const at = { x: origin.x + 4, y: origin.y, z: origin.z + 4 };
    await world.command(server, `tp ${resident.uuid} ${at.x + 0.5} ${at.y} ${at.z + 0.5}`);
    expect((await enableDebug(server, player)).enabled).toBe(true);

    async function focus(target: string) {
      let overlay: Awaited<ReturnType<typeof readOverlay>>;
      try {
        await expect.poll(async () => {
          await tick.sprint(server, 5);
          await frames(client, 10);
          overlay = await readOverlay(client);
          return overlay.fresh && overlay.target === target && overlay.card.length > 0;
        }, { timeout: 20_000 }).toBe(true);
      } catch (error) {
        run.note("last-overlay", overlay);
        throw error;
      }
      await client.run(QUIET_TOASTS);
      return readOverlay(client);
    }

    await rigMove(client, {
      eye: [{ x: at.x + 0.5, y: at.y + 1.6, z: at.z + 4.5 }],
      lookAt: resident.uuid, carry: true,
    });
    const residentCard = await focus(`resident:${resident.uuid}`);
    await run.shot(client, "resident", {
      subject: "Focused resident: debug section headings, work, urges, carrying and history",
      worldState: { target: residentCard.target, card: residentCard.card }, hard: true,
    });

    const chest = founding.foodChest;
    await rigMove(client, {
      eye: [{ x: chest.x + 0.5, y: chest.y + 1.6, z: chest.z + 4.5 }],
      look: [{ x: chest.x + 0.5, y: chest.y + 0.5, z: chest.z + 0.5 }], carry: true,
    });
    const storeCard = await focus(`block:${chest.x},${chest.y},${chest.z}`);
    await run.shot(client, "store", {
      subject: "Focused store: stock and reservations in the live debug overlay",
      worldState: { target: storeCard.target, card: storeCard.card }, hard: true,
    });
    await rigStop(client);
    run.expectTaken(["resident", "store"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});
