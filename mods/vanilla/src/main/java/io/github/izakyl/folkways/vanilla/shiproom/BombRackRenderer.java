package io.github.izakyl.folkways.vanilla.shiproom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

final class BombRackRenderer implements BlockEntityRenderer<BombRackBlockEntity> {
    static void install(IEventBus bus) {
        bus.addListener(EntityRenderersEvent.RegisterRenderers.class, event ->
            event.registerBlockEntityRenderer(ShipRoomContent.BOMB_RACK_ENTITY.get(), context -> new BombRackRenderer()));
    }

    @Override
    public AABB getRenderBoundingBox(BombRackBlockEntity rack) {
        return new AABB(rack.getBlockPos()).expandTowards(0, -1, 0);
    }

    @Override
    public void render(BombRackBlockEntity rack, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        var minecraft = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - rack.getBlockState().getValue(HorizontalStation.FACING).toYRot()));
        int shown = 0;
        for (int slot = 0; slot < rack.inventory.getSlots() && shown < 4; slot++) {
            var stack = rack.inventory.getStackInSlot(slot);
            for (int i = 0; i < stack.getCount() && shown < 4; i++, shown++) {
                pose.pushPose();
                pose.translate(shown % 2 == 0 ? -.24 : .24, -.18, shown < 2 ? -.24 : .24);
                if (stack.is(Items.TNT)) {
                    pose.scale(.42f, .42f, .42f);
                    pose.translate(-.5, -.5, -.5);
                    minecraft.getBlockRenderer().renderSingleBlock(Blocks.TNT.defaultBlockState(), pose, buffers, light, overlay);
                } else {
                    pose.scale(.6f, .6f, .6f);
                    minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay,
                        pose, buffers, rack.getLevel(), shown);
                }
                pose.popPose();
            }
        }
        pose.popPose();
    }
}
