package io.github.izakyl.folkways.core.command.client;

import net.minecraft.client.KeyMapping;

/** Fabric has no conflict-context API. Keep the context with the binding when it is rebound. */
enum CombatKeyContext {
    COMMAND, WASD, GRID;

    KeyMapping bind(String name, int key, String category) {
        return new Binding(name, key, category, this);
    }

    static boolean active(KeyMapping mapping) {
        return mapping instanceof Binding binding && CombatKeys.active(binding.context);
    }

    private static final class Binding extends KeyMapping {
        private final CombatKeyContext context;

        Binding(String name, int key, String category, CombatKeyContext context) {
            super(name, key, category);
            this.context = context;
        }

        @Override
        public boolean same(KeyMapping other) {
            return other instanceof Binding binding && super.same(other)
                && (context == COMMAND || binding.context == COMMAND || binding.context == context);
        }
    }
}
