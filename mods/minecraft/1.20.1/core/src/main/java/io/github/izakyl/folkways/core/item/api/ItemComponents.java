package io.github.izakyl.folkways.core.item.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

// The inventory key includes Forge capability data. Counts and item ids belong to the surrounding stock entry.
public final class ItemComponents {
    public static final Codec<ItemComponents> CODEC = RecordCodecBuilder.create(instance ->
        instance.group(
            CompoundTag.CODEC.fieldOf("values").forGetter(components -> components.values.copy()),
            Codec.BOOL.fieldOf("exact").forGetter(ItemComponents::exact))
            .apply(instance, ItemComponents::new));

    private final CompoundTag values;
    private final boolean exact;

    private ItemComponents(CompoundTag values, boolean exact) {
        this.values = values.copy();
        this.exact = exact;
    }

    public static ItemComponents subset(CompoundTag tag) {
        CompoundTag values = new CompoundTag();
        if (!tag.isEmpty()) {
            values.put("tag", tag);
        }
        return new ItemComponents(values, false);
    }

    public static ItemComponents exact(ItemStack stack) {
        return new ItemComponents(identity(stack), true);
    }

    private static CompoundTag identity(ItemStack stack) {
        CompoundTag saved = stack.save(new CompoundTag());
        saved.remove("id");
        saved.remove("Count");
        return saved;
    }

    public boolean exact() {
        return exact;
    }

    public boolean matches(ItemStack stack) {
        return matches(identity(stack));
    }

    private boolean matches(CompoundTag actual) {
        return exact ? values.equals(actual) : NbtUtils.compareNbt(values, actual, true);
    }

    ItemStack apply(ItemStack stack) {
        CompoundTag saved = exact ? values.copy() : identity(stack).merge(values.copy());
        CompoundTag base = stack.save(new CompoundTag());
        saved.putString("id", base.getString("id"));
        saved.putByte("Count", base.getByte("Count"));
        return ItemStack.of(saved);
    }

    boolean overlaps(ItemComponents other) {
        if (exact) {
            return other.matches(values);
        }
        return other.exact ? matches(other.values) : compatible(values, other.values);
    }

    boolean includes(ItemComponents offered) {
        return (!exact || offered.exact) && matches(offered.values);
    }

    Optional<ItemComponents> intersect(ItemComponents other) {
        if (includes(other)) {
            return Optional.of(other);
        }
        if (other.includes(this)) {
            return Optional.of(this);
        }
        if (exact || other.exact || !compatible(values, other.values)) {
            return Optional.empty();
        }
        // CompoundTag.merge replaces lists. Refuse a merge that would silently lose a required element.
        CompoundTag merged = values.copy().merge(other.values.copy());
        return matches(merged) && other.matches(merged)
            ? Optional.of(new ItemComponents(merged, false)) : Optional.empty();
    }

    private static boolean compatible(Tag one, Tag other) {
        if (one instanceof CompoundTag first && other instanceof CompoundTag second) {
            for (String key : first.getAllKeys()) {
                if (second.contains(key) && !compatible(first.get(key), second.get(key))) {
                    return false;
                }
            }
            return true;
        }
        // Nonempty NBT subset lists can share a union; an empty list only matches an empty list.
        if (one instanceof ListTag first && other instanceof ListTag second) {
            return first.isEmpty() == second.isEmpty()
                && (first.isEmpty() || first.getElementType() == second.getElementType());
        }
        return one.equals(other);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ItemComponents components
            && exact == components.exact && values.equals(components.values);
    }

    @Override
    public int hashCode() {
        return Objects.hash(values, exact);
    }

    @Override
    public String toString() {
        return (exact ? "=" : "~") + values;
    }
}
