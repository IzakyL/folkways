package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

final class ResidentArmorRendering {

    private ResidentArmorRendering() {
    }

    static void draw(ModelManager models, PoseStack pose, MultiBufferSource buffers, ResidentEntity resident,
            ItemStack stack, ArmorItem armor, EquipmentSlot slot, HumanoidModel<ResidentEntity> original,
            float partialTick, int light) {
        Model model = ClientHooks.getArmorModel(resident, stack, slot, original);
        IClientItemExtensions extensions = IClientItemExtensions.of(stack);
        extensions.setupModelAnimations(resident, stack, slot, model, 0.0F, 0.0F, partialTick,
            resident.tickCount + partialTick, 0.0F, 0.0F);
        ArmorMaterial material = armor.getMaterial().value();
        int fallback = extensions.getDefaultDyeColor(stack);
        for (int i = 0; i < material.layers().size(); i++) {
            ArmorMaterial.Layer layer = material.layers().get(i);
            int tint = extensions.getArmorLayerTintColor(stack, resident, layer, i, fallback);
            if (tint != 0) {
                var texture = ClientHooks.getArmorTexture(resident, stack, layer, slot == EquipmentSlot.LEGS, slot);
                model.renderToBuffer(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)),
                    light, OverlayTexture.NO_OVERLAY, tint);
            }
        }
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        if (trim != null) {
            var texture = slot == EquipmentSlot.LEGS
                ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial());
            var sprite = models.getAtlas(Sheets.ARMOR_TRIMS_SHEET).getSprite(texture);
            var consumer = sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal())));
            model.renderToBuffer(pose, consumer, light, OverlayTexture.NO_OVERLAY);
        }
        if (stack.hasFoil()) {
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.armorEntityGlint()),
                light, OverlayTexture.NO_OVERLAY);
        }
    }
}
