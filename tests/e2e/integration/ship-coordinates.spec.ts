import assert from "node:assert/strict";
import { test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { withServer } from "../../shared/harness/server";
import { is1201 } from "../../shared/harness/platform";
import { moveShip, shipWorld } from "../../platforms/vs2";

const create = defineTask({
  name: "folkways.forge.frames.create",
  side: "server",
  source: javaTask({
    imports: [
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks",
      "org.joml.Vector3i",
      "org.valkyrienskies.mod.api.ValkyrienSkies",
      "org.valkyrienskies.mod.common.IShipObjectWorldServerProvider",
      "org.valkyrienskies.mod.common.VSGameUtilsKt",
    ],
    body: `
var level = ctx.server().overworld();
var ships = ${shipWorld};
var ship = ships.createNewShipAtBlock(new Vector3i(2, -55, 2), false, 1.0,
    ValkyrienSkies.getDimensionId(level));
ship.setStatic(true);
var center = ship.getChunkClaim().getCenterBlockCoordinates(VSGameUtilsKt.getYRange(level), new Vector3i());
return level.setBlockAndUpdate(new BlockPos(center.x(), center.y(), center.z()), Blocks.STONE.defaultBlockState());
`,
  }),
});

const verify = defineTask<void, string>({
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

test("Valkyrien Skies frame identity survives translation and rotation", async () => {
  test.skip(!is1201(), "This fixture creates and teleports a Valkyrien Skies 2 ship.");
  await withServer("frames", { forge: "vs2" }, async server => {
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
    await server.run(moveShip);
    await tick.sprint(server, 10);
    const [beforeId, beforeX] = id.split("/");
    const [afterId, afterX] = (await server.run(verify)).split("/");
    assert.equal(afterId, beforeId);
    assert.equal(Number(afterX) - Number(beforeX), 8);
  });
});
