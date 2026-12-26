package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Inspector;
import io.github.izakyl.folkways.core.front.api.ui.LonePanel;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.ui.screen.LonePanels;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Where an inspector opens: beside the drawn shape in the view from above;
 * in a lone panel in the player's own eyes.
 */
final class Inspectors {
    /** What a lone panel's height holds besides its body: its title bar and frame. */
    private static final float FRAME = 40;

    private Inspectors() {
    }

    static void install() {
        Inspector.install((id, title, width, height, body) -> {
            if (Overhead.activeScreen() && Dock.show(new Docked(title, height - FRAME, body))) {
                return;
            }
            LonePanels.openInspector(id, title, width, height, body);
        });
    }

    /** An inspector docked: its body built once against the dock as its pane, which closing puts away. */
    static final class Docked implements Dock.Content, Pane {
        private final float height;
        private final LonePanel.Body body;
        private final Optional<Dock.Spot> spot;
        private final UIElement holder = new UIElement()
            .layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
        private Component title;
        private boolean built;
        private boolean open = true;
        private Runnable onClose = () -> { };
        private final List<UIElement> titleActions = new ArrayList<>();

        Docked(Component title, float height, LonePanel.Body body) {
            this.title = title;
            this.height = height;
            this.body = body;
            Optional<BlockPos> site = BookTools.shape().flatMap(shape -> {
                if (shape instanceof ZoneSelection.Marked box) {
                    return Optional.of(box.site());
                } else if (shape instanceof PathSelection.Drawn path) {
                    return Optional.of(path.site());
                } else {
                    return Optional.empty();
                }
            });
            var player = Minecraft.getInstance().player;
            spot = site.or(() -> player == null ? Optional.empty() : Aim.cell(player))
                .map(at -> new Dock.Spot(at, Vec3.atBottomCenterOf(at).add(0, 1.6D, 0)));
        }

        @Override
        public Component title() {
            return title;
        }

        @Override
        public UIElement body() {
            if (!built) {
                built = true;
                holder.addChildren(body.build(this));
            }
            return holder;
        }

        @Override
        public float height() {
            return height;
        }


        @Override
        public boolean standing() {
            return true;
        }

        @Override
        public Optional<Dock.Spot> stands() {
            return spot;
        }

        @Override
        public boolean inspects() {
            return true;
        }

        @Override
        public void closed() {
            if (open) {
                open = false;
                onClose.run();
            }
        }

        // ------------------------------------------------------------------------------- the pane it is built in

        @Override
        public void open() {
        }

        @Override
        public void close() {
            Dock.close(this);
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void title(Component text) {
            title = text;
        }

        @Override
        public void onDismiss(Runnable both) {
            onClose = both;
        }

        @Override
        public List<UIElement> titleActions() {
            return List.copyOf(titleActions);
        }

        @Override
        public void titleAction(UIElement action) {
            titleActions.add(action);
        }

        @Override
        public void onClose(Runnable closed) {
            onClose = closed;
        }

        @Override
        public void beside(Pane pane) {
        }

        @Override
        public void offsetCloseTooltip() {
        }

        @Override
        public void dress(String styleClass, ResourceLocation stylesheet, IGuiTexture background) {
        }
    }
}
