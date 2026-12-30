import { expect, test } from "@playwright/test";
import { tick, world } from "@izakyl/blockwright-minecraft";
import { countResidents, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { ADMIT_CREATIVE, BIND_COLONY, runColonyTask } from "../../shared/colony/colony-tasks";
import { launchPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

test("creative admission fills an empty colony without beds or food and restores survival", async ({}, testInfo) => {
  const run = newRunId();
  const pair = await launchPair({
    server: { instance: `creative-admission-server-${run}` },
    client: { instance: `creative-admission-client-${run}` },
  });
  try {
    const { server } = pair;
    const { name: player } = await waitForGroundedPlayer(server);
    await world.command(server, `gamemode survival ${player}`, { allowFailure: true });
    const survival = () => world.probe(server, `if entity @a[name=${player},gamemode=survival]`);
    expect(await survival()).toBe(true);
    await world.command(server, `item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
    const { colony_id } = await runColonyTask(server, BIND_COLONY, { player });
    const count = 16;
    const result = await runColonyTask(server, ADMIT_CREATIVE, { player, colony_id, count });
    expect(result.roster).toBe(count);
    expect(await survival()).toBe(true);
    await tick.sprint(server, 20);
    expect(await countResidents(server)).toBe(count);
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
});
