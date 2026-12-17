import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const create = defineTask({
  name: "folkways.forge.frames.create",
  side: "server",
  source: javaTask({
    imports: [
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks",
      "org.joml.Vector3i",
      "org.valkyrienskies.mod.api.ValkyrienSkies",
      "org.valkyrienskies.mod.common.VSGameUtilsKt",
    ],
    body: `
var level = ctx.server().overworld();
var ships = VSGameUtilsKt.getShipObjectWorld(level);
var ship = ships.createNewShipAtBlock(new Vector3i(2, -55, 2), false, 1.0,
    ValkyrienSkies.getDimensionId(level));
ship.setStatic(true);
var center = ship.getChunkClaim().getCenterBlockCoordinates(VSGameUtilsKt.getYRange(level), new Vector3i());
return level.setBlockAndUpdate(new BlockPos(center.x(), center.y(), center.z()), Blocks.STONE.defaultBlockState());
`,
  }),
});

const verify = defineTask({
  name: "folkways.forge.frames.verify",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var level = ctx.server().overworld();
for (var frame : WorldSpaces.frames(level)) {
    if (frame.bounds().isEmpty()) continue;
    var box = frame.bounds().get();
    var local = new BlockPos(box.minX(), box.minY(), box.minZ());
    var storage = frame.storage(local);
    if (!level.getBlockState(storage).is(Blocks.STONE)) continue;
    var address = WorldSpaces.at(level, storage);
    var point = Vec3.atBottomCenterOf(local);
    var position = frame.toWorld(point);
    if (WorldSpaces.frame(ctx.server(), frame.id()).isEmpty()
        || WorldSpaces.frame(ctx.server().getLevel(net.minecraft.world.level.Level.NETHER), frame.id()).isPresent()
        || !address.cell().equals(local)
        || !WorldSpaces.storage(level, address).orElseThrow().equals(storage)
        || frame.toLocal(position).distanceToSqr(point) > 1e-8
        || WorldSpaces.world(level, address).orElseThrow().distanceToSqr(position) > 1e-8
        || frame.velocity(point).lengthSqr() > 1e-8) {
        throw new AssertionError("Frame mismatch " + address + " at " + position);
    }
    var feet = frame.toWorld(point.add(0, 1, 0));
    var body = new net.minecraft.world.entity.decoration.ArmorStand(level, feet.x, feet.y, feet.z);
    if (!WorldSpaces.at(body).realm().equals(address.realm())) throw new AssertionError("Standing resident missed ship");
    return frame.id().toString() + "/" + Math.round(position.x);
}
return "";
`,
  }),
});

const move = defineTask({
  name: "folkways.forge.frames.move",
  side: "server",
  source: javaTask({
    imports: [
      "org.joml.Quaterniond",
      "org.joml.Vector3d",
      "org.valkyrienskies.core.impl.game.ShipTeleportDataImpl",
      "org.valkyrienskies.mod.common.VSGameUtilsKt",
    ],
    body: `
var world = VSGameUtilsKt.getShipObjectWorld(ctx.server().overworld());
var ship = world.getLoadedShips().iterator().next();
var target = new Vector3d(ship.getTransform().getPositionInWorld()).add(8, 0, 0);
world.teleportShip(ship, new ShipTeleportDataImpl(target, new Quaterniond().rotateY(Math.PI / 2),
    new Vector3d(), new Vector3d(), ship.getChunkClaimDimension(), null, null));
return true;
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#vs2",
    loader: "forge",
    instance: "frames-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, "forceload add 0 0");
  await tick.sprint(server, 5);
  assert.equal(await server.run(create), true);
  let id;
  for (let attempt = 0; attempt < 30; attempt++) {
    await tick.sprint(server, 5);
    id = await server.run(verify);
    if (id) break;
  }
  assert.ok(id, "No loaded VS2 frame contained the placed block");
  await server.run(move);
  await tick.sprint(server, 10);
  const [beforeId, beforeX] = id.split("/");
  const [afterId, afterX] = (await server.run(verify)).split("/");
  assert.equal(afterId, beforeId);
  assert.equal(Number(afterX) - Number(beforeX), 8);
  console.log("VS2 frame identity, dimensions and coordinate transforms passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}
