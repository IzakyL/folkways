import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const mount = defineTask({
  name: "folkways.forge.cbc",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Controls",
      "io.github.izakyl.folkways.core.facility.api.Ports",
      "io.github.izakyl.folkways.core.facility.api.control.Readings",
      "io.github.izakyl.folkways.core.facility.api.control.ResourceKind",
      "io.github.izakyl.folkways.core.facility.api.control.Value",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock",
    ],
    body: `
var level = ctx.server().overworld();
var pos = new BlockPos(5, -55, 5);
var anchor = WorldPos.of(level, pos);
var aim = Controls.signal(level, anchor, "aim").orElseThrow();
Controls.signal(level, anchor, "fire").orElseThrow();
Ports.at(level, anchor, ResourceKind.ITEM, "breech").orElseThrow();
var assembled = Readings.of(new ResourceLocation("folkways_core", "cbc/assembled"), anchor)
    .orElseThrow().read(level).orElseThrow();
if (assembled.equals(Value.of(false))) {
    for (int i = -1; i <= 2; i++) {
        BigCannonBlock.onPlace(level, pos.offset(i, 2, 0));
    }
    return false;
}
aim.feedback().orElseThrow().read(level).orElseThrow();
aim.readings().get("ballistics").read(level).orElseThrow();
return assembled.equals(Value.of(true));
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#cbc",
    loader: "forge",
    instance: "cbc-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  console.log("Starting", game.instanceDir);
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, [
    "forceload add 0 0",
    "setblock 5 -55 5 createbigcannons:cannon_mount[facing=east]",
    "setblock 5 -53 5 createbigcannons:bronze_cannon_chamber[facing=east]",
    "fill 6 -53 5 7 -53 5 createbigcannons:bronze_cannon_barrel[facing=east]",
    "setblock 4 -53 5 createbigcannons:bronze_quickfiring_breech[facing=east]",
  ]);
  await tick.sprint(server, 5);
  assert.equal(await server.run(mount), false);
  await world.command(server, ["setblock 4 -55 5 redstone_block"]);
  await tick.sprint(server, 5);
  assert.equal(await server.run(mount), true);
  console.log("Forge CBC controls, breech, assembly and ballistics passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}
