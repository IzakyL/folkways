package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import net.starlark.java.eval.StarlarkValue;

/** A room or a port constraint, solved together when route is evaluated. */
sealed interface ShipShape extends StarlarkValue {
    record Room(ShipAssembly.Room value, boolean anchored) implements ShipShape {}
    record Link(ShipAssembly.Join value) implements ShipShape {}
}
