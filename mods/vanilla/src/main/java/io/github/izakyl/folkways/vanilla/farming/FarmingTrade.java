package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.effect.Flag;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.effect.perk.Perk;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;

public final class FarmingTrade {
    public static final ResourceLocation VOCATION =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "farming");

    public static final String QUICK_HANDS = "farming_quick_hands";
    public static final String REPLANT = "farming_replant";

    public static final String CHAIN_HARVEST = "farming_chain_harvest";
    public static final String BOUNTIFUL = "farming_bountiful";
    public static final String CARE = "farming_care";
    public static final Stat CHAIN = stat("chain_harvest", 7);
    public static final Stat HARVEST_BONUS = stat("harvest_bonus", 1);
    public static final Stat SEED_SAVING = stat("seed_saving", 1);
    public static final Stat GROWTH = stat("crop_growth", 1);

    private static Stat stat(String name, double max) {
        return new Stat(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", name), 0, 0, max);
    }

    // Whether a crop cut whole is sown again from its own seed as it is cut.
    public static final Flag REPLANTS = new Flag(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "replants"));

    public static final VocationSpec SPEC = new VocationSpec(VOCATION,
        List.of(
            new Perk(QUICK_HANDS, 3, Perk.Grant.haste(VOCATION, FolkwaysVanillaConfig::farmingHaste)),
            new Perk(CHAIN_HARVEST, 3, Perk.Grant.added(CHAIN, () -> List.of(1, 2, 4))),
            new Perk(BOUNTIFUL, 3, Perk.Grant.added(HARVEST_BONUS, () -> List.of(.1, .2, .35))),
            new Perk(REPLANT, 3, rank -> List.of(Modifier.grant(REPLANTS),
                Modifier.add(SEED_SAVING, new double[] {0, .15, .3}[rank - 1]))),
            new Perk(CARE, 3, Perk.Grant.added(GROWTH, () -> List.of(.1, .2, .35)))),
        List.of(ItemSpec.of(ItemTags.HOES)));

    private FarmingTrade() {
    }
}
