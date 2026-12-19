package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.resident.api.Body;

public interface Inlay {

    /** Install the server-side readings and commands without building any widgets. */
    default void connect(PanelSession session, Nook nook) {
    }

    UIElement build(Nook nook);

    // True when this inlay names the subject itself, so the window's own rename line stands aside.
    default boolean names(Body subject) {
        return false;
    }
}
