import { isForge } from "../shared/harness/platform.ts";
import { java } from "./java";

// AppleSkin 2 draws inside Forge's vanilla overlays. Its own events expose each draw,
// whereas AppleSkin 3 registers named NeoForge HUD layers.
export const hud = isForge() ? {
  imports: [
    "net.minecraftforge.client.event.RenderGuiOverlayEvent",
    "net.minecraftforge.client.gui.overlay.VanillaGuiOverlay",
    "net.minecraftforge.eventbus.api.EventPriority",
    "squeek.appleskin.api.event.HUDOverlayEvent",
  ],
  food: "VanillaGuiOverlay.FOOD_LEVEL.id()",
  listen: `
  ${java.eventBus}.addListener(EventPriority.NORMAL, false, RenderGuiOverlayEvent.Post.class, event -> {
    var name = event.getOverlay().id();
    if (name.equals(VanillaGuiOverlay.FOOD_LEVEL.id())) {
      fresh.computeIfAbsent(name.toString(), key -> new AtomicInteger()).incrementAndGet();
    }
  });
  ${java.eventBus}.addListener(EventPriority.LOWEST, false, HUDOverlayEvent.class, event -> {
    var name = event instanceof HUDOverlayEvent.Saturation ? "saturation_level" : event.getClass().getSimpleName();
    fresh.computeIfAbsent("appleskin:" + name, key -> new AtomicInteger()).incrementAndGet();
  });`,
} : {
  imports: [
    "net.neoforged.neoforge.client.event.RenderGuiLayerEvent",
    "net.neoforged.neoforge.client.gui.VanillaGuiLayers",
  ],
  food: "VanillaGuiLayers.FOOD_LEVEL",
  listen: `
  ${java.eventBus}.addListener((RenderGuiLayerEvent.Post event) -> {
    var name = event.getName();
    if (name.getNamespace().equals("appleskin") || name.equals(VanillaGuiLayers.FOOD_LEVEL)) {
      fresh.computeIfAbsent(name.toString(), key -> new AtomicInteger()).incrementAndGet();
    }
  });`,
};
