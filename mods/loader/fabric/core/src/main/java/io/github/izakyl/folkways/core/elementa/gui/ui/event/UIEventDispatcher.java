package io.github.izakyl.folkways.core.elementa.gui.ui.event;

public final class UIEventDispatcher {
    private UIEventDispatcher() {
    }

    public static void dispatchDirectEvent(UIEvent event) {
        event.target.dispatchDirect(event);
    }
}
