import { gameVersion, is1201, isForge } from "../shared/harness/platform.ts";

// Java tasks run against the installed game, outside the mod's compilation classpath.
export const epicFight = {
  version: isForge() ? "20.15.3" : "21.17.3.1",
  // Only the 21.x network protocol includes CPPairingAnimationRegistry.
  animationRegistryPairing: !isForge(),
};

export const dataPack = {
  format: gameVersion().packFormat,
  entityTags: is1201() ? "entity_types" : "entity_type",
};

export const java = {
  pendingReloadField: isForge()
    ? 'dev.blockwright.api.MemberNames.field(Minecraft.class, "pendingReload")'
    : '"pendingReload"',
  eventPriority: isForge() ? "net.minecraftforge.eventbus.api.EventPriority" : "net.neoforged.bus.api.EventPriority",
  eventBus: isForge() ? "net.minecraftforge.common.MinecraftForge.EVENT_BUS" : "net.neoforged.neoforge.common.NeoForge.EVENT_BUS",
  bounds: "io.github.izakyl.folkways.core.base.GameBounds",
  parseId: "io.github.izakyl.folkways.core.base.PlatformIds.parse",
  makeId: "io.github.izakyl.folkways.core.base.PlatformIds.of",
  modList: isForge() ? "net.minecraftforge.fml.ModList" : "net.neoforged.fml.ModList",
  fmlPaths: isForge() ? "net.minecraftforge.fml.loading.FMLPaths" : "net.neoforged.fml.loading.FMLPaths",
  packetDistributor: isForge()
    ? "io.github.izakyl.folkways.core.forge.net.PacketDistributor"
    : "net.neoforged.neoforge.network.PacketDistributor",
  melee: isForge()
    ? `ItemSpec.anyOf(java.util.List.of(ItemSpec.of(net.minecraft.tags.ItemTags.SWORDS),
        ItemSpec.of(net.minecraft.tags.ItemTags.AXES), ItemSpec.of(net.minecraftforge.common.Tags.Items.TOOLS_TRIDENTS)))`
    : "ItemSpec.of(net.neoforged.neoforge.common.Tags.Items.MELEE_WEAPON_TOOLS)",
  itemHandler(pos: string) {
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

export const carving = isForge() ? {
  blockInformation: "mod.chiselsandbits.blockinformation.BlockInformation",
  createStorage: "new mod.chiselsandbits.block.entities.storage.SimpleStateEntryStorage(16)",
  load: "load(CandBStructureCodec.encode(storage))",
  storage: "((io.github.izakyl.folkways.core.shell.chiselsandbits.SchematicBits)chiseled).folkways$storage()",
  blockState: "getBlockState()",
} : {
  blockInformation: "mod.chiselsandbits.api.blockinformation.BlockInformation",
  createStorage: "new mod.chiselsandbits.api.block.storage.StateEntryStorage()",
  load: "loadWithComponents(CandBStructureCodec.encode(storage), level.registryAccess())",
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
