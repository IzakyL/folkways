package io.github.izakyl.folkways.vanilla.cookery.orchard;

import io.github.izakyl.folkways.vanilla.farming.BerryBush;
import io.github.izakyl.folkways.vanilla.farming.CropBehaviors;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Kaleidoscope Orchard on the farm: its fruit trees, grafted from the one fruit-tree sapling, are offered to fell or to
 * pick, and its blueberries are picked like sweet berries. Strawberries are an ordinary crop and need nothing here.
 *
 * <p>Orchard still adds and drops fruit between releases while reporting the same version, so its blocks and items are
 * found by name and whatever a release lacks is left out.
 */
public final class OrchardSupport {
    private static final String NS = "kaleidoscope_orchard";
    private static boolean registered;

    private OrchardSupport() {
    }

    public static synchronized void register() {
        if (registered) return;
        Map<Block, Item> fruits = new LinkedHashMap<>();
        fruits.put(block("apple_leaves"), Items.APPLE);
        fruits.put(block("orange_leaves"), item("orange"));
        fruits.put(block("kiwi_leaves"), item("kiwi"));
        fruits.put(block("lemon_leaves"), item("lemon"));
        fruits.remove(Blocks.AIR);
        fruits.values().removeIf(fruit -> fruit == Items.AIR);
        FruitPicking picking = new FruitPicking(fruits);
        Item sapling = item("fruit_tree_sapling");
        if (sapling != Items.AIR) {
            tree(block("fruit_tree_sapling"), sapling, Items.AIR, picking);
            tree(block("orange_sapling"), sapling, item("orange"), picking);
            tree(block("kiwi_sapling"), sapling, item("kiwi"), picking);
            tree(block("lemon_sapling"), sapling, item("lemon"), picking);
        }
        Block blueberries = block("blueberry_bush");
        Item blueberry = item("blueberry");
        if (blueberries != Blocks.AIR && blueberry != Items.AIR) {
            CropBehaviors.register(new BerryBush(blueberries, blueberry));
        }
        registered = true;
    }

    // A grafted tree is left out with its fruit: there is nothing to graft it with.
    private static void tree(Block block, Item sapling, Item graft, FruitPicking picking) {
        boolean grafted = block != BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(NS, "fruit_tree_sapling"));
        if (block == Blocks.AIR || grafted && graft == Items.AIR) return;
        CropBehaviors.register(new FruitTree(block, sapling, grafted ? Optional.of(graft) : Optional.empty(), picking));
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(NS, name));
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(NS, name));
    }
}
