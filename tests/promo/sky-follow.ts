import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// Follow the rendered entity, not a timed camera path. Server and client can see the gate open
// on different frames, and the second pod disappears as Liberate takes over on the ground.
export const FOLLOW_POD = defineTask<{ pod: string; close: boolean; ground?: number }, boolean>({
  name: "folkways.promo.follow-pod", side: "client",
  source: javaTask({
    imports: [
      "blockwright.minecraft.core.client.View",
      "dev.blockwright.api.CameraPose",
      "net.minecraft.client.Minecraft",
      "net.minecraft.world.phys.Vec3",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodEntity",
    ],
    body: `
var mc = Minecraft.getInstance();
var args = Args.of(ctx);
var id = UUID.fromString(args.string("pod"));
boolean close = Boolean.TRUE.equals(args.value("close"));
for (var entity : mc.level.entitiesForRendering()) {
    if (!(entity instanceof DropPodEntity pod) || !pod.getUUID().equals(id)) continue;
    if (!pod.docked()) throw new IllegalStateException("Pod already left the gate");
    double height = pod.getY();
    double ground = args.value("ground") == null ? 72 : args.number("ground");
    View.holdFov(mc, close ? 53 : 61);
    View.holdCamera(partial -> {
        var point = pod.getPosition(partial);
        double y = pod.isRemoved() ? ground : point.y;
        double progress = Math.clamp((height - y) / (height - ground), 0, 1);
        double blend = progress * progress * (3 - 2 * progress);
        // Start below the hull and roll over the falling group to reveal the courtyard.
        double above = close ? -3.5 + 6.6 * blend : -5 + 12 * blend;
        double back = close ? 5.8 + 1.4 * blend : 10;
        double side = close ? -1.8 + 2 * blend : 3.5 - 6 * blend;
        var target = new Vec3(point.x + (close ? 1.1 : 0), y + 1, point.z);
        var eye = target.add(side, above, back);
        float yaw = (float) Math.toDegrees(Math.atan2(side, -back));
        float pitch = (float) Math.toDegrees(Math.atan2(above, Math.hypot(back, side)));
        return new CameraPose(true, eye.x, eye.y, eye.z, true, yaw, pitch);
    });
    return true;
}
throw new IllegalStateException("Missing pod " + id);
`,
  }),
});
