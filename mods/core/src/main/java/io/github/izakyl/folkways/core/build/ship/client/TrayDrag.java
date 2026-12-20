package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;

/** The scene owns the gesture because taking a room rebuilds the tray, including the pressed row. */
final class TrayDrag {

    interface Pick {
        boolean take(boolean dragged);
    }

    private record Item(Button row, Pick pick) {
    }

    private final ShipScene scene;
    private boolean entered;
    private boolean taken;

    TrayDrag(ShipScene scene, Runnable place, Runnable cancel) {
        this.scene = scene;
        scene.addEventListener(UIEvents.DRAG_ENTER, event -> {
            if (event.dragHandler.getDraggingObject() instanceof Item item && !entered) {
                entered = true;
                taken = item.pick().take(true);
            }
        });
        scene.addEventListener(UIEvents.DRAG_END, event -> {
            if (!(event.dragHandler.getDraggingObject() instanceof Item item)) {
                return;
            }
            if (event.relatedTarget == scene) {
                // A quick flick may reach the scene on the release frame.
                if (entered ? taken : item.pick().take(true)) {
                    place.run();
                }
            } else if (taken) {
                cancel.run();
            } else if (!entered && item.row().isSelfOrChildHover()) {
                item.pick().take(false);
            }
        });
    }

    void bind(Button row, Pick pick) {
        row.setOnClick(event -> {
            entered = false;
            taken = false;
            scene.startDrag(new Item(row, pick), null);
        });
    }
}
