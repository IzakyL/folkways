package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;

/** Where a drawing is built: where it was drawn, as a new ship standing there, or into a ship it was drawn on. */
public sealed interface Hull {

    Hull GROUND = new Ground();
    Hull NEW = new New();

    /** Set down where it was drawn, on the ground or wherever the mark lies. */
    record Ground() implements Hull {
    }

    /** Laid as a new ship of its own, moored where it was drawn. */
    record New() implements Hull {
    }

    /** Built into the ship it was drawn on, whose stored cells the mark lies in. */
    record Into(UUID frame) implements Hull {
    }

    /** What the player chose, made specific: a mark that lies aboard a ship is built into that ship. */
    static Hull at(Level level, BlockPos stored, Hull chosen) {
        if (chosen instanceof New) {
            return chosen;
        }
        return WorldSpaces.containing(level, stored).<Hull>map(frame -> new Into(frame.id())).orElse(GROUND);
    }

    default void write(FriendlyByteBuf buffer) {
        switch (this) {
            case Ground ground -> buffer.writeByte(0);
            case New fresh -> buffer.writeByte(1);
            case Into into -> {
                buffer.writeByte(2);
                buffer.writeUUID(into.frame());
            }
        }
    }

    static Hull read(FriendlyByteBuf buffer) {
        return switch (buffer.readByte()) {
            case 1 -> NEW;
            case 2 -> new Into(buffer.readUUID());
            default -> GROUND;
        };
    }
}
