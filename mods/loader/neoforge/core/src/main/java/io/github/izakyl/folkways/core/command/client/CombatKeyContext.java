package io.github.izakyl.folkways.core.command.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;

/** Facility keys conflict with command keys and other slots in the same camera mode. */
enum CombatKeyContext implements IKeyConflictContext {
    COMMAND, WASD, GRID;

    KeyMapping bind(String name, int key, String category) {
        return new KeyMapping(name, this, InputConstants.Type.KEYSYM.getOrCreate(key), category);
    }

    static boolean active(KeyMapping mapping) {
        return mapping.isConflictContextAndModifierActive();
    }

    @Override
    public boolean isActive() {
        return CombatKeys.active(this);
    }

    @Override
    public boolean conflicts(IKeyConflictContext other) {
        return this == COMMAND || other == this || other == COMMAND;
    }
}
