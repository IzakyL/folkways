package io.github.izakyl.folkways.core.item.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public record ItemSpec(
    Optional<ResourceLocation> item,
    Optional<TagKey<Item>> tag,
    Set<ItemSpec> anyOf,
    Optional<ItemComponents> components) {

    public static final Codec<ItemSpec> CODEC = CompoundTag.CODEC.comapFlatMap(
        tag -> load(Reader.of(tag)).map(DataResult::success)
            .orElseGet(() -> DataResult.error(() -> "Malformed item specification")),
        ItemSpec::save);

    public ItemSpec(Optional<ResourceLocation> item, Optional<TagKey<Item>> tag, Set<ItemSpec> anyOf) {
        this(item, tag, anyOf, Optional.empty());
    }

    public ItemSpec {
        Objects.requireNonNull(item);
        Objects.requireNonNull(tag);
        Objects.requireNonNull(components);
        if (!anyOf.isEmpty() && components.isPresent()) {
            throw new IllegalArgumentException("component constraints belong on alternatives");
        }
        anyOf = Set.copyOf(Objects.requireNonNull(anyOf));
        int forms = (item.isPresent() ? 1 : 0) + (tag.isPresent() ? 1 : 0) + (anyOf.isEmpty() ? 0 : 1);
        if (forms != 1) {
            throw new IllegalArgumentException(
                "ItemSpec must be exactly one of an item, a tag, or a set of alternatives");
        }
    }

    public static ItemSpec of(ResourceLocation id) {
        return new ItemSpec(Optional.of(Objects.requireNonNull(id)), Optional.empty(), Set.of());
    }

    public static ItemSpec of(Item item) {
        return of(BuiltInRegistries.ITEM.getKey(item));
    }

    public static ItemSpec of(TagKey<Item> tag) {
        return new ItemSpec(Optional.empty(), Optional.of(Objects.requireNonNull(tag)), Set.of());
    }

    public static ItemSpec anyOf(Collection<ItemSpec> alternatives) {
        Set<ItemSpec> flat = Objects.requireNonNull(alternatives).stream()
            .flatMap(alt -> alt.anyOf().isEmpty() ? Stream.of(alt) : alt.anyOf().stream())
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (flat.isEmpty()) {
            throw new IllegalArgumentException("anyOf needs at least one alternative");
        }
        return flat.size() == 1
            ? flat.iterator().next()
            : new ItemSpec(Optional.empty(), Optional.empty(), flat);
    }

    /** Restricts all alternatives by recursive NBT subset matching. */
    public ItemSpec withComponents(CompoundTag values) {
        if (!anyOf.isEmpty()) {
            return anyOf(anyOf.stream().map(spec -> spec.withComponents(values)).toList());
        }
        return new ItemSpec(item, tag, anyOf, Optional.of(ItemComponents.subset(values)));
    }

    /** The complete stock identity, including Forge capability data, independent of count. */
    public static ItemSpec exact(ItemStack stack) {
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("an empty stack has no goods identity");
        }
        return new ItemSpec(
            Optional.of(BuiltInRegistries.ITEM.getKey(stack.getItem())),
            Optional.empty(),
            Set.of(),
            Optional.of(ItemComponents.exact(stack)));
    }

    public CompoundTag save() {
        Writer writer = Writer.of().id("item", item).id("tag", tag.map(TagKey::location));
        if (!anyOf.isEmpty()) {
            writer.children("anyOf", anyOf, ItemSpec::save);
        }
        components.ifPresent(constraint -> writer.blob("components",
            (CompoundTag) ItemComponents.CODEC.encodeStart(NbtOps.INSTANCE, constraint).result().orElseThrow()));
        return writer.tag();
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        return save();
    }

    public static Optional<ItemSpec> load(Reader reader, HolderLookup.Provider registries) {
        return load(reader);
    }

    public static Optional<ItemSpec> load(Reader reader) {
        Set<String> keys = reader.keys();
        int forms = (keys.contains("item") ? 1 : 0) + (keys.contains("tag") ? 1 : 0)
            + (keys.contains("anyOf") ? 1 : 0);
        if (forms != 1) {
            return Optional.empty();
        }
        Optional<ItemComponents> components =
            reader.blob("components").flatMap(saved -> ItemComponents.CODEC.parse(NbtOps.INSTANCE, saved).result());
        if (keys.contains("components") && components.isEmpty()) {
            return Optional.empty();
        }
        // An absent components field means the item or tag has no component constraints.
        Optional<ResourceLocation> item = reader.id("item");
        if (item.isPresent()) {
            return Optional.of(new ItemSpec(item, Optional.empty(), Set.of(), components));
        }
        Optional<TagKey<Item>> tag = reader.id("tag").map(id -> TagKey.create(Registries.ITEM, id));
        if (tag.isPresent()) {
            return Optional.of(new ItemSpec(Optional.empty(), tag, Set.of(), components));
        }
        if (components.isPresent()) {
            return Optional.empty();
        }
        List<ItemSpec> alternatives = new ArrayList<>();
        for (Reader child : reader.children("anyOf")) {
            Optional<ItemSpec> alternative = load(child);
            if (alternative.isEmpty()) {
                return Optional.empty();
            }
            alternatives.add(alternative.get());
        }
        return alternatives.isEmpty() ? Optional.empty() : Optional.of(anyOf(alternatives));
    }

    public boolean admits(ItemSpec alternative) {
        return anyOf.isEmpty() ? equals(alternative) : anyOf.contains(alternative);
    }

    public String describe() {
        if (!anyOf.isEmpty()) {
            return anyOf.stream().map(ItemSpec::describe).sorted().collect(Collectors.joining(" | "));
        }
        return item.map(ResourceLocation::toString).orElseGet(() -> "#" + tag.orElseThrow().location())
            + components.map(Object::toString).orElse("");
    }
}
