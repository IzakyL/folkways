// Run the same storage and save/reload assertions against the three development builds.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { delimiter, join } from "node:path";
import { BlockwrightDriver } from "@izakyl/blockwright-client";
import { minecraft, tick, world } from "@izakyl/blockwright-minecraft";

const platforms = {
  fabric1201: { loader: "fabric", java: 17 },
  fabric1211: { loader: "fabric", java: 21 },
  neoforge2612: { loader: "neoforge", java: 25 },
};
const target = process.argv[2];
if (!Object.hasOwn(platforms, target)) {
  throw new Error("Choose a platform from " + Object.keys(platforms).join(", "));
}
const { loader, java } = platforms[target];
const home = process.env[`JAVA${java}_HOME`];
if (home) process.env.PATH = join(home, "bin") + delimiter + process.env.PATH;
const instance = target + "-" + randomUUID();
const apple = target === "fabric1201"
  ? "minecraft:apple{lot:7}"
  : "minecraft:apple[minecraft:custom_data={lot:7}]";

async function run(reload) {
  const driver = new BlockwrightDriver();
  let game;
  let saved = false;
  try {
    game = await driver.launch("server", {
      config: `blockwright-${target}.toml`, loader, instance, reuseInstanceDir: reload,
    });
    await game.waitForReady({ timeoutMs: 180_000 });
    const server = minecraft.server(game);
    assert.equal((await tick.status(server)).frozen, true);
    if (!reload) {
      await world.command(server, [
        "forceload add 0 0",
        "fill 0 -61 0 12 -61 3 minecraft:stone",
        "setblock 1 -60 1 minecraft:barrel",
        "setblock 10 -60 1 minecraft:chest",
        "folkways found 0 -60 0",
        "setblock 10 -60 2 minecraft:crafting_table",
        "folkways workshop 10 -60 2",
        "folkways register 1 -60 1",
        "folkways register 10 -60 1",
        `item replace block 10 -60 1 container.0 with ${apple} 5`,
        `folkways stock 10 -60 1 ${apple} 3`,
        `item replace block 1 -60 1 container.0 with ${apple} 2`,
        "item replace block 1 -60 1 container.1 with minecraft:apple 3",
        `folkways stock 1 -60 1 ${apple} 4`,
      ]);
    }
    await tick.step(server, 2);
    const status = await world.command(server, "folkways status 1 -60 1");
    assert.equal(status.resultCode, 2, "only the tagged apples count towards the order");
    const shots = await world.command(server, "execute positioned 0 65 0 run folkways ballistics 10 65 0");
    assert.equal(shots.resultCode, 2);
    if (reload) {
      await world.command(server, "execute positioned 9.5 -60 1.5 run folkways recruit");
      await tick.sprint(server, 250);
      const destination = await world.command(server, "folkways status 1 -60 1");
      const source = await world.command(server, "folkways status 10 -60 1");
      assert.equal(destination.resultCode, 4, "resident filled the target after restart");
      assert.equal(source.resultCode, 3, "resident left the reserved supply in place");
      await world.command(server, [
        "folkways stock 10 -60 1 minecraft:oak_planks 1",
        "item replace block 10 -60 1 container.1 with minecraft:oak_planks 2",
        "folkways stock 1 -60 1 minecraft:stick 4",
      ]);
      await tick.sprint(server, 150);
      const stock = async x => (await world.command(server, `folkways status ${x} -60 1`, { allowFailure: true })).resultCode;
      assert.equal(await stock(10), 2, "insufficient unreserved ingredients leave the source untouched");
      assert.equal(await stock(1), 0);
      await world.command(server, "item replace block 10 -60 1 container.2 with minecraft:spruce_planks 1");
      await tick.sprint(server, 300);
      assert.equal(await stock(10), 1, "crafting preserves the oak reserve");
      assert.equal(await stock(1), 4, "the resident crafts and delivers a mixed-plank recipe");
      await world.command(server, "execute unless data block 10 -60 1 Items[{id:\"minecraft:spruce_planks\"}]");
      await world.command(server, "folkways unregister 10 -60 2");
      await world.command(server, ["folkways clear 1 -60 1", "folkways unregister 1 -60 1"]);
      assert.equal((await world.command(server, "folkways status 1 -60 1", { allowFailure: true })).success, false);
    }
    assert.equal((await world.stop(server)).exited, true);
    saved = true;
  } finally {
    try {
      await game?.close({ keepInstanceDir: saved && !reload });
    } finally {
      await driver.closeAsync();
    }
  }
}

await run(false);
await run(true);
console.log(target, "stock identity, restart, hauling, crafting and ballistics passed");
