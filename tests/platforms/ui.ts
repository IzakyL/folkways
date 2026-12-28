import type { reflect } from "@izakyl/blockwright-minecraft";
import { target } from "../shared/harness/platform.ts";

export const ELEMENTA = target().loader === "fabric";
export const GUI_PACKAGE = ELEMENTA
  ? "io.github.izakyl.folkways.core.elementa.gui"
  : "com.lowdragmc.lowdraglib2.gui";

// In 26.4 the GUI holds the current screen. Share this route across layout probes and Java tasks.
export const SCREEN_ACCESS: reflect.SymbolDeclaration[] = target().version === "26.4.1" ? [
  { as: "minecraft.gui", className: "net.minecraft.client.Minecraft", field: "gui" },
  { as: "minecraft.screen", className: "net.minecraft.client.gui.Gui", method: "screen", descriptor: "()Lnet/minecraft/client/gui/screens/Screen;" },
] : [
  { as: "minecraft.screen", className: "net.minecraft.client.Minecraft", field: "screen" },
];
