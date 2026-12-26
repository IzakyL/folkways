package io.github.izakyl.folkways.core.shell.diorama;

import com.mojang.logging.LogUtils;
import dev.diorama.MapSession;
import dev.diorama.addon.AddonView;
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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Diorama discovers this entrypoint on the client; the view from above need not know its API. */
@DioramaEntrypoint
public final class DioramaOverhead implements DioramaAddon {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onReady(DioramaApi api) {
        Overhead.registerBackdrop(new Backdrop(api.openView(EnumSet.of(MapView.Part.PLAYER, MapView.Part.WAYPOINTS))));
    }

    private static final class Backdrop implements OverheadBackdrop {
        private final MapView map;
        private final MapLayer layer = new MapLayer();
        private boolean craftsUnavailable;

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

        /**
         * Draws the map, then the trains, contraptions and Sable ships over it. Diorama draws those on its full map
         * and minimap but leaves them out of an addon's view, so this reaches past the API for them; the integration
         * is pinned to the Diorama versions it was checked against.
         */
        private boolean render(GuiGraphics graphics, ViewPlace place, float partialTick) {
            if (!map.render(graphics, place, partialTick)) {
                return false;
            }
            var session = MapSession.get();
            var view = AddonView.lastDrawn;
            if (!craftsUnavailable && session != null && view != null) {
                try {
                    session.crafts().draw(graphics, view, partialTick, 1);
                } catch (LinkageError e) {
                    craftsUnavailable = true;
                    LOGGER.warn("This Diorama draws moving structures differently; the map shows without them", e);
                }
            }
            return true;
        }

        @Override
        public void draw(GuiGraphics graphics, Vec3 focus, double guiPixelsPerBlock, float alpha, float partialTick) {
            int width = graphics.guiWidth();
            int height = graphics.guiHeight();
            ViewPlace place = place(focus, width, height, guiPixelsPerBlock);
            layer.draw(graphics, map, place, alpha, partialTick);
        }
    }
}
