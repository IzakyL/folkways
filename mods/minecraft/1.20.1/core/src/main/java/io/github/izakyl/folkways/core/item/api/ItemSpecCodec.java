package io.github.izakyl.folkways.core.item.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.TagKey;

final class ItemSpecCodec {
    static final Codec<ItemSpec> CODEC = CompoundTag.CODEC.comapFlatMap(
        tag -> ItemSpec.load(Reader.of(tag)).map(DataResult::success)
            .orElseGet(() -> DataResult.error(() -> "Malformed item specification")),
        ItemSpec::save);

    private ItemSpecCodec() {
    }

    static DynamicOps<Tag> ops() {
        return NbtOps.INSTANCE;
    }

    static DynamicOps<Tag> ops(HolderLookup.Provider registries) {
        return NbtOps.INSTANCE;
    }

    static boolean validShape(Set<String> keys) {
        int forms = (keys.contains("item") ? 1 : 0) + (keys.contains("tag") ? 1 : 0)
            + (keys.contains("anyOf") ? 1 : 0);
        return forms == 1;
    }

    static CompoundTag save(ItemSpec spec, DynamicOps<Tag> ops) {
        Writer writer = Writer.of().id("item", spec.item()).id("tag", spec.tag().map(TagKey::location));
        if (!spec.anyOf().isEmpty()) {
            writer.children("anyOf", spec.anyOf(), ItemSpec::save);
        }
        spec.components().ifPresent(constraint -> writer.blob("components",
            (CompoundTag) ItemComponents.CODEC.encodeStart(ops, constraint).result().orElseThrow()));
        return writer.tag();
    }
}
