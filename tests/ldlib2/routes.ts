import { ELEMENTA, GUI_PACKAGE } from "../platforms/ui.ts";
import { target } from "../shared/harness/platform.ts";
import type { reflect } from "@izakyl/blockwright-minecraft";

type SymbolDeclaration = reflect.SymbolDeclaration;

const MODULAR_UI_SCREEN = `${GUI_PACKAGE}.holder.ModularUIScreen`;
const MODULAR_UI_HOLDER = `${GUI_PACKAGE}.holder.IModularUIHolder`;
const ABSTRACT_CONTAINER_SCREEN = "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen";
const MODULAR_UI = `${GUI_PACKAGE}.ui.ModularUI`;
const UI = `${GUI_PACKAGE}.ui.UI`;
const UI_ELEMENT = `${GUI_PACKAGE}.ui.UIElement`;
const BASIC_STYLE = `${GUI_PACKAGE}.ui.style.${ELEMENTA ? "Style" : "BasicStyle"}`;

function getter(className: string): string {
  return `()L${className.replaceAll(".", "/")};`;
}

// ---- routes: every panel member this package touches, declared once ----
//
// The Java module reaches the panel only through the paths built from these declarations (LDLib2 is not on the
// classpath it is checked against), and the adapter's `verify` checks the same declarations with reflect.symbols, so
// a build that renamed a member is reported up front instead of reading as an empty panel.

/** Where the open screen keeps its ModularUI: the screen itself, or its container menu. */
export type PanelHolder = "screen" | "container";

/** From the open screen to its ModularUI, per holder. */
const TO_MODULAR_UI: Record<PanelHolder, SymbolDeclaration[]> = {
  screen: [
    { as: "screen.modularUI", className: MODULAR_UI_SCREEN, field: "modularUI" },
  ],
  // LDLib2 mixes IModularUIHolderMenu into every AbstractContainerMenu, so this covers its own
  // ModularUIContainerMenu and a panel a mod attached to a vanilla menu alike.
  container: [
    { as: "screen.menu", className: ABSTRACT_CONTAINER_SCREEN, field: "menu" },
    {
      as: "menu.modularUI",
      className: MODULAR_UI_HOLDER,
      method: "getModularUI",
      descriptor: getter(MODULAR_UI),
    },
  ],
};

const TO_ROOT_ELEMENT: SymbolDeclaration[] = [
  { as: "modularUI.ui", className: MODULAR_UI, field: "ui" },
  ELEMENTA
    ? { as: "ui.rootElement", className: UI, method: "getRootElement", descriptor: getter(UI_ELEMENT) }
    : { as: "ui.rootElement", className: UI, field: "rootElement" },
];

const TO_LAST_HOVER: SymbolDeclaration[] = [
  {
    as: "modularUI.lastHoveredElement",
    className: MODULAR_UI,
    method: "getLastHoveredElement",
    descriptor: getter(UI_ELEMENT),
  },
];

const TO_LAST_MOUSE_DOWN: SymbolDeclaration[] = [
  {
    as: "modularUI.lastMouseDownElement",
    className: MODULAR_UI,
    method: "getLastMouseDownElement",
    descriptor: getter(UI_ELEMENT),
  },
];

const ELEMENT_CHILDREN: SymbolDeclaration = {
  as: "element.children",
  className: UI_ELEMENT,
  method: "getChildren",
  descriptor: "()Ljava/util/List;",
};

const ELEMENT_STYLE: SymbolDeclaration = {
  as: "element.style",
  className: UI_ELEMENT,
  method: "getStyle",
  descriptor: getter(BASIC_STYLE),
};

/** What every element is read for; each route must resolve on the selected UI build. */
export const ELEMENT_ROUTES: Record<string, SymbolDeclaration[]> = {
  id: [{ as: "element.id", className: UI_ELEMENT, method: "getId", descriptor: "()Ljava/lang/String;" }],
  x: [{ as: "element.positionX", className: UI_ELEMENT, method: "getPositionX", descriptor: "()F" }],
  y: [{ as: "element.positionY", className: UI_ELEMENT, method: "getPositionY", descriptor: "()F" }],
  width: [{ as: "element.sizeWidth", className: UI_ELEMENT, method: "getSizeWidth", descriptor: "()F" }],
  height: [{ as: "element.sizeHeight", className: UI_ELEMENT, method: "getSizeHeight", descriptor: "()F" }],
  contentX: [{ as: "element.contentX", className: UI_ELEMENT, method: "getContentX", descriptor: "()F" }],
  contentY: [{ as: "element.contentY", className: UI_ELEMENT, method: "getContentY", descriptor: "()F" }],
  contentWidth: [{ as: "element.contentWidth", className: UI_ELEMENT, method: "getContentWidth", descriptor: "()F" }],
  contentHeight: [{ as: "element.contentHeight", className: UI_ELEMENT, method: "getContentHeight", descriptor: "()F" }],
  visible: [{ as: "element.isVisible", className: UI_ELEMENT, method: "isVisible", descriptor: "()Z" }],
  active: [{ as: "element.isActive", className: UI_ELEMENT, method: "isActive", descriptor: "()Z" }],
  displayed: [{ as: "element.isDisplayed", className: UI_ELEMENT, method: "isDisplayed", descriptor: "()Z" }],
  classes: [{ as: "element.classes", className: UI_ELEMENT, method: "getClasses", descriptor: "()Ljava/util/Set;" }],
  opacity: [ELEMENT_STYLE, { as: "style.opacity", className: BASIC_STYLE, method: "opacity", descriptor: "()F" }],
  overflowVisible: [
    ELEMENT_STYLE,
    !ELEMENTA && target().version.startsWith("26.")
      ? { as: "style.clip", className: BASIC_STYLE, method: "clip", descriptor: "()Lcom/lowdragmc/lowdraglib2/gui/ui/data/Clip;" }
      : { as: "style.overflowVisible", className: BASIC_STYLE, method: "overflowVisible", descriptor: "()Z" },
  ],
};

/** Read where the element has them and absent elsewhere (subclass members), so they are not declared symbols. */
const BEST_EFFORT_SELECT: Record<string, string> = {
  text: "text.getText().getString()",
  ownText: "getText().getString()",
  slotIndex: "getSlot().index",
  slotItem: "getSlot().getItem().getItemHolder().getRegisteredName()",
  slotCount: "getSlot().getItem().getCount()",
};

export function symbolSegment(symbol: SymbolDeclaration): string {
  if (symbol.field !== undefined) {
    return symbol.field;
  }
  if (symbol.method !== undefined) {
    return `${symbol.method}()`;
  }
  throw new Error(
    `@izakyl/blockwright-ldlib2 symbol ${symbol.as ?? symbol.className} declares neither a field nor a method, `
      + "so no path segment can be built from it",
  );
}

export function symbolPath(route: readonly SymbolDeclaration[]): string {
  return route.map(symbolSegment).join(".");
}

/** Every panel member the routes walk; the adapter's `verify` checks them all. */
export const LDLIB2_SYMBOLS: SymbolDeclaration[] = dedupe([
  ...TO_MODULAR_UI.screen,
  ...(ELEMENTA ? [] : TO_MODULAR_UI.container),
  ...TO_ROOT_ELEMENT,
  ...TO_LAST_MOUSE_DOWN,
  ...TO_LAST_HOVER,
  ELEMENT_CHILDREN,
  ...Object.values(ELEMENT_ROUTES).flat(),
]);

function dedupe(symbols: SymbolDeclaration[]): SymbolDeclaration[] {
  return [...new Set(symbols)];
}

/** The paths the Java module walks (see Panel.java): all built from the declarations above. */
export interface PanelRoutes {
  /** From the open screen to its ModularUI, tried in this order. */
  holders: { screen: string; container?: string };
  /** From the ModularUI to the root element. */
  root: string;
  /** From an element to its children. */
  children: string;
  select: Record<string, string>;
}

export const PANEL_ROUTES: PanelRoutes = {
  holders: {
    screen: symbolPath(TO_MODULAR_UI.screen),
    ...(ELEMENTA ? {} : { container: symbolPath(TO_MODULAR_UI.container) }),
  },
  root: symbolPath(TO_ROOT_ELEMENT),
  children: symbolSegment(ELEMENT_CHILDREN),
  select: {
    ...Object.fromEntries(Object.entries(ELEMENT_ROUTES).map(([name, route]) => [name, symbolPath(route)])),
    ...BEST_EFFORT_SELECT,
  },
};

export const HOVERED_PATH = symbolPath(TO_LAST_HOVER);
export const MOUSE_DOWN_PATH = symbolPath(TO_LAST_MOUSE_DOWN);

