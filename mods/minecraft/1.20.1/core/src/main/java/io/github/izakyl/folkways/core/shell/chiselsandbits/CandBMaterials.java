package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mod.chiselsandbits.api.block.storage.IStateEntryStorage;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.blockinformation.BlockInformation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public final class CandBMaterials {
    private CandBMaterials() {
    }

    public static List<ItemStack> of(IStateEntryStorage storage) {
        int units = storage.getSize() * storage.getSize() * storage.getSize();
        return volume(CandBStructureCodec.counts(storage), units).counts().entrySet().stream()
            .map(entry -> {
                ItemStack stack = Goods.display(entry.getKey());
                stack.setCount((entry.getValue() + units - 1) / units);
                return stack;
            }).toList();
    }

    public static List<ItemStack> of(mod.chiselsandbits.block.entities.ChiseledBlockEntity entity) {
        return of(((SchematicBits) entity).folkways$storage());
    }

    static StructureCompat.Voxels volume(Map<IBlockInformation, Integer> counts, int units) {
        Map<ItemSpec, Integer> materials = new LinkedHashMap<>();
        counts.forEach((material, count) -> {
            var state = material.getBlockState();
            ItemStack stack = new ItemStack(state.getBlock().asItem());
            if (!state.getFluidState().isEmpty() || !(stack.getItem() instanceof BlockItem block)
                || block.getBlock() != state.getBlock() || material.getVariant().isPresent()) {
                throw StructureCompat.invalid();
            }
            materials.merge(ItemSpec.exact(stack), count, Integer::sum);
        });
        return new StructureCompat.Voxels(units, materials);
    }

    static BlockInformation primary(Map<IBlockInformation, Integer> counts) {
        return (BlockInformation) counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
    }

    static BlockInformation information(BlockState material) {
        return new BlockInformation(material, Optional.empty());
    }

    static Map<BlockState, BlockInformation> palette() {
        return new HashMap<>();
    }
}
