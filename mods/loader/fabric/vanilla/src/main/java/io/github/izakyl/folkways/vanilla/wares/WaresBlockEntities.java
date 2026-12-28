package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class WaresBlockEntities {
    private static final BlockEntityType<WorkSiteBlockEntity> TYPE = FabricBlockEntityTypeBuilder
        .create(WorkSiteBlockEntity::new, WorkSiteBlocks.WITHOUT_VANILLA_BLOCK_ENTITY.toArray(Block[]::new)).build();
    public static final Supplier<BlockEntityType<WorkSiteBlockEntity>> WORK_SITE = () -> TYPE;

    private WaresBlockEntities() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, PlatformIds.of("folkways_vanilla", "work_site"), TYPE);
    }
}
