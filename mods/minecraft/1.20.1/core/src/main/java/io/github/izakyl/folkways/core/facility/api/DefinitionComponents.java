package io.github.izakyl.folkways.core.facility.api;

import java.util.List;
import java.util.Map;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

final class DefinitionComponents {

    private DefinitionComponents() {
    }

    // Forge matches a constraint against the stack tag. Retain integer widths, including small
    // values that JsonOps would narrow to bytes. A list must have a single NBT element type.
    static CompoundTag components(DefinitionCodec.Field field) {
        CompoundTag tag = compound(field);
        if (tag.isEmpty()) {
            throw field.invalid();
        }
        // Ballistics scripts use CBC's component id on both loaders. Forge CBC reads Power as an int.
        String power = "createbigcannons:power";
        if (tag.contains(power)) {
            if (tag.contains("Power")) {
                throw field.get(power).invalid();
            }
            tag.remove(power);
            tag.putInt("Power", field.get(power).integer());
        }
        return tag;
    }

    private static CompoundTag compound(DefinitionCodec.Field field) {
        CompoundTag result = new CompoundTag();
        field.map(DefinitionComponents::value).forEach(result::put);
        return result;
    }

    private static Tag value(DefinitionCodec.Field field) {
        Object value = field.value();
        if (value instanceof Map<?, ?>) {
            return compound(field);
        }
        if (value instanceof List<?>) {
            ListTag tags = new ListTag();
            for (Tag item : field.list(DefinitionComponents::value)) {
                if (!tags.addTag(tags.size(), item)) {
                    throw field.invalid();
                }
            }
            return tags;
        }
        if (value instanceof Boolean bool) {
            return ByteTag.valueOf(bool);
        }
        if (value instanceof String string) {
            return StringTag.valueOf(string);
        }
        if (value instanceof Integer number) {
            return IntTag.valueOf(number);
        }
        if (value instanceof Long number) {
            return LongTag.valueOf(number);
        }
        return DoubleTag.valueOf(field.number());
    }
}
