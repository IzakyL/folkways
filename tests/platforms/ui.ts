import { target } from "../shared/harness/platform.ts";

export const ELEMENTA = target().loader === "fabric";
export const GUI_PACKAGE = ELEMENTA
  ? "io.github.izakyl.folkways.core.elementa.gui"
  : "com.lowdragmc.lowdraglib2.gui";
