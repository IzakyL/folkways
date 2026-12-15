package io.github.izakyl.folkways.vanilla.droppod;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;

final class PodReload {
    private static final int RANGE = 4;
    private static final List<BlockPos> OFFSETS = BlockPos.betweenClosedStream(-RANGE, -RANGE, -RANGE, RANGE, RANGE, RANGE)
        .filter(offset -> offset.distSqr(BlockPos.ZERO) <= RANGE * RANGE)
        .map(BlockPos::immutable)
        .sorted(Comparator.comparingDouble(offset -> offset.distSqr(BlockPos.ZERO)))
        .toList();

    private PodReload() {
    }

    static void tryLoad(ServerLevel level, LauncherBlockEntity lower) {
        BlockPos pos = lower.getBlockPos();
        if (!(level.getBlockEntity(pos.above()) instanceof LauncherBlockEntity upper)
            || DropPodLauncher.lower(upper.getBlockState()) || upper.contained() != null) return;

        // Leave a staged pod or a moving piston in charge of both halves.
        if (level.getBlockState(pos.above(2)).getBlock() instanceof PodBlock
            || !level.getEntitiesOfClass(AbstractContraptionEntity.class, new AABB(pos).expandTowards(0, 3, 0)).isEmpty()) return;

        var realm = WorldSpaces.at(level, pos).realm();
        for (BlockPos offset : OFFSETS) {
            BlockPos rack = pos.offset(offset);
            if (!level.isLoaded(rack) || !level.getBlockState(rack).hasBlockEntity()
                || !WorldSpaces.at(level, rack).realm().equals(realm)) continue;
            var items = level.getCapability(Capabilities.ItemHandler.BLOCK, rack, null);
            if (items == null) continue;
            for (int slot = 0; slot < items.getSlots(); slot++) {
                if (!transport(items.getStackInSlot(slot))) continue;
                ItemStack pod = items.extractItem(slot, 1, false);
                if (pod.isEmpty()) continue;
                if (!load(level, lower, upper, pod)) {
                    Block.popResource(level, rack, ItemHandlerHelper.insertItem(items, pod, false));
                }
                return;
            }
        }
    }

    private static boolean transport(ItemStack stack) {
        return stack.getItem() instanceof PodItem item && item.getBlock() instanceof PodBlock pod
            && (pod.kind() == PodBlock.Kind.CREW || pod.kind() == PodBlock.Kind.SUPPLY);
    }

    private static boolean load(ServerLevel level, LauncherBlockEntity lower, LauncherBlockEntity upper, ItemStack stack) {
        if (!transport(stack) || lower.contained() != null || upper.contained() != null) return false;
        PodBlock block = (PodBlock) ((PodItem) stack.getItem()).getBlock();
        BlockPos pos = lower.getBlockPos();
        var state = block.defaultBlockState().setValue(DropPodLauncher.FACING,
            lower.getBlockState().getValue(DropPodLauncher.FACING));
        // Build the same lower-half data that a piston would collect from a placed pod.
        var data = new PodBlockEntity(pos, state);
        if (block.kind() == PodBlock.Kind.SUPPLY) {
            data.restore(stack);
        } else {
            var seat = DropPodEntity.createDocked(level, pos, block.kind(), stack.getOrDefault(DropPodContent.PAYLOAD.get(), ""));
            if (seat == null) return false;
            data.bind(seat);
        }
        upper.load(new StructureBlockInfo(pos.above(), state.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER), null));
        lower.load(new StructureBlockInfo(pos, state, data.saveWithoutMetadata(level.registryAccess())));
        return true;
    }
}
