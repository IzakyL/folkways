import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const dispatch = defineTask({
  name: "folkways.forge.create",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Controls",
      "io.github.izakyl.folkways.core.facility.api.control.Readings",
      "io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks",
      "io.github.izakyl.folkways.core.shell.create.kinetic.CreateCranks",
      "io.github.izakyl.folkways.core.shell.create.kinetic.CreateFans",
      "io.github.izakyl.folkways.core.shell.create.rail.domain.TransitNetworks",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
if (!TransitNetworks.get().isAvailable()) throw new AssertionError("Missing railway network");
if (Readings.probe(CreateFans.PROCESSING).isEmpty() || Readings.probe(CreateFans.UNPROCESSED).isEmpty()) {
    throw new AssertionError("Missing fan readings");
}
var crank = WorldPos.of(level, new BlockPos(2, -60, 1));
if (Controls.signal(level, crank, CreateCranks.PART).isEmpty()) throw new AssertionError("Missing crank control");

var network = PackageNetworks.get();
var box = new BlockPos(1, -60, 1);
var stack = new ItemStack(Items.APPLE, 7);
stack.getOrCreateTag().putInt("lot", 113);
var parcel = network.pack(List.of(stack), "Depot", -23).orElseThrow();
if (!network.send(level, box, parcel)) throw new AssertionError("Postbox refused the parcel");
if (!network.collectFrom(level, box, 23).isEmpty()) throw new AssertionError("Collected the wrong order");
var goods = network.collectFrom(level, box, -23);
if (goods.size() != 1 || !ItemStack.isSameItemSameTags(goods.get(0), stack)) {
    throw new AssertionError("Packed goods lost their identity");
}
if (!network.parcelsAt(level, box).isEmpty()) throw new AssertionError("Collected parcel still in postbox");
return goods.get(0).getCount();
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#create",
    loader: "forge",
    instance: "create-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  console.log("Starting", game.instanceDir);
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, [
    "forceload add 0 0",
    "fill 1 -61 1 2 -61 1 stone",
    "setblock 1 -60 1 create:white_postbox",
    "setblock 2 -60 1 create:hand_crank[facing=up]",
  ]);
  await tick.sprint(server, 20);
  assert.equal(await server.run(dispatch), 7);
  console.log("Forge Create networks, parcel transfer and mechanism registrations passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}
