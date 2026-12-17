import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const well = defineTask({
  name: "folkways.forge.patterns",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Commission",
      "io.github.izakyl.folkways.core.build.draft.Drawn",
      "io.github.izakyl.folkways.core.build.draft.Hint",
      "io.github.izakyl.folkways.core.build.draft.Patterns",
      "io.github.izakyl.folkways.core.build.draft.World",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var level = ctx.server().overworld();
var id = new ResourceLocation("folkways_vanilla", "timber/well");
var pattern = Patterns.find(id).orElseThrow();
var zone = new Hint.Zone(new BlockPos(2, -60, 2), new BlockPos(12, -60, 12));
var commission = new Commission(zone, Chosen.defaults(pattern.knobs()), World.of(level), Direction.NORTH, 42L);
var drawing = pattern.drawOn(commission);
if (!(drawing instanceof Drawn.Ready ready)) {
    throw new AssertionError("Well drawing failed: " + drawing);
}
if (!ready.missing().isEmpty()) throw new AssertionError("Missing blocks: " + ready.missing());
var cells = ready.draft().cells();
if (cells.stream().noneMatch(cell -> cell.state().is(Blocks.CAULDRON))) {
    throw new AssertionError("Missing well bucket");
}
return cells.size();
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml",
    loader: "forge",
    instance: "patterns-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, "forceload add 0 0");
  await tick.sprint(server, 20);
  const cells = await server.run(well);
  assert.ok(cells > 0);
  console.log("Forge built-in timber well generated", cells, "cells");
} finally {
  await game?.close();
  await driver.closeAsync();
}
