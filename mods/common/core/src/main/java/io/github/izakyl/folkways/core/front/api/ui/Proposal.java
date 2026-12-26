package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * Something about a resident itself that the player wants another way. It waits with the page's other changes until
 * they are saved.
 *
 * @param key what is changed, one proposal of a key standing at a time; {@link #NAME} is what the resident is called
 * @param field the same in words, for the list of changes
 * @param value what it is to become
 * @param now what it is, in the form of {@code value}
 * @param words how a value reads
 * @param apply makes the change
 */
public record Proposal(String key, Component field, CompoundTag value, Function<Body, CompoundTag> now,
                       Function<CompoundTag, Component> words, BiConsumer<Body, CompoundTag> apply) {
    public static final String NAME = "name";
}
