package io.github.izakyl.folkways.core.build.ship.client;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What is drawn over the editor's blocks, each switched on its own from the top bar. A layer that has to be read
 * through the walls dims the blocks that are not part of it while it is on.
 */
final class EditorLayers {

    enum Layer {
        WIRING("wiring", true), PORTS("ports", false), REFUSED("refused", false), BALANCE("balance", true),
        EXCLUDED("excluded", false);

        final String key;
        final boolean dims;

        Layer(String key, boolean dims) {
            this.key = key;
            this.dims = dims;
        }
    }

    private final Set<Layer> offered;
    private final Set<Layer> shown;
    private final List<Runnable> listeners = new ArrayList<>();

    EditorLayers(Set<Layer> offered, Set<Layer> shown) {
        this.offered = EnumSet.copyOf(offered);
        this.shown = shown.isEmpty() ? EnumSet.noneOf(Layer.class) : EnumSet.copyOf(shown);
    }

    List<Layer> offered() {
        return List.copyOf(offered);
    }

    boolean on(Layer layer) {
        return shown.contains(layer);
    }

    void toggle(Layer layer) {
        set(layer, !on(layer));
    }

    void set(Layer layer, boolean on) {
        if (!offered.contains(layer) || on == on(layer)) {
            return;
        }
        if (on) {
            shown.add(layer);
        } else {
            shown.remove(layer);
        }
        listeners.forEach(Runnable::run);
    }

    /** Whether the blocks outside what the layers show are to be dimmed. */
    boolean dimming() {
        return shown.stream().anyMatch(layer -> layer.dims);
    }

    void listen(Runnable changed) {
        listeners.add(changed);
    }
}
