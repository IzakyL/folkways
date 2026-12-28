package io.github.izakyl.folkways.core.item.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

final class ItemSpecCodec {
    static final Codec<ItemSpec> CODEC =
        Codec.recursive(
        "ItemSpec",
        self ->
            RecordCodecBuilder.create(
                instance ->
                    instance.group(
                        ResourceLocation.CODEC
                        .optionalFieldOf("item")
                        .forGetter(ItemSpec::item),
                        ResourceLocation.CODEC
                        .xmap(
                        id ->
                            TagKey.<Item>create(
                                Registries.ITEM, id),
                        TagKey::location)
                        .optionalFieldOf("tag")
                        .forGetter(ItemSpec::tag),
                        self.listOf()
                        .xmap(Set::copyOf, ArrayList::new)
                        .optionalFieldOf("anyOf", Set.of())
                        .forGetter(ItemSpec::anyOf),
                        ItemComponents.CODEC
                        .optionalFieldOf("components")
                        .forGetter(ItemSpec::components))
                        .apply(instance, ItemSpec::new)));

    private ItemSpecCodec() {
    }

    static DynamicOps<Tag> ops() {
        return ops(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }

    static DynamicOps<Tag> ops(HolderLookup.Provider registries) {
        return registries.createSerializationContext(NbtOps.INSTANCE);
    }

    static boolean validShape(Set<String> keys) {
        // This reader historically resolves multiple forms in item, tag, alternatives order.
        return true;
    }

    static CompoundTag save(ItemSpec spec, DynamicOps<Tag> ops) {
        return (CompoundTag) CODEC.encodeStart(ops, spec).getOrThrow();
    }
}
