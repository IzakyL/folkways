package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

// 1.20.1 has no GUI sprite atlas. Render the same PNGs as individual textures.
@Mod.EventBusSubscriber(modid = FolkwaysCoreMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ForgeGlyphs {
    private static final Map<ResourceLocation, Optional<Size>> SIZES = new HashMap<>();

    private ForgeGlyphs() {
    }

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> SIZES.clear());
    }

    record Size(int width, int height) {
    }

    /** Vanilla 1.20 keeps hearts and hunger together in a 256-pixel sheet. */
    public record Region(ResourceLocation texture, int left, int top, int side, int sheet) {
        public float u0() {
            return (float) left / sheet;
        }

        public float u1() {
            return (float) (left + side) / sheet;
        }

        public float v0() {
            return (float) top / sheet;
        }

        public float v1() {
            return (float) (top + side) / sheet;
        }
    }

    private static final ResourceLocation ICONS = new ResourceLocation("minecraft", "textures/gui/icons.png");
    private static final Map<ResourceLocation, Region> VANILLA = Map.of(
        new ResourceLocation("minecraft", "hud/heart/full"), new Region(ICONS, 52, 0, 9, 256),
        new ResourceLocation("minecraft", "hud/food_full"), new Region(ICONS, 52, 27, 9, 256));

    public static Region region(ResourceLocation sprite) {
        Region vanilla = VANILLA.get(sprite);
        return vanilla != null ? vanilla : new Region(texture(sprite), 0, 0, 1, 1);
    }

    private static ResourceLocation texture(ResourceLocation sprite) {
        return sprite.withPrefix("textures/gui/sprites/").withSuffix(".png");
    }

    static Optional<Size> size(ResourceLocation sprite) {
        return SIZES.computeIfAbsent(sprite, id -> {
            Region vanilla = VANILLA.get(id);
            if (vanilla != null) {
                return Optional.of(new Size(vanilla.side(), vanilla.side()));
            }
            var png = Minecraft.getInstance().getResourceManager().getResource(texture(id));
            if (png.isEmpty()) {
                return Optional.empty();
            }
            try (var input = png.get().open(); var image = NativeImage.read(input)) {
                return Optional.of(new Size(image.getWidth(), image.getHeight()));
            } catch (IOException invalid) {
                return Optional.empty();
            }
        });
    }

    public static void draw(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height) {
        Region region = region(sprite);
        graphics.blit(region.texture(), x, y, width, height, region.left(), region.top(),
            region.side(), region.side(), region.sheet(), region.sheet());
    }
}
