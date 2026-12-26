import { is1201, isForge, target } from "../shared/harness/platform.ts";
import { java } from "./java";

export const jechConfig = is1201()
  ? "me.towdium.jecharacters.JechConfig"
  : "me.towdium.jecharacters.config.JechConfig";

export const wheelUp = is1201() ? "1" : "0, 1";

// Fabric has no post-event for the vanilla food bar. Observe each AppleSkin draw
// after Folkways has had the opportunity to cancel it.
const fabricOverlays = [
  ["Saturation", "saturation_level"],
  ["Exhaustion", "exhaustion"],
  ["HungerRestored", "hunger_restored"],
  ["HealthRestored", "health_restored"],
];

const fabric = {
  imports: ["squeek.appleskin.api.event.HUDOverlayEvent"],
  food: undefined,
  listen: fabricOverlays.map(([event, layer]) => `
  HUDOverlayEvent.${event}.EVENT.register(event -> {
    if (!event.isCanceled) {
      fresh.computeIfAbsent("appleskin:${layer}", key -> new AtomicInteger()).incrementAndGet();
    }
  });`).join(""),
};

// AppleSkin 2 draws inside Forge's vanilla overlays. Its own events expose each draw,
// whereas AppleSkin 3 registers named NeoForge HUD layers.
export const hud = target().loader === "fabric" ? fabric : isForge() ? {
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
