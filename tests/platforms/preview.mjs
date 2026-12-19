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
console.log(target, "stock identity, restart, hauling and ballistics passed");
