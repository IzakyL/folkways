package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** An interactive, isolated preview. The thumbnail needs neither a game world nor a GPU depth target. */
final class BlueprintPreview extends UIElement {
    private final List<BlueprintImage.Voxel> voxels = new ArrayList<>();
    private BlueprintImage image;
    private int width;
    private int height;
    private double diameter;
    private double yaw;
    private double pitch;
    private double zoom;
    private boolean dragging;
    private double lastX;
    private double lastY;

    BlueprintPreview() {
        layout(layout -> layout.widthPercent(100).heightPercent(100));
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                dragging = true;
                lastX = event.x;
                lastY = event.y;
                event.stopPropagation();
            }
        });
        addEventListener(UIEvents.MOUSE_UP, event -> dragging = false);
        addEventListener(UIEvents.MOUSE_LEAVE, event -> dragging = false);
        addEventListener(UIEvents.MOUSE_MOVE, event -> {
            if (dragging) {
                yaw += (event.x - lastX) * 0.035;
                pitch = Math.max(-1.55, Math.min(1.55, pitch + (event.y - lastY) * 0.035));
                lastX = event.x;
                lastY = event.y;
                image = null;
            }
        });
        addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            zoom = Math.max(0.5, Math.min(8, zoom * Math.pow(1.25, Math.signum(event.deltaY))));
            image = null;
            event.stopPropagation();
        });
        addEventListener(UIEvents.DOUBLE_CLICK, event -> resetView());
    }

    UIElement element() {
        return this;
    }

    void show(Map<BlockPos, BlockState> blocks, int[] sides) {
        voxels.clear();
        blocks.forEach((pos, state) -> {
            int color = state.getMapColor(EmptyBlockGetter.INSTANCE, pos).col;
            voxels.add(new BlueprintImage.Voxel(
                pos.getX() + 0.5 - sides[0] * 0.5,
                pos.getY() + 0.5 - sides[1] * 0.5,
                pos.getZ() + 0.5 - sides[2] * 0.5,
                color == 0 ? 0xB0C4CE : color));
        });
        diameter = Math.max(1, Math.hypot(Math.hypot(sides[0], sides[2]), sides[1]));
        resetView();
    }

    private void resetView() {
        yaw = Math.toRadians(135);
        pitch = Math.toRadians(30);
        zoom = 1;
        dragging = false;
        image = null;
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        int w = Math.round(getSizeWidth());
        int h = Math.round(getSizeHeight());
        if (w < 1 || h < 1 || voxels.isEmpty()) {
            return;
        }
        if (image == null || width != w || height != h) {
            width = w;
            height = h;
            image = new BlueprintImage(w, h);
            image.render(voxels, yaw, pitch, zoom * Math.min(w, h) / diameter);
        }

        // Submit runs of like-coloured pixels together, leaving the panel visible between blocks.
        int x = Math.round(getPositionX());
        int y = Math.round(getPositionY());
        for (int row = 0; row < h; row++) {
            int start = 0;
            while (start < w) {
                int color = image.pixel(start, row);
                int end = start + 1;
                while (end < w && image.pixel(end, row) == color) {
                    end++;
                }
                if (color != 0) {
                    context.graphics.fill(x + start, y + row, x + end, y + row + 1, color);
                }
                start = end;
            }
        }
    }
}
