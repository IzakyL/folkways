package io.github.izakyl.folkways.core.shell.diorama;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.diorama.api.DioramaAddon;
import dev.diorama.api.DioramaApi;
import dev.diorama.api.DioramaEntrypoint;
import dev.diorama.api.MapView;
import dev.diorama.api.ViewPlace;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.client.OverheadBackdrop;
import io.github.izakyl.folkways.core.front.client.OverheadLens;
import io.github.izakyl.folkways.core.front.client.OverheadProjection;
import java.util.EnumSet;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Diorama discovers this entrypoint on the client; the view from above need not know its API. */
@DioramaEntrypoint
public final class DioramaOverhead implements DioramaAddon {
    @Override
    public void onReady(DioramaApi api) {
        Overhead.registerBackdrop(new Backdrop(api.openView(EnumSet.of(MapView.Part.PLAYER, MapView.Part.WAYPOINTS))));
    }

    private static final class Backdrop implements OverheadBackdrop {
        private final MapView map;
        private TextureTarget target;

        private Backdrop(MapView map) {
            this.map = map;
        }

        private ViewPlace place(Vec3 focus, int width, int height, double zoom) {
            return ViewPlace.builder(0, 0, width, height).center(focus.x, focus.y, focus.z)
                .zoom(Mth.clamp(zoom, ViewPlace.MIN_ZOOM, ViewPlace.MAX_ZOOM)).build();
        }

        @Override
        public OverheadLens.Angles angles(Vec3 focus) {
            ViewPlace place = place(focus, 256, 256, 1);
            double y = map.project(place, focus.x, focus.y, focus.z).y();
            double dx = map.project(place, focus.x + 1, focus.y, focus.z).y() - y;
            double dy = map.project(place, focus.x, focus.y + 1, focus.z).y() - y;
            double dz = map.project(place, focus.x, focus.y, focus.z + 1).y() - y;
            return OverheadLens.angles(dx, dy, dz);
        }

        @Override
        public double minimumZoom(Vec3 focus) {
            return map.zoom(place(focus, 256, 256, ViewPlace.MIN_ZOOM));
        }

        @Override
        public OverheadProjection projection(Vec3 focus, int width, int height, double guiPixelsPerBlock, double top) {
            ViewPlace place = place(focus, width, height, guiPixelsPerBlock);
            return new OverheadProjection.Map() {
                @Override
                public Optional<OverheadProjection.Pixel> point(Vec3 world) {
                    var pixel = map.project(place, world.x, world.y, world.z);
                    double depth = top - world.y;
                    return Optional.of(new OverheadProjection.Pixel(pixel.x(), pixel.y(), depth));
                }

                @Override
                public Vec3 worldAt(double x, double y, double height) {
                    var world = map.worldAt(place, x, y, height);
                    return new Vec3(world.x(), world.y(), world.z());
                }

                @Override
                public double top() {
                    return top;
                }
            };
        }

        @Override
        public void draw(GuiGraphics graphics, Vec3 focus, double guiPixelsPerBlock, float alpha, float partialTick) {
            int width = graphics.guiWidth();
            int height = graphics.guiHeight();
            ViewPlace place = place(focus, width, height, guiPixelsPerBlock);
            graphics.flush();
            if (alpha >= .999F) {
                map.render(graphics, place, partialTick);
                graphics.flush();
                return;
            }

            var main = Minecraft.getInstance().getMainRenderTarget();
            if (target == null) {
                target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
            } else if (target.width != main.width || target.height != main.height) {
                target.resize(main.width, main.height, Minecraft.ON_OSX);
            }
            boolean rendered;
            try {
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                rendered = map.render(graphics, place, partialTick);
                graphics.flush();
            } finally {
                main.bindWrite(true);
            }
            if (!rendered) {
                return;
            }

            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            var matrix = graphics.pose().last().pose();
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            // Framebuffer textures have their origin at the bottom left, unlike GUI coordinates.
            buffer.addVertex(matrix, 0, 0, 0).setUv(0, 1);
            buffer.addVertex(matrix, 0, height, 0).setUv(0, 0);
            buffer.addVertex(matrix, width, height, 0).setUv(1, 0);
            buffer.addVertex(matrix, width, 0, 0).setUv(1, 1);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
        }
    }
}
