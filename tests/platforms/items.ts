import { is1201, isForge, target, usesValueInput } from "../shared/harness/platform.ts";

// The Java task owns the stack and level. Keep all component and registry APIs here.
const CUSTOM_NAME = "net.minecraft.core.component.DataComponents.CUSTOM_NAME";

export function setCustomName(stack: string, component: string) {
  return is1201() ? `${stack}.setHoverName(${component})` : `${stack}.set(${CUSTOM_NAME}, ${component})`;
}

export function customName(stack: string) {
  return is1201() ? `(${stack}.hasCustomHoverName() ? ${stack}.getHoverName() : null)` : `${stack}.get(${CUSTOM_NAME})`;
}

const STACK_CODEC = "net.minecraft.world.item.ItemStack.OPTIONAL_CODEC";
const NBT_OPS = "net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, level.registryAccess())";

export function saveItem(stack: string) {
  if (usesValueInput()) return `${STACK_CODEC}.encodeStart(${NBT_OPS}, ${stack}).getOrThrow()`;
  return is1201() ? `${stack}.save(new net.minecraft.nbt.CompoundTag())` : `${stack}.save(level.registryAccess())`;
}

export function parseItem(tag: string) {
  if (usesValueInput()) return `${STACK_CODEC}.parse(${NBT_OPS}, ${tag}.orElseThrow()).getOrThrow()`;
  return is1201() ? `net.minecraft.world.item.ItemStack.of(${tag})`
    : `net.minecraft.world.item.ItemStack.parseOptional(level.registryAccess(), ${tag})`;
}

/** The value of an entity's CustomName tag: a text component as SNBT, or as JSON in a string before 1.21.5. */
export function entityNameNbt(name: string) {
  return usesValueInput() ? JSON.stringify(name) : `'${JSON.stringify(name)}'`;
}

/** The hens this game has, as summon fields, each with the egg it lays: climate variants arrived in 1.21.5. */
export function henKinds(): { nbt: string; egg: string }[] {
  const temperate = { nbt: "", egg: "minecraft:egg" };
  return usesValueInput() ? [
    temperate,
    { nbt: 'variant:"minecraft:warm",', egg: "minecraft:brown_egg" },
    { nbt: 'variant:"minecraft:cold",', egg: "minecraft:blue_egg" },
  ] : [temperate];
}

// SNBT fragments omit outer braces so callers can supply sibling fields such as Slot.
export function stackNbt(item: string, count: number) {
  return `id:"${item}",` + (is1201() ? `Count:${count}b` : `count:${count}`);
}

export function stackCount(stack: { count?: number; Count?: number }) {
  return stack.Count ?? stack.count ?? 1;
}

// /execute if items arrived after 1.20.1. Both predicates check the physical container.
export function containerHas(position: string, item: string) {
  return is1201() ? `if data block ${position} Items[{id:"${item}"}]`
    : `if items block ${position} container.* ${item}`;
}

// Newer LivingEntity saves a single BlockPos instead of SleepingX/Y/Z.
export function sleepingBedY(nbt: unknown): number | undefined {
  const entity = nbt as { SleepingY?: number; sleeping_pos?: number[] } | undefined;
  return usesValueInput() ? entity?.sleeping_pos?.[1] : entity?.SleepingY;
}

export function playerColonyPath() {
  const root = {
    forge: "ForgeData.PlayerPersisted",
    fabric: '"fabric:attachments"."folkways_core:player_data"',
    neoforge: '"neoforge:attachments"',
  }[target().loader];
  return `${root}."folkways_core:current_colony"`;
}

export function blockColonyPath() {
  if (isForge()) return 'ForgeData."folkways_core:colony"';
  return `"${target().loader}:attachments"."folkways_core:colony_member"`;
}

function bodyKeys() {
  if (target().loader === "fabric") return ["fabric:attachments", "folkways_core:resident", "State"];
  return isForge() ? ["ForgeCaps", "folkways_core:resident", "State"] : ["neoforge:attachments", "folkways_core:body_state"];
}

export function bodyStateNbt(fields: string) {
  return bodyKeys().reduceRight((value, key) => `"${key}":{${value}}`, fields);
}

export function bodyStatePath(quoted = false) {
  return bodyKeys().map(key => quoted ? `"${key}"` : key).join(".");
}

export function bodyState(entityNbt: unknown) {
  return bodyKeys().reduce((value: any, key) => value?.[key], entityNbt as any);
}

export function persistentData() {
  if (target().loader === "fabric") return '"fabric:attachments"."folkways_core:data"';
  return isForge() ? "ForgeData" : "NeoForgeData";
}

export function restoreBlockEntity(target: string, source: string) {
  if (usesValueInput()) {
    return `${target}.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
      net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), ${source}.saveWithoutMetadata(level.registryAccess())))`;
  }
  return is1201() ? `${target}.load(${source}.saveWithoutMetadata())`
    : `${target}.loadWithComponents(${source}.saveWithoutMetadata(level.registryAccess()), level.registryAccess())`;
}
