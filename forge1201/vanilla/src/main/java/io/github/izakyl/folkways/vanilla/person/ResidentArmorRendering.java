package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraftforge.client.ForgeHooksClient;

final class ResidentArmorRendering {

    private ResidentArmorRendering() {
    }

    static void draw(ModelManager models, PoseStack pose, MultiBufferSource buffers, ResidentEntity resident,
            ItemStack stack, ArmorItem armor, EquipmentSlot slot, HumanoidModel<ResidentEntity> original,
            float partialTick, int light) {
        Model model = ForgeHooksClient.getArmorModel(resident, stack, slot, original);
        boolean leggings = slot == EquipmentSlot.LEGS;
        ResourceLocation material = ResourceLocation.tryParse(armor.getMaterial().getName());
        if (material == null) {
            return;
        }
        String base = material.getNamespace() + ":textures/models/armor/" + material.getPath()
            + "_layer_" + (leggings ? 2 : 1);
        int color = armor instanceof DyeableLeatherItem dyeable ? dyeable.getColor(stack) : 0xFFFFFF;
        layer(model, resident, stack, slot, pose, buffers, light, base, null, color);
        if (armor instanceof DyeableLeatherItem) {
            layer(model, resident, stack, slot, pose, buffers, light, base, "overlay", 0xFFFFFF);
        }
        ArmorTrim.getTrim(resident.level().registryAccess(), stack).ifPresent(trim -> {
            var texture = leggings ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial());
            var sprite = models.getAtlas(Sheets.ARMOR_TRIMS_SHEET).getSprite(texture);
            var consumer = sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet()));
            model.renderToBuffer(pose, consumer, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        });
        if (stack.hasFoil()) {
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.armorEntityGlint()), light,
                OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        }
    }

    private static void layer(Model model, ResidentEntity resident, ItemStack stack, EquipmentSlot slot,
            PoseStack pose, MultiBufferSource buffers, int light, String base, String type, int rgb) {
        String fallback = base + (type == null ? "" : "_" + type) + ".png";
        String path = ForgeHooksClient.getArmorTexture(resident, stack, fallback, slot, type);
        var buffer = buffers.getBuffer(RenderType.armorCutoutNoCull(new ResourceLocation(path)));
        model.renderToBuffer(pose, buffer, light, OverlayTexture.NO_OVERLAY,
            (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 1);
    }
}
