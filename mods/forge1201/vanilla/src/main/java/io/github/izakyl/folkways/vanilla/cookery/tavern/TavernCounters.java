package io.github.izakyl.folkways.vanilla.cookery.tavern;

import com.github.ysbbbbbb.kaleidoscopetavern.init.ModBlocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class TavernCounters {
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");
    public static final RegistryObject<BlockEntityType<TavernCounterBlockEntity>> COUNTER = TYPES.register("tavern_counter",
        () -> BlockEntityType.Builder.of(TavernCounterBlockEntity::new, ModBlocks.BAR_COUNTER.get()).build(null));
    private TavernCounters() { }
    public static void register(IEventBus bus) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(TavernAliases::remap);
        TYPES.register(bus);
    }
}
