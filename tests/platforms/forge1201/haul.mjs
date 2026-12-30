import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { targets } from "../../shared/harness/platform.ts";
import { BlockwrightDriver } from "@izakyl/blockwright-client";
import { defineTask, javaTask, minecraft, tick, world } from "@izakyl/blockwright-minecraft";
import { checkItems } from "./items.mjs";
import { checkFacilities } from "./facilities.mjs";
import { prepareResident, checkResident } from "./residents.mjs";

export async function runScenario() {
  const instance = "haul-" + randomUUID();
  let residentId;

  async function run(reload, check) {
    const driver = new BlockwrightDriver();
    let game;
    let saved = false;
    try {
      game = await driver.launch("server", {
        config: targets.forge1201.config,
        loader: "forge",
        instance,
        agentMod: process.env.FORGE_AGENT,
        reuseInstanceDir: reload,
      });
      console.log("Starting", game.instanceDir);
      await game.waitForReady({ timeoutMs: 180_000 });
      const server = minecraft.server(game);
      assert.equal((await tick.status(server)).frozen, true);
      await check(server);
      assert.equal((await world.stop(server)).exited, true);
      saved = true;
    } finally {
      await game?.close({ keepInstanceDir: saved && !reload });
      await driver.closeAsync();
    }
  }

  const solve = defineTask({
    name: "folkways.forge.solve",
    side: "server",
    source: javaTask({
      imports: ["io.github.izakyl.folkways.core.solve.api.Ballistics", "net.minecraft.world.phys.Vec3"],
      body: `
  var model = new Ballistics.Model(2.0, 0.05, 0.99);
  var target = new Vec3(10, 0, 0);
  var shot = Ballistics.solve(model, target).get(0);
  return Ballistics.position(model, shot.aim(), shot.ticks()).distanceTo(target);
  `,
    }),
  });

  const carrying = 'execute if entity @e[type=folkways_vanilla:resident,nbt={HandItems:[{id:"minecraft:apple",Count:4b,tag:{lot:7}}]}]';
  await run(false, async server => {
    await checkItems(server);
    await world.command(server, ["forceload add 0 0"]);
    await checkFacilities(server);
    assert.ok(await server.run(solve) < 1e-6);
    await world.command(server, [
      "fill 0 -61 0 10 -61 2 minecraft:stone",
      "setblock 0 -60 0 minecraft:chest",
      "setblock 10 -60 0 minecraft:chest",
      "item replace block 0 -60 0 container.0 with minecraft:apple{lot:8} 3",
      "item replace block 0 -60 0 container.1 with minecraft:apple{lot:7} 6",
      "folkways found 1 -60 0",
      "folkways register 0 -60 0",
      "folkways register 10 -60 0",
      "folkways stock 10 -60 0 minecraft:apple{lot:7} 4",
      "execute positioned 1.5 -60 0.5 run folkways recruit",
    ]);
    const pickup = await tick.sprint(server, 10);
    assert.equal(pickup.gameTime - pickup.startGameTime, 10);
    await world.command(server, carrying);
    residentId = await prepareResident(server);
    console.log("Resident collected the matching stack");
  });

  await run(true, async server => {
    await tick.step(server, 2);
    await checkResident(server, residentId);
    await world.command(server, carrying);
    const haul = await tick.sprint(server, 200);
    assert.equal(haul.gameTime - haul.startGameTime, 200);
    assert.equal(haul.frozen, true);
    await world.command(server, [
      'execute if data block 10 -60 0 Items[{id:"minecraft:apple",Count:4b,tag:{lot:7}}]',
      'execute if data block 0 -60 0 Items[{id:"minecraft:apple",Count:2b,tag:{lot:7}}]',
      'execute if data block 0 -60 0 Items[{id:"minecraft:apple",Count:3b,tag:{lot:8}}]',
    ]);
  });
  console.log("Forge haul and restart passed");
}
