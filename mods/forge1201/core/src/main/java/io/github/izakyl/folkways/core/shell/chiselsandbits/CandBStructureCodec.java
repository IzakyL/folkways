package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.Map;
import mod.chiselsandbits.api.block.storage.IStateEntryStorage;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import mod.chiselsandbits.block.entities.storage.SimpleStateEntryStorage;
import mod.chiselsandbits.utils.ByteArrayUtils;
import mod.chiselsandbits.utils.LZ4DataCompressionUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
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

    public record Validated(IStateEntryStorage storage, Map<IBlockInformation, Integer> counts, long decodedBytes,
            StructureCompat.Voxels volume) {
        public Validated(IStateEntryStorage storage, Map<IBlockInformation, Integer> counts, long decodedBytes) {
            this(storage, counts, decodedBytes, CandBMaterials.volume(counts,
                storage.getSize() * storage.getSize() * storage.getSize()));
        }

        public Validated {
            storage = storage.createSnapshot();
            counts = Map.copyOf(counts);
        }

        public boolean matches(IStateEntryStorage actual) {
            if (actual.getSize() != storage.getSize()) {
                return false;
            }
            if (actual.getContainedPalette().equals(storage.getContainedPalette())
                && java.util.Arrays.equals(actual.getRawData(), storage.getRawData())) {
                return true;
            }
            return grid(storage).matches(grid(actual));
        }

        public double changed(IStateEntryStorage actual) {
            return matches(actual) ? 0 : grid(storage).changed(grid(actual));
        }

        public int size() {
            return storage.getSize();
        }

        int paletteSize() {
            return storage.getContainedPalette().size();
        }

        @Override
        public IStateEntryStorage storage() {
            return storage.createSnapshot();
        }
    }

    public static IStateEntryStorage decode(CompoundTag tag) {
        return validated(tag).storage();
    }

    public static Validated validated(CompoundTag tag) {
        return VoxelProcessing.validated(tag);
    }

    static final class CellRead extends VoxelProcessing.Read {
        Map<IBlockInformation, Integer> counted;
    }

    static NbtAccounter quota(long bytes) {
        return new NbtAccounter(bytes);
    }

    static Tag readTag(DataInputStream input, NbtAccounter quota, boolean legacy) throws IOException {
        return NbtIo.read(input, quota);
    }

    static IStateEntryStorage read(Tag data, CellRead read, int resolution) {
        for (int layer = 0; layer < MAX_LAYERS; layer++) {
            read.check();
            if (data instanceof CompoundTag compound) {
                if (compound.get("chiseledData") instanceof CompoundTag voxels) {
                    // Native statistics are cached hints. Only the actual voxels determine materials.
                    IStateEntryStorage storage = new SimpleStateEntryStorage(resolution);
                    storage.deserializeNBT(voxels);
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

    public static Map<IBlockInformation, Integer> counts(IStateEntryStorage storage) {
        VoxelProcessing.work();
        return counts(storage, new VoxelProcessing.Read());
    }

    private static Map<IBlockInformation, Integer> counts(IStateEntryStorage storage, VoxelProcessing.Read read) {
        return grid(storage).counts(storage.getContainedPalette().size(), BitSet.valueOf(storage.getRawData()),
            IBlockInformation::isAir, read);
    }

    private static VoxelGrid<IBlockInformation> grid(IStateEntryStorage storage) {
        return new VoxelGrid<>(storage.getSize(), storage::getBlockInformation);
    }

    static int paletteIndex(BitSet indices, int width, int offset) {
        return ByteArrayUtils.getValueAt(indices, width, offset);
    }

    public static CompoundTag encode(IStateEntryStorage storage) {
        Map<IBlockInformation, Integer> counted = counts(storage);
        CompoundTag tag = encodeStorage(storage);
        CompoundTag key = new CompoundTag();
        key.put("data", tag.get("data").copy());
        key.putInt("resolution", storage.getSize());
        long decodedBytes = Math.max(key.sizeInBytes(),
            storage.serializeNBT().sizeInBytes());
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

    private static CompoundTag encodeStorage(IStateEntryStorage storage) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 0);
        tag.put("data", LZ4DataCompressionUtils.compress(payload ->
            payload.put("chiseledData", storage.serializeNBT())));
        tag.putBoolean("folkways_core:schematic", true);
        if (storage.getSize() != 16) {
            tag.putInt("folkways_core:resolution", storage.getSize());
        }
        VoxelProcessing.checkBatch();
        return tag;
    }

    public static void turn(IStateEntryStorage storage, Mirror mirror, Rotation rotation) {
        IStateEntryStorage before = storage.createSnapshot();
        try (var batch = storage.batch()) {
            grid(before).turn(mirror, rotation, storage::setBlockInformation);
        }
    }

    static IStateEntryStorage storage(ChiseledBlockEntity entity) {
        return ((SchematicBits) entity).folkways$storage();
    }

    static SimpleStateEntryStorage empty(int size) {
        return new SimpleStateEntryStorage(size);
    }
}
