package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

final class PodItem extends BlockItem {
    PodItem(PodBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        PodBlock.Kind kind = ((PodBlock) getBlock()).kind();
        if (OptionalIntegrations.CREATE.enabled() || kind == PodBlock.Kind.EMPLACEMENT
            || context.getClickedFace() != Direction.UP
            || !(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof LauncherBlockEntity upper)
            || DropPodLauncher.lower(upper.getBlockState())) {
            return super.useOn(context);
        }

        var level = context.getLevel();
        var pos = context.getClickedPos().below();
        if (!(level.getBlockEntity(pos) instanceof LauncherBlockEntity lower)
            || !DropPodLauncher.lower(lower.getBlockState())) return InteractionResult.FAIL;

        var state = getBlock().defaultBlockState().setValue(DropPodLauncher.FACING,
            lower.getBlockState().getValue(DropPodLauncher.FACING));
        var upperState = state.setValue(DropPodLauncher.HALF, DoubleBlockHalf.UPPER);
        if (!lower.accepts(state) || !upper.accepts(upperState)) return InteractionResult.FAIL;

        if (level instanceof ServerLevel server) {
            CompoundTag data = new CompoundTag();
            if (kind == PodBlock.Kind.SUPPLY) {
                var inventory = new PodBlockEntity(pos, state);
                inventory.restore(context.getItemInHand());
                data = inventory.saveWithoutMetadata(server.registryAccess());
            } else {
                var pod = DropPodEntity.createDocked(server, pos, kind, "");
                if (pod == null) return InteractionResult.FAIL;
                data.putUUID("seat", pod.getUUID());
            }
            lower.load(new StructureBlockInfo(pos, state, data));
            upper.load(new StructureBlockInfo(pos.above(), upperState, null));
            if (context.getPlayer() == null || !context.getPlayer().isCreative()) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public Component getName(ItemStack stack) {
        String payload = stack.getOrDefault(DropPodContent.PAYLOAD.get(), "");
        return payload.isEmpty() ? super.getName(stack)
            : Component.translatable("folkways.drop_pod.named", super.getName(stack), LiberatePayload.name(payload));
    }
}
