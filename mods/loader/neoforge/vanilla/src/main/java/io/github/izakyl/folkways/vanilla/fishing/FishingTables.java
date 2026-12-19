package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.work.api.ToolNeed;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.ItemAbilities;

final class FishingTables {
    // Loot conditions see the actual water origin, dimension, biome and fishing rod.
    static final ResourceKey<LootTable> DISCOVERIES = ResourceKey.create(Registries.LOOT_TABLE,
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "gameplay/fishing_discoveries"));

    static final ToolNeed ROD = new ToolNeed.Ability(ItemAbilities.FISHING_ROD_CAST);

    private FishingTables() {
    }

    static LootTable fishing(ServerLevel level) {
        return level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
    }

    static LootTable discoveries(ServerLevel level) {
        return level.getServer().reloadableRegistries().getLootTable(DISCOVERIES);
    }
}
