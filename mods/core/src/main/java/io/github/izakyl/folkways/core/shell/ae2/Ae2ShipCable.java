package io.github.izakyl.folkways.core.shell.ae2;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.work.api.Need;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** The one multipart block the ship router makes: an unconfigured central glass cable, with no side parts. */
public final class Ae2ShipCable {

    private static final ResourceLocation BUS = ResourceLocation.parse("ae2:cable_bus");
    private static final ResourceLocation GLASS = ResourceLocation.parse("ae2:fluix_glass_cable");

    private Ae2ShipCable() {
    }

    public static CompoundTag data() {
        CompoundTag part = new CompoundTag();
        part.putString("id", GLASS.toString());
        CompoundTag bus = new CompoundTag();
        bus.putString("id", BUS.toString());
        bus.put("cable", part);
        return bus;
    }

    /** Only this exact, inventory-free configuration may bypass the ordinary schematic NBT filtering. */
    public static boolean matches(BlockState state, BlockData data) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(BUS) && data.tag().equals(data());
    }

    public static Need material() {
        return new Need(ItemSpec.of(GLASS), 1);
    }
}
