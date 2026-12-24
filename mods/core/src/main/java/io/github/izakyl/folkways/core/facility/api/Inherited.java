package io.github.izakyl.folkways.core.facility.api;

import java.util.UUID;

/** A setting in effect and the level that sets it: a member, one of its groups, or {@link GroupTree#COLONY}. */
public record Inherited<T>(T value, UUID from) {
}
