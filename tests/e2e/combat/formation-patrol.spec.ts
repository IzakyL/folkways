import { combat } from "../../platforms/combat";
import { rules } from "../../platforms/game-rules";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";
import {
  SQUAD_CLEANUP, SQUAD_READ, SQUAD_RELEASE, SQUAD_SETUP, waitForSquad, type Squad,
} from "../../shared/combat/formation";
import { layFloor } from "../../shared/combat/overhead";

test("four armed residents patrol, initiate combat and independently resume their route", async ({}, testInfo) => {
  test.setTimeout(450_000);
  let pair: E2EPair | undefined;
  let squad: Squad | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `formation-patrol-server-${run}` },
      client: { instance: `formation-patrol-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident", "minecraft:zombie"] },
    });
    const { server } = pair;
    const player = await waitForGroundedPlayer(server);
    const x = Math.round(player.pos.x) + 4;
    const y = Math.round(player.pos.y);
    const z = Math.round(player.pos.z) + 4;
    await mustCommand(server, `gamemode spectator ${player.name}`);
    await mustCommand(server, "difficulty normal");
    await mustCommand(server, rules.noMobSpawning);
    await layFloor(server, { x: x - 5, z: z - 5 }, { x: x + 36, z: z + 25 }, y);
    const route = [8, 18, 4].map(offset => ({
      from: [x + offset, y, z + 7] as [number, number, number], to: [x + offset, y, z + 13] as [number, number, number],
      facing: 1 as const,
    }));
    squad = { ...await server.run(SQUAD_SETUP, { x, y, z, melee: true, route }), watch: [] };

    // Each guard can leave as soon as its own dwell finishes. Sample arrivals across readings.
    const first = new Map<string, string>();
    const second = new Map<string, string>();
    await waitForSquad(server, squad, "each guard visits the first two stops", reading => {
      expect(reading.active).toBe(4);
      expect(reading.ownedWeapons).toEqual([1, 1, 1, 1]);
      for (const resident of reading.residents) {
        expect(resident.mode).toBe("GUARD");
        if (!resident.inSlot || resident.status !== "HOLDING") continue;
        if (Math.abs(resident.x - (x + 8.5)) <= .9) first.set(resident.id, resident.slot);
        if (Math.abs(resident.x - (x + 18.5)) <= .9 && first.has(resident.id)) {
          second.set(resident.id, resident.slot);
        }
      }
      return second.size === 4;
    }, 1250, 4);
    expect(new Set(first.values()).size).toBe(4);
    expect(new Set(second.values()).size).toBe(4);

    // The server task only creates a passive enemy. It gives no resident target, damage, or movement result.
    squad = { ...squad, enemy: await server.run(SPAWN_ENEMY, { x, y, z }) };
    const before = await server.run(SQUAD_READ, squad);
    expect(before.enemyAlive).toBe(true);
    expect(before.enemyHealth).toBe(before.enemyMaxHealth);
    expect(before.enemyHasTarget).toBe(false);
    expect(before.residentsProvoked).toBe(false);

    const fought = await waitForSquad(server, squad, "patrol initiates real combat", reading => reading.enemyAlive
      && reading.enemyHealth < before.enemyHealth && reading.phase === "ENGAGING", 400, 4);
    expect(fought.enemyHasTarget, "the NoAI enemy never acquires a resident").toBe(false);
    expect(fought.residentsProvoked, "none of the residents needed to be attacked first").toBe(false);
    expect(fought.residents.every(resident => resident.health === 20)).toBe(true);
    const fighters = fought.residents.filter(resident => resident.engaged);
    expect(fighters.some(resident => !resident.inSlot),
      "melee guards must leave their own slots to reach the distant enemy").toBe(true);
    for (const fighter of fighters) {
      expect(fighter.mode).toBe("GUARD");
      expect(fighter.order).not.toBe("NONE");
    }

    // Native weapon sessions finish the fight. Each participant returns to the slot it left;
    // uninvolved guards can already be on a different leg.
    const returned = new Set<string>();
    const resumed = new Set<string>();
    const after = await waitForSquad(server, squad, "guards return to their own slots and resume patrol", reading => {
      for (const resident of reading.residents) {
        const fighter = fighters.find(person => person.id === resident.id);
        if (fighter && !returned.has(resident.id)) {
          expect(resident.slot, "the interrupted leg keeps its destination").toBe(fighter.slot);
          expect(resident.order, "combat preserves the guard handle").toBe(fighter.order);
          if (!resident.engaged && resident.inSlot && resident.status === "HOLDING") returned.add(resident.id);
          continue;
        }
        if (!reading.enemyAlive && resident.mode === "GUARD" && resident.inSlot
          && resident.status === "HOLDING" && Math.abs(resident.x - (x + 4.5)) <= .9) {
          resumed.add(resident.id);
        }
      }
      return resumed.size === 4;
    }, 1400, 4);
    expect(after.enemyAlive).toBe(false);
    expect(after.residentsProvoked).toBe(false);
    expect(after.ownedWeapons).toEqual([1, 1, 1, 1]);

    await server.run(SQUAD_RELEASE, squad);
    const released = await server.run(SQUAD_READ, squad);
    expect(released.phase).toBe("IDLE");
    expect(released.active).toBe(0);
    for (let elapsed = 0; elapsed < 32; elapsed += 8) await tick.sprint(server, 8);
    const settled = await server.run(SQUAD_READ, squad);
    expect(settled.phase).toBe("IDLE");
    expect(settled.active).toBe(0);
    expect(settled.ownedWeapons).toEqual([1, 1, 1, 1]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    if (pair && squad) {
      try { await pair.server.run(SQUAD_CLEANUP, squad); } catch { /* Keep the original failure and its evidence. */ }
    }
    await pair?.teardown(testInfo);
  }
});

// A passive, sturdy zombie beyond the second stop: the squad must notice it on its own.
const SPAWN_ENEMY = defineTask<{ x: number; y: number; z: number }, string>({
  name: "folkways.formation-patrol.enemy", side: "server",
  source: javaTask({
    imports: [
      "net.minecraft.server.MinecraftServer", "net.minecraft.world.entity.EquipmentSlot",
      "net.minecraft.world.entity.ai.attributes.Attributes", "net.minecraft.world.item.ItemStack", "net.minecraft.world.item.Items",
    ],
    body: `
var args = Args.of(ctx);
var level = ((MinecraftServer)ctx.server()).overworld();
var enemy = ${combat.entityTypes}.ZOMBIE.create(${combat.spawn});
enemy.setNoAi(true); enemy.setPersistenceRequired();
enemy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
// Extra fixture health leaves time to observe the first hit before four real melee weapons defeat it.
enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100); enemy.setHealth(100);
enemy.${combat.move}(args.integer("x") + 25.5, args.integer("y"), args.integer("z") + 10.5);
level.addFreshEntity(enemy);
return enemy.getUUID().toString();
`,
  }),
});
