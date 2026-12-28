package io.github.izakyl.folkways.vanilla.wares;


import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class WaresBlockEntities {
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "folkways_vanilla");

    public static final RegistryObject<BlockEntityType<WorkSiteBlockEntity>> WORK_SITE =
        BLOCK_ENTITIES.register("work_site", () -> BlockEntityType.Builder
            .of(WorkSiteBlockEntity::new,
                WorkSiteBlocks.WITHOUT_VANILLA_BLOCK_ENTITY.toArray(new Block[0]))
            .build(null));

    private WaresBlockEntities() {
    }

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
    }
}
