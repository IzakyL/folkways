package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.work.api.ToolNeed;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;

final class FishingTables {
    // Loot conditions see the actual water origin, dimension, biome and fishing rod.
    static final ResourceLocation DISCOVERIES =
        new ResourceLocation("folkways_vanilla", "gameplay/fishing_discoveries");

    static final ToolNeed ROD = new ToolNeed.Ability(stack -> stack.is(Items.FISHING_ROD));

    private FishingTables() {
    }

    static LootTable fishing(ServerLevel level) {
        return level.getServer().getLootData().getLootTable(BuiltInLootTables.FISHING);
    }

    static LootTable discoveries(ServerLevel level) {
        return level.getServer().getLootData().getLootTable(DISCOVERIES);
    }
}
