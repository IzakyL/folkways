import { gameVersion, is1201, isForge, target, usesValueInput } from "../shared/harness/platform.ts";

// Java tasks run against the installed game, outside the mod's compilation classpath.
export const epicFight = {
  version: isForge() ? "20.15.3" : "21.17.3.1",
  // Only the 21.x network protocol includes CPPairingAnimationRegistry.
  animationRegistryPairing: !isForge(),
};

export const dataPack = {
  format: gameVersion().packFormat,
  serverFormat: usesValueInput() ? "packVersion(PackType.SERVER_DATA).major()" : "getPackVersion(PackType.SERVER_DATA)",
  metadata(format: number) {
    return usesValueInput() ? { min_format: format, max_format: format } : { pack_format: format };
  },
  entityTags: is1201() ? "entity_types" : "entity_type",
};

// Ponder for 26.1 moved its client classes.
export const ponder = usesValueInput() ? {
  ui: "net.createmod.ponder.impl.client.gui.PonderUI",
  textWindow: "net.createmod.ponder.impl.client.element.TextWindowElement",
  sceneId: "getSceneId()",
} : {
  ui: "net.createmod.ponder.foundation.ui.PonderUI",
  textWindow: "net.createmod.ponder.foundation.element.TextWindowElement",
  sceneId: "getId()",
};

export const java = {
  renderedSections: is1201() ? "countRenderedChunks()"
    : target().version === "26.4.1" ? "visibleSections().size()" : "countRenderedSections()",
  visitStyles: target().version === "26.4.1" ? "visitWithoutResult" : "visit",
  resizeGui: target().version.startsWith("26.") ? "resizeGui()" : "resizeDisplay()",
  overlay: target().version === "26.4.1" ? "gui.overlay()" : "getOverlay()",
  // Brigadier's ResultConsumer also receives the command context on 1.20.1.
  commandResultArgs: is1201() ? "command, success, value" : "success, value",
  idClass: usesValueInput() ? "net.minecraft.resources.Identifier" : "net.minecraft.resources.ResourceLocation",
  idType: usesValueInput() ? "Identifier" : "ResourceLocation",
  utilClass: usesValueInput() ? "net.minecraft.util.Util" : "net.minecraft.Util",
  parcelSlots: target().loader === "fabric" ? "getSlotCount()" : "getSlots()",
  parcelHasOrder: is1201()
    ? 'stack.hasTag() && stack.getTag().contains("Fragment", net.minecraft.nbt.Tag.TAG_COMPOUND)'
    : "PackageItem.hasOrderData(stack)",
  pendingReloadField: isForge()
    ? 'dev.blockwright.api.MemberNames.field(Minecraft.class, "pendingReload")'
    : '"pendingReload"',
  eventPriority: isForge() ? "net.minecraftforge.eventbus.api.EventPriority" : "net.neoforged.bus.api.EventPriority",
  eventBus: isForge() ? "net.minecraftforge.common.MinecraftForge.EVENT_BUS" : "net.neoforged.neoforge.common.NeoForge.EVENT_BUS",
  bounds: "io.github.izakyl.folkways.core.base.GameBounds",
  parseId: "io.github.izakyl.folkways.core.base.PlatformIds.parse",
  makeId: "io.github.izakyl.folkways.core.base.PlatformIds.of",
  runtime: "io.github.izakyl.folkways.core.base.GameRuntime",
  packets: "io.github.izakyl.folkways.core.base.Packets",
  melee: is1201()
    ? `ItemSpec.anyOf(java.util.List.of(ItemSpec.of(net.minecraft.tags.ItemTags.SWORDS),
        ItemSpec.of(net.minecraft.tags.ItemTags.AXES), ItemSpec.of(net.minecraft.world.item.Items.TRIDENT)))`
    : `ItemSpec.of(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
        io.github.izakyl.folkways.core.base.PlatformIds.of("c", "tools/melee_weapon")))`,
  // Missing keys are expected while a probe waits for its asynchronous reply.
  tagString(key: string) {
    return usesValueInput() ? `getStringOr("${key}", "")` : `getString("${key}")`;
  },
  itemHandler(pos: string) {
    if (target().loader === "fabric") {
      return `io.github.izakyl.folkways.core.facility.internal.StorageSlots.find(level, ${pos}, null)`;
    }
    return isForge()
      ? `level.getBlockEntity(${pos}).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null)`
      : `level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, ${pos}, null)`;
  },
  saveBlock: is1201() ? "saveWithoutMetadata()" : "saveWithoutMetadata(level.registryAccess())",
  componentRoundTrip(component: string) {
    return is1201()
      ? `Component.Serializer.fromJson(Component.Serializer.toJson(${component}))`
      : `net.minecraft.network.chat.ComponentSerialization.CODEC.parse(JsonOps.INSTANCE,
            net.minecraft.network.chat.ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, ${component}).getOrThrow()).getOrThrow()`;
  },
};

export const serverTick = isForge() ? {
  event: "net.minecraftforge.event.TickEvent.ServerTickEvent",
  guard: "if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;",
  registration: "net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, net.minecraftforge.event.TickEvent.ServerTickEvent.class",
} : {
  event: "net.neoforged.neoforge.event.tick.ServerTickEvent.Post",
  guard: "",
  registration: "net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class",
};

export const golems = usesValueInput() ? {
  attack: "zombie.doHurtTarget(level, golem)",
  // Modular Golems 26 returns an ItemStackTemplate when choosing a material.
  materialStack: ".create()",
} : {
  attack: "zombie.doHurtTarget(golem)",
  materialStack: "",
};

export const registryItem = usesValueInput() ? "BuiltInRegistries.ITEM.getValue" : "BuiltInRegistries.ITEM.get";
export const parseCompound = usesValueInput() ? "TagParser.parseCompoundFully" : "TagParser.parseTag";

export const carving = is1201() ? {
  blockInformation: "mod.chiselsandbits.blockinformation.BlockInformation",
  createStorage: "new mod.chiselsandbits.block.entities.storage.SimpleStateEntryStorage(16)",
  storage: "((io.github.izakyl.folkways.core.shell.chiselsandbits.SchematicBits)chiseled).folkways$storage()",
  blockState: "getBlockState()",
} : {
  blockInformation: "mod.chiselsandbits.api.blockinformation.BlockInformation",
  createStorage: "new mod.chiselsandbits.api.block.storage.StateEntryStorage()",
  storage: "chiseled.payload().storage()",
  blockState: "blockState()",
};

export function damagedItem(item: string, damage: number) {
  return is1201() ? `${item}{Damage:${damage}}` : `${item}[minecraft:damage=${damage}]`;
}

export function namedTool(id: string, text: string, damage: number) {
  const name = JSON.stringify({ text });
  return is1201()
    ? { id, Count: 1, tag: { display: { Name: name }, Damage: damage } }
    : { id, count: 1, components: { "minecraft:custom_name": name, "minecraft:damage": damage } };
}
