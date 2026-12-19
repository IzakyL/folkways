import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

export const moveShip = defineTask({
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
