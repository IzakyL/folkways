package io.github.izakyl.folkways.vanilla.cookery.tavern;

import com.github.ysbbbbbb.kaleidoscopetavern.init.ModBlocks;
import io.github.izakyl.folkways.core.base.persist.upgrade.RegistryAliases;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TavernCounters {
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TavernCounterBlockEntity>> COUNTER = TYPES.register("tavern_counter",
        () -> BlockEntityType.Builder.of(TavernCounterBlockEntity::new, ModBlocks.BAR_COUNTER.get()).build(null));
    private TavernCounters() { }
    public static void register(IEventBus bus) {
        RegistryAliases.alias(TYPES, "folkways_cookery:tavern_counter", COUNTER.getId());
        RegistryAliases.register(TYPES, bus);
    }
}
