package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.Map;
import mod.chiselsandbits.api.block.storage.StateEntryStorage;
import mod.chiselsandbits.api.blockinformation.BlockInformation;
import mod.chiselsandbits.api.util.ByteArrayUtils;
import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import mod.chiselsandbits.storage.StorageEngineBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class CandBStructureCodec {
    private static final int MAX_LAYERS = 16;

    private CandBStructureCodec() {
    }

    public static VoxelProcessing.Usage usage() {
        return VoxelProcessing.usage();
    }

    public record Validated(StateEntryStorage storage, Map<BlockInformation, Integer> counts, long decodedBytes,
            StructureCompat.Voxels volume) {
        public Validated(StateEntryStorage storage, Map<BlockInformation, Integer> counts, long decodedBytes) {
            this(storage, counts, decodedBytes, CandBMaterials.volume(counts,
                storage.getSize() * storage.getSize() * storage.getSize()));
        }

        public Validated {
            storage = storage.createSnapshot();
            counts = Map.copyOf(counts);
        }

        public boolean matches(StateEntryStorage actual) {
            if (actual.getSize() != storage.getSize()) {
                return false;
            }
            if (actual.palette().paletteEntries().equals(storage.palette().paletteEntries())
                && java.util.Arrays.equals(actual.getRawData(), storage.getRawData())) {
                return true;
            }
            return grid(storage).matches(grid(actual));
        }

        public double changed(StateEntryStorage actual) {
            return matches(actual) ? 0 : grid(storage).changed(grid(actual));
        }

        public int size() {
            return storage.getSize();
        }

        int paletteSize() {
            return storage.palette().paletteEntries().size();
        }

        @Override
        public StateEntryStorage storage() {
            return storage.createSnapshot();
        }
    }

    public static StateEntryStorage decode(CompoundTag tag) {
        return validated(tag).storage();
    }

    public static Validated validated(CompoundTag tag) {
        return VoxelProcessing.validated(tag);
    }

    static final class CellRead extends VoxelProcessing.Read {
        Map<BlockInformation, Integer> counted;
    }

    static NbtAccounter quota(long bytes) {
        return NbtAccounter.create(bytes);
    }

    static Tag readTag(DataInputStream input, NbtAccounter quota, boolean legacy) throws IOException {
        return legacy ? NbtIo.read(input, quota) : NbtIo.readAnyTag(input, quota);
    }

    static StateEntryStorage read(Tag data, CellRead read, int resolution) {
        for (int layer = 0; layer < MAX_LAYERS; layer++) {
            read.check();
            if (data instanceof CompoundTag compound) {
                if (compound.contains("version")) {
                    if (compound.getInt("version") != 0 || !(compound.get("payload") instanceof net.minecraft.nbt.ByteArrayTag packed)) {
                        throw new IllegalArgumentException("Unknown voxel storage version");
                    }
                    CompoundTag payload = read.inflate(packed.getAsByteArray(), false);
                    StateEntryStorage storage = StateEntryStorage.CODEC.parse(NbtOps.INSTANCE, payload.get("storage")).getOrThrow();
                    storage = resized(storage, resolution, read);
                    read.counted = counts(storage, read);
                    return storage;
                }
                if (compound.contains("chiseledData")) {
                    // Legacy statistics are cached hints too; only the actual voxels determine materials.
                    StateEntryStorage storage = StateEntryStorage.LEGACY_CODEC.parse(NbtOps.INSTANCE,
                        compound.get("chiseledData")).getOrThrow();
                    storage = resized(storage, resolution, read);
                    read.counted = counts(storage, read);
                    return storage;
                }
                data = compound.get("data");
            } else if (data instanceof net.minecraft.nbt.ByteArrayTag packed) {
                data = read.inflate(packed.getAsByteArray(), true);
            } else {
                throw new IllegalArgumentException("Missing voxel data");
            }
        }
        throw new IllegalArgumentException("Too many legacy voxel wrappers");
    }

    public static Map<BlockInformation, Integer> counts(StateEntryStorage storage) {
        VoxelProcessing.work();
        return counts(storage, new VoxelProcessing.Read());
    }

    private static Map<BlockInformation, Integer> counts(StateEntryStorage storage, VoxelProcessing.Read read) {
        return grid(storage).counts(storage.palette().paletteEntries().size(), BitSet.valueOf(storage.getRawData()),
            BlockInformation::isAir, read);
    }

    private static VoxelGrid<BlockInformation> grid(StateEntryStorage storage) {
        return new VoxelGrid<>(storage.getSize(), storage::getBlockInformation);
    }

    static int paletteIndex(BitSet indices, int width, int offset) {
        return ByteArrayUtils.getValueAt(indices, width, offset);
    }

    public static CompoundTag encode(StateEntryStorage storage) {
        Map<BlockInformation, Integer> counted = counts(storage);
        CompoundTag tag = encodeStorage(storage);
        CompoundTag key = new CompoundTag();
        key.put("data", tag.get("data").copy());
        key.putInt("resolution", storage.getSize());
        long decodedBytes = Math.max(key.sizeInBytes(),
            StateEntryStorage.CODEC.encodeStart(NbtOps.INSTANCE, storage).getOrThrow().sizeInBytes());
        if (decodedBytes > CandBConfig.value(CandBConfig.DECODE_BYTES)) {
            throw StructureCompat.invalid();
        }
        Validated validated = new Validated(storage, counted, decodedBytes);
        VoxelProcessing.cache(key, validated);
        return tag;
    }

    public static CompoundTag encode(Validated decoded) {
        VoxelProcessing.work();
        return encodeStorage(decoded.storage);
    }

    private static CompoundTag encodeStorage(StateEntryStorage storage) {
        ChiseledBlockEntity.Payload payload = new ChiseledBlockEntity.Payload(storage,
            new ChiseledBlockEntity(net.minecraft.core.BlockPos.ZERO,
                mod.chiselsandbits.registrars.ModBlocks.CHISELED_BLOCK.get().defaultBlockState()).payload().mutableStatistics());
        Tag data = StorageEngineBuilder.<ChiseledBlockEntity.Payload>create()
            .with(ChiseledBlockEntity.Payload.MAP_CODEC).build().encodeStart(NbtOps.INSTANCE, payload).getOrThrow();
        CompoundTag tag = new CompoundTag();
        tag.put("data", data);
        tag.putBoolean("folkways_core:schematic", true);
        if (storage.getSize() != 16) {
            tag.putInt("folkways_core:resolution", storage.getSize());
        }
        VoxelProcessing.checkBatch();
        return tag;
    }

    // C&B's storage codec omits size and its rotation assumes sixteen; retain the sampled grid explicitly.
    private static StateEntryStorage resized(StateEntryStorage storage, int resolution, VoxelProcessing.Read read) {
        if (storage.getSize() == resolution) {
            return storage;
        }
        int paletteSize = storage.palette().paletteEntries().size();
        int width = paletteSize <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(paletteSize - 1);
        if (java.util.BitSet.valueOf(storage.getRawData()).length() > resolution * resolution * resolution * width) {
            throw new IllegalArgumentException("Excessive voxel palette or indices");
        }
        StateEntryStorage result = new StateEntryStorage(resolution);
        try (var batch = result.batch()) {
            int original = storage.getSize();
            for (int x = 0; x < resolution; x++) {
                read.check();
                for (int y = 0; y < resolution; y++) {
                    for (int z = 0; z < resolution; z++) {
                        int index = (x * resolution + y) * resolution + z;
                        result.setBlockInformation(x, y, z, storage.getBlockInformation(
                            index / (original * original), index / original % original, index % original));
                    }
                }
            }
        }
        return result;
    }

    public static void turn(StateEntryStorage storage, Mirror mirror, Rotation rotation) {
        StateEntryStorage before = storage.createSnapshot();
        try (var batch = storage.batch()) {
            grid(before).turn(mirror, rotation, storage::setBlockInformation);
        }
    }

    static StateEntryStorage storage(ChiseledBlockEntity entity) {
        return entity.payload().storage();
    }

    static StateEntryStorage empty(int size) {
        return new StateEntryStorage(size);
    }
}
