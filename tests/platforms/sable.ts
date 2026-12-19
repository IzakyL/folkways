import { target } from "../shared/harness/platform.ts";

// Both hooks run before each physics step. Fabric passes the system directly.
export function beforePhysicsStep(body: string) {
  if (target().loader === "fabric") {
    return `dev.ryanhcode.sable.fabric.event.FabricSablePrePhysicsTickEvent.EVENT.register((physics, dt) -> {
      ${body}
    });`;
  }
  return `net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
    (dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent event) -> {
      var physics = event.getPhysicsSystem();
      ${body}
    });`;
}
