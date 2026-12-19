package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import java.util.Optional;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.Tags;

/** Loadout descriptors for the common Minecraft weapons. */
public final class LoadoutRegistry {
    private LoadoutRegistry() {
    }

    /** Registers the common kinds first, so every extension registered after them is asked before them. */
    public static void install() {
        Loadouts.register(new ResourceLocation("folkways_vanilla", "melee"),
            new Ordinary("melee", ItemSpec.anyOf(List.of(ItemSpec.of(ItemTags.SWORDS), ItemSpec.of(ItemTags.AXES), ItemSpec.of(Tags.Items.TOOLS_TRIDENTS))), false));
        Loadouts.register(new ResourceLocation("folkways_vanilla", "bow"),
            new Ordinary("bow", ItemSpec.of(Items.BOW), true));
        Loadouts.register(new ResourceLocation("folkways_vanilla", "crossbow"),
            new Ordinary("crossbow", ItemSpec.of(Items.CROSSBOW), true));
    }

    private record Ordinary(String name, ItemSpec weapon, boolean ranged) implements LoadoutProvider {

        @Override
        public boolean accepts(ItemStack stack) {
            return Goods.matches(stack, weapon);
        }

        @Override
        public boolean ranged(ItemStack stack) {
            return ranged;
        }

        @Override
        public double range(ItemStack stack) {
            return name.equals("bow") ? 15 : ranged ? 8 : 4.5;
        }

        @Override
        public int cycleTicks(ItemStack stack) {
            return name.equals("crossbow") ? 25 : ranged ? 20 : 10;
        }

        @Override
        public Optional<ItemSpec> ammunition(ItemStack stack) {
            return ranged ? Optional.of(ItemSpec.of(ItemTags.ARROWS)) : Optional.empty();
        }

        @Override
        public List<ItemStack> loadedAmmunition(ItemStack stack) {
            var charged = ChargedAmmunition.read(stack);
            return charged == null ? List.of() : charged.stream().map(ItemStack::copy).toList();
        }

        @Override
        public int roundsLoaded(ItemStack stack, ItemSpec ammunition) {
            var charged = ChargedAmmunition.read(stack);
            return charged == null
                ? 0
                : charged.stream()
                .filter(item -> Goods.matches(item, ammunition))
                .mapToInt(ItemStack::getCount)
                .sum();
        }
    }
}
