import { expect, test } from "@playwright/test";
import { defineTask, javaTask, screen, tick, world, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../ldlib2";
import { foundColonyFast, foundingBox, openColonyPanelViaBook, optInViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { ADMIT_SETTLERS, runColonyTask } from "../shared/colony/colony-tasks";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { ensureOut, tracePath } from "../shared/harness/out-paths";
import { seededServer } from "../shared/harness/mod-settings";
import { BUDGET } from "../shared/harness/budgets";
import { commandPos } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";
import { GROUND } from "../shared/harness/stage";
import { saveDraft } from "../shared/ui/draft";
import { wheelCell } from "../shared/ui/site-panel";
import { clickTab } from "../shared/ui/colony-pages";
import { showVocationColumn } from "../shared/ui/vocation-groups";

const HAULING = "folkways.resident.vocation.folkways_core.hauling.";
const CELL = HAULING + "colony";
const READ = defineTask<{ player: string }, { allowed: boolean; priority: number; residents: Array<{ id: string; allowed: boolean; priority: number }> }>({
  name: "folkways.work-levels.read", side: "server",
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
    "io.github.izakyl.folkways.core.front.engine.colony.Residents",
    "io.github.izakyl.folkways.core.facility.api.GroupTree",
    "io.github.izakyl.folkways.core.facility.api.ResidentSettings",
    "io.github.izakyl.folkways.core.vocation.api.Vocations",
  ], body: `
var server=ctx.server();var player=server.getPlayerList().getPlayerByName(Args.of(ctx).string("player"));
var colony=CurrentColony.of(player).orElseThrow();var trade=Vocations.required(Vocations.HAULING);
var rule=ResidentSettings.read(colony).work(GroupTree.COLONY,trade.id());
var rows=new ArrayList<Map<String,Object>>();
for(var body:Residents.of(colony,server)) {
 var known=body.licences().trade(trade).orElseThrow();
 rows.add(Map.of("id",body.id().toString(),"allowed",body.licences().allows(known),
  "priority",body.licences().keennessOf(known).number()));
}
return Map.of("allowed",rule.allowed().orElse(true),"priority",rule.priority().map(k->k.number()).orElse(3),"residents",rows);
` }),
});
test("work set for the whole colony reaches everyone who follows it", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  ensureOut("e2e");
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { instance: seededServer(`work-levels-server-${run}`), trace: tracePath("e2e", `work-levels-server-${run}`) },
      client: { instance: `work-levels-client-${run}`, trace: tracePath("e2e", `work-levels-client-${run}`) },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const player = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await world.command(server, `gamemode survival ${player}`);
    await GROUND.lay(server, foundingBox(origin));
    const founded = await foundColonyFast(server, client, player, { origin, residentCount: 0 });
    // Supply beds while keeping the roster empty until after the colony row is edited.
    for (const x of [0, 2]) {
      const foot = { x: origin.x + x, y: origin.y, z: origin.z };
      await world.command(server, `setblock ${commandPos(foot)} minecraft:red_bed[part=foot,facing=south]`);
      await world.command(server, `setblock ${commandPos({ ...foot, z: foot.z + 1 })} minecraft:red_bed[part=head,facing=south]`);
      expect((await optInViaBook(server, client, player, foot, "bed")).member).toBe(true);
    }
    await openColonyPanelViaBook(server, client, player, founded.standBlock);
    await openRoster(server, client);
    expect((await server.run(READ, { player })).residents).toHaveLength(0);
    await expect.poll(() => text(client, CELL)).toBe("3");
    await clickElement(client, { id: CELL });
    await expect.poll(async () => { await tick.sprint(server, 3); return text(client, CELL); }).toBe("–");
    expect(await server.run(READ, { player }), "nothing changes before it is saved").toMatchObject({ allowed: true, priority: 3 });
    await saveDraft(server, client);
    await expect.poll(() => server.run(READ, { player })).toMatchObject({ allowed: false, priority: 3 });
    await wheelCell(server, client, CELL, -1);
    await saveDraft(server, client);
    await expect.poll(() => server.run(READ, { player })).toMatchObject({ allowed: false, priority: 2 });
    await runColonyTask(server, ADMIT_SETTLERS, { player, colony_id: String(founded.evidence.colonyId), count: 1 });
    await expect.poll(async () => (await server.run(READ, { player })).residents).toEqual([
      { id: expect.any(String), allowed: false, priority: 2 },
    ]);
    // The first resident takes a priority of their own; what they leave alone still follows.
    const first = (await server.run(READ, { player })).residents[0]!.id;
    const own = HAULING + first.slice(0, 8);
    await waitForElement(client, { id: own });
    await wheelCell(server, client, own, -1);
    await saveDraft(server, client);
    await expect.poll(async () => (await server.run(READ, { player })).residents[0]).toMatchObject({ allowed: false, priority: 1 });
    await clickElement(client, { id: CELL });
    await wheelCell(server, client, CELL, 1);
    await wheelCell(server, client, CELL, 1);
    await saveDraft(server, client);
    await expect.poll(() => server.run(READ, { player })).toMatchObject({ allowed: true, priority: 4,
      residents: [{ id: first, allowed: true, priority: 1 }] });
    await expect.poll(() => text(client, CELL)).toBe("4");
    await screen.dismiss(client);
    await runColonyTask(server, ADMIT_SETTLERS, { player, colony_id: String(founded.evidence.colonyId), count: 1 });
    await tick.sprint(server, 5);
    const rows = (await server.run(READ, { player })).residents;
    expect(rows).toHaveLength(2);
    expect(rows.map(({ allowed, priority }) => ({ allowed, priority }))).toEqual(expect.arrayContaining([
      { allowed: true, priority: 1 }, { allowed: true, priority: 4 },
    ]));
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function text(client: MinecraftClient, id: string): Promise<string | undefined> {
  return (await panelElements(client)).find(one => one.id === id)?.text;
}

async function openRoster(server: MinecraftServer, client: MinecraftClient) {
  await clickTab(client, "folkways.tab.residents");
  await showVocationColumn(server, client, "folkways.resident", "folkways_core:hauling", CELL);
  await waitForElement(client, { id: CELL });
}
