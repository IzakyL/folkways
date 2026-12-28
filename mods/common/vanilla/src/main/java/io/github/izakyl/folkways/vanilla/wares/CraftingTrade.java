package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.effect.perk.Perk;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class CraftingTrade {
    public static final ResourceLocation CRAFTING =
        PlatformIds.of("folkways_vanilla", "crafting");
    public static final String QUICK_HANDS = "crafting_quick_hands";

    public static final Stat BATCH = stat("crafting_batch", 1, 8);
    public static final Stat REFUND = stat("crafting_refund", 0, 1);
    public static final Stat BYPRODUCT = stat("crafting_byproduct", 0, 1);
    public static final Stat FURNACE = stat("crafting_furnace", 0, 1);

    private static Stat stat(String name, double base, double max) {
        return new Stat(PlatformIds.of("folkways_vanilla", name), base, 0, max);
    }

    private static double value(int rank, double first, double second, double third) {
        return new double[] {first, second, third}[rank - 1];
    }

    public static final VocationSpec SPEC =
        new VocationSpec(CRAFTING, List.of(
            new Perk(QUICK_HANDS, 3, Perk.Grant.haste(CRAFTING, () -> List.of(1 / 1.15, 1 / 1.3, 1 / 1.5))),
            new Perk("crafting_batch", 3, rank -> List.of(Modifier.add(BATCH, value(rank, 1, 2, 3)))),
            new Perk("crafting_frugal", 3, rank -> List.of(Modifier.add(REFUND, value(rank, .05, .1, .15)))),
            new Perk("crafting_byproducts", 3, rank -> List.of(Modifier.add(BYPRODUCT, value(rank, .1, .2, .3)))),
            new Perk("crafting_furnace", 3, rank -> List.of(Modifier.add(FURNACE, value(rank, .1, .2, .3))))));

    private CraftingTrade() {
    }
}
