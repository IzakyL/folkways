package io.github.izakyl.folkways.core.base.persist;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;

public final class Reader {
    private final CompoundTag tag;

    private Reader(CompoundTag tag) {
        this.tag = tag;
    }

    public static Reader of(CompoundTag tag) {
        return new Reader(tag);
    }

    private boolean typed(String key, int type) {
        Tag value = tag.get(key);
        return value != null && value.getId() == type;
    }

    public Optional<UUID> uuid(String key) {
        return tag.read(key, UUIDUtil.CODEC);
    }

    public Optional<String> string(String key) {
        return typed(key, Tag.TAG_STRING) ? tag.getString(key) : Optional.empty();
    }

    public Optional<Identifier> id(String key) {
        return string(key).map(Identifier::tryParse);
    }

    public Optional<Integer> integer(String key) {
        return typed(key, Tag.TAG_INT) ? tag.getInt(key) : Optional.empty();
    }

    public Optional<Float> decimal(String key) {
        return typed(key, Tag.TAG_FLOAT) ? tag.getFloat(key) : Optional.empty();
    }

    public Optional<Long> longValue(String key) {
        return typed(key, Tag.TAG_LONG) ? tag.getLong(key) : Optional.empty();
    }

    public Optional<Boolean> flag(String key) {
        return typed(key, Tag.TAG_BYTE) ? tag.getBoolean(key) : Optional.empty();
    }

    public Optional<BlockPos> blockPos(String key) {
        return intArray(key).filter(pos -> pos.length == 3).map(pos -> new BlockPos(pos[0], pos[1], pos[2]));
    }

    public Optional<byte[]> byteArray(String key) {
        return typed(key, Tag.TAG_BYTE_ARRAY) ? tag.getByteArray(key) : Optional.empty();
    }

    public Optional<int[]> intArray(String key) {
        return typed(key, Tag.TAG_INT_ARRAY) ? tag.getIntArray(key) : Optional.empty();
    }

    public Optional<long[]> longArray(String key) {
        return typed(key, Tag.TAG_LONG_ARRAY) ? tag.getLongArray(key) : Optional.empty();
    }

    public List<Identifier> ids(String key) {
        ListTag list = tag.getListOrEmpty(key);
        List<Identifier> ids = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            Identifier parsed = list.getString(i).map(Identifier::tryParse).orElse(null);
            if (parsed != null) {
                ids.add(parsed);
            }
        }
        return ids;
    }

    public List<UUID> uuids(String key) {
        ListTag list = tag.getListOrEmpty(key);
        List<UUID> ids = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            UUIDUtil.CODEC.parse(NbtOps.INSTANCE, list.get(i)).result().ifPresent(ids::add);
        }
        return ids;
    }

    public Optional<Reader> child(String key) {
        return tag.getCompound(key).map(Reader::new);
    }

    public List<Reader> children(String key) {
        ListTag list = tag.getListOrEmpty(key);
        List<Reader> readers = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            list.getCompound(i).map(Reader::new).ifPresent(readers::add);
        }
        return readers;
    }

    public List<Reader> requiredChildren(String key) {
        Required.list(tag, key, Tag.TAG_COMPOUND);
        return children(key);
    }

    public List<UUID> requiredUuids(String key) {
        Required.list(tag, key, Tag.TAG_INT_ARRAY);
        return uuids(key);
    }

    public List<Identifier> requiredIds(String key) {
        Required.list(tag, key, Tag.TAG_STRING);
        return ids(key);
    }

    public Optional<CompoundTag> blob(String key) {
        return typed(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : Optional.empty();
    }

    public Set<String> keys() {
        return tag.keySet();
    }
}
