package io.github.izakyl.folkways.core.front.engine.operation;

import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;

/**
 * One change to groups, settings or access lists, which can be made to a colony or to a trial of it, and made again
 * when the colony has moved on.
 *
 * @param who whom or what it changes, and {@code what} about them, for telling that it could not be made
 * @param slot changes of one slot right after each other replace one another; empty for one that builds on the last
 * @param run makes the change; false, changing nothing, when it no longer can be made
 */
public record Change(Component who, Component what, Optional<Object> slot, Predicate<Colony> run) {
    Component said() {
        return who.copy().append(" · ").append(what);
    }
}
