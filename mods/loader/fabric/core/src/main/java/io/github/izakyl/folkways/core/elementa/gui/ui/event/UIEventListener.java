package io.github.izakyl.folkways.core.elementa.gui.ui.event;

@FunctionalInterface
public interface UIEventListener {
    void handleEvent(UIEvent event);
}
