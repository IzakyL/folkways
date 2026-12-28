import { defineTask, javaTask, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { target, usesValueInput } from "../shared/harness/platform.ts";

// Modern overlays submit vertices directly. Feed their original pose, bounds and float colours
// to the same world-space recorder as vanilla boxes, only while this capture is active.
const observe = defineTask<{ active: boolean }, boolean>({
  name: "folkways.overlay.capture", side: "client",
  source: javaTask({
    imports: [
      "dev.blockwright.api.Hooks",
      "net.minecraft.client.Minecraft",
      "org.joml.Vector3f",
      "dev.blockwright.api.WorldDraw",
      "io.github.izakyl.folkways.core.base.OverlayBoxes",
    ],
    body: `
boolean active = Args.of(ctx).flag("active", false);
OverlayBoxes.observe(active ? (filled, stack, x0, y0, z0, x1, y1, z1, red, green, blue, alpha) -> {
    if (!Hooks.WORLD_DRAW.active()) return;
    var camera = Minecraft.getInstance().gameRenderer.${target().version === "26.4.1" ? "mainCamera" : "getMainCamera"}();
    var origin = camera.position();
    var pose = stack.last().pose();
    var low = pose.transformPosition(new Vector3f((float) x0, (float) y0, (float) z0));
    var high = pose.transformPosition(new Vector3f((float) x1, (float) y1, (float) z1));
    Hooks.WORLD_DRAW.publish(new WorldDraw(filled ? WorldDraw.Kind.FILLED_BOX : WorldDraw.Kind.LINE_BOX,
        null, null, null, origin.x + Math.min(low.x, high.x), origin.y + Math.min(low.y, high.y),
        origin.z + Math.min(low.z, high.z), origin.x + Math.max(low.x, high.x),
        origin.y + Math.max(low.y, high.y), origin.z + Math.max(low.z, high.z), 0, red, green, blue, alpha));
} : null);
return active;
`,
  }),
});

export async function observeOverlayBoxes(client: MinecraftClient, active: boolean) {
  if (usesValueInput()) await client.run(observe, { active });
}
