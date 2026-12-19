import { is1201, target } from "../shared/harness/platform.ts";
import { java, serverTick } from "./java.ts";

// These probes stay installed for the lifetime of the game JVM. On Fabric,
// registering after startup puts them after the mod's own listeners.
const fabric = target().loader === "fabric";
const addLast = `${java.eventBus}.addListener(${java.eventPriority}.LOWEST, false, `;

export const benchEvents = {
  workImports: fabric ? ["io.github.izakyl.folkways.core.base.PlatformEvent"] : [],
  onWork: fabric ? "PlatformEvent.listen(" : addLast,
  endTick: fabric
    ? "net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {"
    : `${addLast}${serverTick.event}.class, event -> {
  ${serverTick.guard}
  var server = event.getServer();`,
  // 1.20.1 predates vanilla tick freezing.
  skipFrozen: is1201() ? "" : "if (!server.tickRateManager().runsNormally()) return;",
};
