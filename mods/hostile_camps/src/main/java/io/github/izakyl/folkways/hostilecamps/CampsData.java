package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

final class CampsData extends SavedData {
    final Map<UUID, Camp> camps = new LinkedHashMap<>();
    final Map<UUID, Long> cooldowns = new LinkedHashMap<>();

    enum Status { ACTIVE, ALERT, CLEARED, DORMANT }

    record Cell(Block block, BlockState terrain) {
    }

    record Module(ResourceLocation pattern, BlockPos origin, Rotation rotation, Mirror mirror, BoundingBox box) {
    }

    record Pending(ResourceLocation pattern, int failures) {
    }

    static final class Camp {
        final UUID id;
        final ResourceLocation definition;
        final UUID colony;
        final ResourceKey<Level> dimension;
        final BlockPos core;
        final long created;
        int stage;
        long growth;
        long cleared;
        long nextReinforcement;
        final Map<BlockPos, Cell> blocks = new LinkedHashMap<>();
        BlockWatch.Handle watch;
        Status status = Status.ACTIVE;
        final List<Module> modules = new ArrayList<>();
        final List<Pending> pending = new ArrayList<>();
        final List<BlockPos> spawners = new ArrayList<>();
        final List<BlockPos> chests = new ArrayList<>();

        Camp(UUID id, ResourceLocation definition, UUID colony, ResourceKey<Level> dimension,
             BlockPos core, long created) {
            this.id = id;
            this.definition = definition;
            this.colony = colony;
            this.dimension = dimension;
            this.core = core.immutable();
            this.created = created;
        }
    }

    void alert(Camp camp) {
        if (camp.status == Status.ACTIVE) {
            camp.status = Status.ALERT;
            setDirty();
        }
    }

    void watch(ServerLevel level, Camp camp) {
        var shape = BlockWatch.Shape.cells(camp.blocks.keySet());
        if (camp.watch != null) {
            camp.watch.reshape(shape);
            return;
        }
        camp.watch = BlockWatch.immediate(level, shape, Interests.BLOCK_TYPE, changes -> {
            for (var change : changes) {
                // Even an identical replacement belongs to the player once the original is broken.
                if (!change.rebuild() && camp.blocks.remove(change.cell()) != null) {
                    alert(camp);
                    setDirty();
                }
            }
        });
    }

    static CampsData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(CampsData::new, (tag, registries) -> load(tag)), FolkwaysHostileCampsMod.ID);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schemaVersion", 1);
        tag.put("camps", list(camps.values(), CampsData::saveCamp));
        tag.put("cooldowns", list(cooldowns.entrySet(), entry -> {
            CompoundTag value = new CompoundTag();
            value.putUUID("colony", entry.getKey());
            value.putLong("until", entry.getValue());
            return value;
        }));
        return tag;
    }

    static CampsData load(CompoundTag tag) {
        if (tag.getInt("schemaVersion") != 1) {
            throw new IllegalArgumentException("Unsupported CampsData schema: " + tag.getInt("schemaVersion"));
        }
        CampsData data = new CampsData();
        for (Tag value : tag.getList("camps", Tag.TAG_COMPOUND)) {
            Camp camp = loadCamp((CompoundTag) value);
            data.camps.put(camp.id, camp);
        }
        for (Tag value : tag.getList("cooldowns", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            data.cooldowns.put(entry.getUUID("colony"), entry.getLong("until"));
        }
        return data;
    }

    private static CompoundTag saveCamp(Camp camp) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", camp.id);
        tag.putString("definition", camp.definition.toString());
        tag.putUUID("colony", camp.colony);
        tag.putString("dimension", camp.dimension.location().toString());
        tag.putLong("core", camp.core.asLong());
        tag.putInt("stage", camp.stage);
        tag.putLong("growth", camp.growth);
        tag.putString("status", camp.status.name());
        tag.putLong("created", camp.created);
        tag.putLong("cleared", camp.cleared);
        tag.putLong("nextReinforcement", camp.nextReinforcement);
        Map<Cell, List<Long>> groups = new LinkedHashMap<>();
        camp.blocks.forEach((pos, cell) -> groups.computeIfAbsent(cell, ignored -> new ArrayList<>()).add(pos.asLong()));
        tag.put("blocks", list(groups.entrySet(), group -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("block", BuiltInRegistries.BLOCK.getKey(group.getKey().block()).toString());
            entry.put("terrain", NbtUtils.writeBlockState(group.getKey().terrain()));
            entry.putLongArray("positions", group.getValue());
            return entry;
        }));
        tag.put("modules", list(camp.modules, module -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("pattern", module.pattern().toString());
            entry.putLong("origin", module.origin().asLong());
            entry.putString("rotation", module.rotation().name());
            entry.putString("mirror", module.mirror().name());
            BoundingBox box = module.box();
            entry.putIntArray("box", new int[] {box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ()});
            return entry;
        }));
        tag.put("pending", list(camp.pending, pending -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("pattern", pending.pattern().toString());
            entry.putInt("failures", pending.failures());
            return entry;
        }));
        tag.putLongArray("spawners", camp.spawners.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("chests", camp.chests.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    private static Camp loadCamp(CompoundTag tag) {
        Camp camp = new Camp(tag.getUUID("id"), ResourceLocation.parse(tag.getString("definition")),
            tag.getUUID("colony"), ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse(tag.getString("dimension"))), BlockPos.of(tag.getLong("core")),
            tag.getLong("created"));
        camp.stage = tag.getInt("stage");
        camp.growth = tag.getLong("growth");
        camp.status = Status.valueOf(tag.getString("status"));
        camp.cleared = tag.getLong("cleared");
        camp.nextReinforcement = tag.getLong("nextReinforcement");
        for (Tag value : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            Cell cell = new Cell(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(entry.getString("block"))),
                NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("terrain")));
            for (long pos : entry.getLongArray("positions")) {
                camp.blocks.put(BlockPos.of(pos), cell);
            }
        }
        for (Tag value : tag.getList("modules", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            int[] box = entry.getIntArray("box");
            if (box.length != 6) {
                throw new IllegalArgumentException("Camp module must have six bounding coordinates");
            }
            camp.modules.add(new Module(ResourceLocation.parse(entry.getString("pattern")),
                BlockPos.of(entry.getLong("origin")), Rotation.valueOf(entry.getString("rotation")),
                Mirror.valueOf(entry.getString("mirror")),
                new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5])));
        }
        for (Tag value : tag.getList("pending", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            camp.pending.add(new Pending(ResourceLocation.parse(entry.getString("pattern")),
                entry.getInt("failures")));
        }
        for (long pos : tag.getLongArray("spawners")) {
            camp.spawners.add(BlockPos.of(pos));
        }
        for (long pos : tag.getLongArray("chests")) {
            camp.chests.add(BlockPos.of(pos));
        }
        return camp;
    }

    private static <T> ListTag list(Iterable<T> values, Function<T, CompoundTag> encode) {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(encode.apply(value)));
        return list;
    }
}
