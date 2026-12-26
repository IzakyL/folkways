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

// Fabric's dedicated server omits ClientLevel, which javac tries to resolve among
// getContainer's overloads. Use the same holder that the server overload reads.
export function subLevels(level: string) {
  return target().loader === "fabric"
    ? `((dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder) ${level}).sable$getPlotContainer()`
    : `SubLevelContainer.getContainer(${level})`;
}
