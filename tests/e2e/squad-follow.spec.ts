import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { letterCode } from "../platforms/combat";
import { rules } from "../platforms/game-rules";
import { clickElement, waitForElement } from "../ldlib2";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { PREPARE_RESIDENTS, PROJECT, READ_CLIENT } from "../shared/combat/rts-fixtures";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { frames } from "../shared/harness/bw-helpers";
import { BUDGET } from "../shared/harness/budgets";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

type State = { kind: string; escort: number; distances: number[] };

test("the command card's Follow reaches the selected residents", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `squad-follow-server-${run}` },
      client: { instance: `squad-follow-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    await mustCommand(server, "difficulty peaceful");
    await mustCommand(server, rules.noMobSpawning);
    await mustCommand(server, rules.fixedTime);
    await mustCommand(server, "time set noon");
    await layFloor(server, { x: origin.x - 19, z: origin.z - 19 }, { x: origin.x + 19, z: origin.z + 19 }, origin.y,
      "minecraft:smooth_stone", 6);
    const { colony } = await foundBookColony(server, client, player.name, origin, 3);
    const residents = await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 3 });
    const context = { colony, player: player.name, residents };
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
    await tick.sprint(server, 2);
    await frames(client, 10);
    await openRtsTool(client);

    const until = async (label: string, ready: (state: State) => boolean) => {
      let latest: State | undefined;
      for (let attempt = 0; attempt < 90; attempt++) {
        await tick.sprint(server, 5);
        await frames(client, 3);
        latest = await server.run(READ, context);
        if (ready(latest)) { return latest; }
      }
      throw new Error(`${label}: ${JSON.stringify(latest)}`);
    };
    await expect.poll(async () => {
      await tick.sprint(server, 2);
      await frames(client, 5);
      return (await client.run(READ_CLIENT)).roster;
    }, { timeout: 20_000, message: "the residents reach the command roster" }).toBeGreaterThanOrEqual(3);

    const boxes = await Promise.all(residents.map(entity => client.run(PROJECT, { ...origin, entity })));
    await input.drag(client, {
      from: { x: Math.min(...boxes.map(box => box.left)) - 3, y: Math.min(...boxes.map(box => box.top)) - 3 },
      to: { x: Math.max(...boxes.map(box => box.right)) + 3, y: Math.max(...boxes.map(box => box.bottom)) + 3 },
      steps: 8, button: "left",
    });
    await expect.poll(async () => {
      await tick.sprint(server, 2);
      await frames(client, 5);
      return (await client.run(READ_CLIENT)).selected.length;
    }, { timeout: 20_000, message: "the box selects all three" }).toBe(3);
    await waitForElement(client, { id: "folkways.rts.unit.follow" });
    const shot = testInfo.outputPath("command-card.png");
    await media.screenshot(client, { path: shot });
    await testInfo.attach("command-card", { path: shot, contentType: "image/png" });

    await clickElement(client, { id: "folkways.rts.unit.follow" });
    await until("Follow makes the residents an escort", state => state.kind === "FOLLOW" && state.escort === 3);
    await mustCommand(server, `tp ${player.name} ${origin.x + 14.5} ${origin.y} ${origin.z + 14.5}`);
    await until("the escort walks after the player", state => state.distances.every(distance => distance < 8));

    // The key does what the button does, and any other order replaces Follow.
    await input.key(client, { keyCode: letterCode(72) });
    await until("Stop replaces Follow", state => state.kind === "STOP" && state.escort === 0);
    await input.key(client, { keyCode: letterCode(76) });
    await until("the key has them follow again", state => state.kind === "FOLLOW" && state.escort === 3);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

const READ = defineTask<{ colony: string; player: string; residents: string[] }, State>({
  name: "folkways.squad-follow.read", side: "server",
  source: javaTask({
    imports: ["java.util.Map", "java.util.UUID", "net.minecraft.server.MinecraftServer",
      "net.minecraft.server.level.ServerLevel",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership",
      "io.github.izakyl.folkways.core.command.combat.group.UnitGroups"],
    body: `
var a=Args.of(ctx);var server=(MinecraftServer)ctx.server();
var player=server.getPlayerList().getPlayerByName(a.string("player"));
var colony=Colonies.of(server,UUID.fromString(a.string("colony"))).orElseThrow();
var ids=a.strings("residents").stream().map(UUID::fromString).toList();
return Map.of(
  "kind",UnitGroups.of(colony).ofResident(ids.get(0)).map(squad->squad.commandKind().name()).orElse("NONE"),
  "escort",CombatSelectionOwnership.of(colony).snapshot(player).groups().get(CombatSelectionOwnership.PLAYER_GROUP).size(),
  "distances",ids.stream().map(id->(double)((ServerLevel)player.level()).getEntity(id).distanceTo(player)).toList());`,
  }),
});
