// Run under a display with a multi-loader development SDK and the matching JDK.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { delimiter, join } from "node:path";
import { launchPair } from "@izakyl/blockwright-client";
import { minecraft, player, screen, tick, world } from "@izakyl/blockwright-minecraft";

const target = process.argv[2];
const runtimes = { fabric1201: 17, fabric1211: 21, neoforge2612: 25 };
assert.ok(Object.hasOwn(runtimes, target), "Choose one of " + Object.keys(runtimes).join(", "));
const neoforge = target === "neoforge2612";
const agentMod = neoforge ? process.env.NEOFORGE_AGENT : process.env.FABRIC_AGENT;
const resident = neoforge ? "folkways_preview:resident" : "folkways_vanilla:resident";
const home = process.env[`JAVA${runtimes[target]}_HOME`];
if (home) process.env.PATH = join(home, "bin") + delimiter + process.env.PATH;
const id = randomUUID();
const pair = await launchPair({
  loader: neoforge ? "neoforge" : "fabric",
  config: `blockwright-${target}.toml`,
  server: { agentMod, instance: `book-server-${id}` },
  client: { agentMod, instance: `book-client-${id}` },
});

try {
  const mc = minecraft(pair);
  const { server, client } = mc;
  const settle = () => client.settle({ barrier: true });
  const barrel = { x: 1, y: -60, z: 1 };
  await world.command(server, [
    "fill 0 -61 0 9 -61 5 minecraft:stone",
    "tp @p 1.5 -60 3.5",
    "setblock 1 -60 1 minecraft:barrel",
    "setblock 2 -60 1 minecraft:crafting_table",
    "item replace entity @p weapon.mainhand with folkways_core:colony_book",
  ]);
  await tick.sprint(server, 10);
  await settle();
  assert.equal((await player.useItem(client)).consumed, true);
  await settle();
  await player.clickBlock(mc, barrel, { face: "south", button: "left" });
  await settle();
  assert.equal((await world.command(server, "folkways status 1 -60 1")).resultCode, 1);

  await player.clickBlock(mc, { x: 2, y: -60, z: 1 }, { face: "south", button: "left" });
  await settle();
  assert.equal((await world.command(server, "folkways unregister 2 -60 1")).resultCode, 1);
  await world.command(server, [
    "item replace entity @p weapon.offhand with minecraft:bread 5",
    "item replace block 1 -60 1 container.0 with minecraft:bread 3",
  ]);
  await settle();
  await player.useBlock(client, barrel, { face: "south" });
  await settle();
  const status = await world.command(server, "folkways status 1 -60 1");
  assert.equal(status.resultCode, 3);
  assert.match(status.output.join(" "), /3\/5/);
  await player.useItem(client);
  await screen.waitFor(client, "BookViewScreen", { timeoutMs: 8000 });
  await screen.dismiss(client);

  await world.command(server, [
    "item replace entity @p weapon.offhand with minecraft:air",
    "item replace entity @p weapon.mainhand with minecraft:red_bed",
  ]);
  await settle();
  await tick.step(server, 3);
  await player.useBlock(client, { x: 3, y: -61, z: 2 });
  await world.command(server, [
    "execute if block 3 -60 2 minecraft:red_bed",
    "item replace entity @p weapon.mainhand with folkways_core:colony_book",
  ]);
  await settle();
  for (let attempt = 0; attempt < 2; attempt++) {
    await player.useBlock(client, { x: 3, y: -60, z: 2 });
    await tick.sprint(server, 10);
  }
  const residents = await world.command(server, `execute if entity @e[type=${resident}]`);
  assert.equal(residents.resultCode, 1);
  console.log(target, "Colony Book, storage, stock, overview and bed recruitment passed");
} finally {
  await pair.close();
}
