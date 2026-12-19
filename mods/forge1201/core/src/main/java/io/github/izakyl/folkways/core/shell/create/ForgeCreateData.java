package io.github.izakyl.folkways.core.shell.create;

import net.createmod.catnip.data.Pair;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class ForgeCreateData {
    private ForgeCreateData() {
    }

    // The 1.20.1 PackageItem stores the order in a fragment tag. An order ID may be negative.
    public static boolean hasOrderData(ItemStack parcel) {
        return parcel.hasTag() && parcel.getTag().contains("Fragment", Tag.TAG_COMPOUND);
    }

    public static <T> T first(Pair<T, ?> pair) {
        return pair.getFirst();
    }
}
