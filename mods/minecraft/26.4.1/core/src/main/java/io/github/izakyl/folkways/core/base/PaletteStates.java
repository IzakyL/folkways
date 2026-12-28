package io.github.izakyl.folkways.core.base;

import static net.minecraft.nbt.NbtUtils.readBlockState;

import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Keep persisted Folkways palettes compatible with the bundled pieces and earlier blueprints. */
public final class PaletteStates {
    private PaletteStates() {
    }

    public static BlockState read(HolderGetter<Block> blocks, CompoundTag saved) {
        if (!saved.contains("Name")) {
            return readBlockState(blocks, saved);
        }
        CompoundTag nativeState = new CompoundTag();
        nativeState.put("id", saved.get("Name"));
        Tag properties = saved.get("Properties");
        if (properties != null) {
            nativeState.put("properties", properties);
        }
        return readBlockState(blocks, nativeState);
    }

    public static CompoundTag write(BlockState state) {
        CompoundTag nativeState = NbtUtils.writeBlockState(state);
        CompoundTag saved = new CompoundTag();
        saved.put("Name", nativeState.get("id"));
        Tag properties = nativeState.get("properties");
        if (properties != null) {
            saved.put("Properties", properties);
        }
        return saved;
    }
}
