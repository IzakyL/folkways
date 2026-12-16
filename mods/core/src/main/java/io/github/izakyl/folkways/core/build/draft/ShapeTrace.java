package io.github.izakyl.folkways.core.build.draft;

import java.util.Optional;
import net.starlark.java.syntax.Location;

/**
 * One invocation in a preview. The call site can be shared across iterations; the path identifies the
 * occurrence that owns a fitted cell. Scopes use the site's local coordinates, before fitting.
 * The scope argument index is set by the invoked primitive, even for aliases. A computed scope has index -1.
 */
public record ShapeTrace(String path, String parent, String role, Optional<Scope> scope, Location location,
        int scopeSlot) {
}
