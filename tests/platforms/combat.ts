import { target, usesValueInput } from "../shared/harness/platform.ts";

const modern = usesValueInput();
const sdl = target().version === "26.4.1";

export const combat = {
  entityTypes: sdl ? "net.minecraft.world.entity.EntityTypes" : "net.minecraft.world.entity.EntityType",
  arrow: modern ? "net.minecraft.world.entity.projectile.arrow.AbstractArrow" : "net.minecraft.world.entity.projectile.AbstractArrow",
  zombie: modern ? "net.minecraft.world.entity.monster.zombie.Zombie" : "net.minecraft.world.entity.monster.Zombie",
  spawn: modern ? "level, net.minecraft.world.entity.EntitySpawnReason.COMMAND" : "level",
  move: modern ? "snapTo" : "moveTo",
  dimensionId: modern ? "identifier()" : "location()",
  millis: modern ? "net.minecraft.util.Util.getMillis()" : "net.minecraft.Util.getMillis()",
  hud: sdl ? "gui.hud" : "gui",
  resize: sdl ? "mc.resizeGui()" : "mc.resizeDisplay()",
  toasts: sdl ? "gui.toastManager()" : modern ? "getToastManager()" : "getToasts()",
  keyboard: sdl ? "InputConstants.Type.KEYBOARD" : "InputConstants.Type.KEYSYM",
  category: modern ? "k.getCategory().id().toString()" : "k.getCategory()",
  expectedCategory: modern ? "folkways_core:rts" : "key.categories.folkways_core.rts",
};

// The RTS bindings all use letters. SDL counts A through Z from scancode 4.
export function letterCode(code: number): number {
  return sdl ? code - 65 + 4 : code;
}
