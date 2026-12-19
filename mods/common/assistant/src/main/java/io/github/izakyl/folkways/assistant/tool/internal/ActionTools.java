package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.assistant.tool.api.ActionRegistry;

public final class ActionTools {

    private ActionTools() {
    }

    public static ActionRegistry create() {
        return ActionRegistry.fresh();
    }
}
