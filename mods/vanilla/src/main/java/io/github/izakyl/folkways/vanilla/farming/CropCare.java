package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.base.persist.upgrade.DataVersion;
import io.github.izakyl.folkways.core.base.persist.upgrade.RawUpgrades;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// One non-stacking treatment for the life of a planted crop, saved in its dimension.
final class CropCare extends SavedData {
    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-persist");
    private record Treatment(ResourceLocation block, double bonus) { }
    private final Map<Long, Treatment> crops = new HashMap<>();
    // Future payloads stay opaque even if Minecraft later saves this object.
    private CompoundTag preserved;
    private static final long TREATED = Interests.register("treated_crop", CropCare::ages);
    private BlockWatch.Handle watch;

    private static boolean ages(BlockState state) {
        return state.getProperties().stream().anyMatch(property ->
            property instanceof IntegerProperty && property.getName().equals("age"));
    }

    static CropCare refresh(ServerLevel level) {
        CropCare care = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(CropCare::new,
            (tag, registries) -> load(tag)), "folkways_crop_care");
        if (care.watch == null) {
            care.watch = BlockWatch.immediate(level, care.shape(), TREATED, changes -> {
                for (BlockWatch.Change change : changes) {
                    if (!change.rebuild() && change.before().getBlock() != change.after().getBlock()) {
                        care.forget(change.cell());
                    }
                }
            });
            care.validate(level);
        }
        return care;
    }

    void tend(BlockPos pos, BlockState state, double bonus) {
        if (preserved != null) {
            return;
        }
        if (ages(state) && bonus > 0 && crops.putIfAbsent(pos.asLong(),
                new Treatment(BuiltInRegistries.BLOCK.getKey(state.getBlock()), bonus)) == null) {
            setDirty();
            reshape();
        }
    }

    void forget(BlockPos pos) {
        if (crops.remove(pos.asLong()) != null) {
            setDirty();
            reshape();
        }
    }

    private BlockWatch.Shape shape() {
        return BlockWatch.Shape.cells(crops.keySet().stream().map(BlockPos::of).toList());
    }

    private void reshape() {
        if (watch != null) {
            watch.reshape(shape());
        }
    }

    private void validate(ServerLevel level) {
        for (long key : List.copyOf(crops.keySet())) {
            BlockPos pos = BlockPos.of(key);
            if (level.isLoaded(pos) && !BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())
                    .equals(crops.get(key).block())) {
                forget(pos);
            }
        }
    }

    static void loaded(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            refresh(level);
        }
    }

    static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            CropCare care = refresh(level);
            for (long key : List.copyOf(care.crops.keySet())) {
                BlockPos pos = BlockPos.of(key);
                if ((pos.getX() >> 4) == chunk.getPos().x && (pos.getZ() >> 4) == chunk.getPos().z
                        && !BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(pos).getBlock())
                            .equals(care.crops.get(key).block())) {
                    care.forget(pos);
                }
            }
        }
    }

    static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CropCare care = level.getDataStorage().get(new SavedData.Factory<>(CropCare::new,
                (tag, registries) -> load(tag)), "folkways_crop_care");
            if (care != null && care.watch != null) {
                care.watch.close();
                care.watch = null;
            }
        }
    }

    private static boolean applyingBonus;

    static void grown(CropGrowEvent.Post event) {
        if (applyingBonus || !(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        applyingBonus = true;
        try {
            bonus(event);
        } finally {
            applyingBonus = false;
        }
    }

    private static void bonus(CropGrowEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) { return; }
        double growth = HousingRooms.cropFactor(
            HousingRooms.worldTier(level, event.getPos(), "farm")) - 1;
        if (growth > 0 && level.random.nextDouble() < growth) {
            BlockState crop = level.getBlockState(event.getPos());
            if (crop.getBlock() instanceof CropBlock plant && !plant.isMaxAge(crop)) {
                level.setBlock(event.getPos(), plant.getStateForAge(plant.getAge(crop) + 1), 3);
            }
        }
        CropCare care = refresh(level);
        Treatment treatment = care.crops.get(event.getPos().asLong());
        if (treatment == null) { return; }
        BlockState state = level.getBlockState(event.getPos());
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(treatment.block())) {
            care.forget(event.getPos());
            return;
        }
        if (level.random.nextDouble() >= treatment.bonus()) { return; }
        for (var property : state.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) {
                int max = age.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
                int current = state.getValue(age);
                if (current < max) { level.setBlock(event.getPos(), state.setValue(age, current + 1), 3); }
                return;
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (preserved != null) {
            return preserved.copy();
        }
        tag.putInt(RawUpgrades.VERSION, DataVersion.CURRENT);
        ListTag list = new ListTag();
        crops.forEach((position, treatment) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("pos", position);
            entry.putString("block", treatment.block().toString());
            entry.putDouble("bonus", treatment.bonus());
            list.add(entry);
        });
        tag.put("crops", list);
        return tag;
    }

    static CropCare load(CompoundTag tag) {
        int stored = RawUpgrades.storedVersion(tag, DataVersion.BASELINE);
        if (stored > DataVersion.CURRENT) {
            CropCare care = new CropCare();
            care.preserved = tag.copy();
            LOGGER.error("Unsupported Folkways CROP_CARE data version {} (current {}); preserving raw data on save",
                stored, DataVersion.CURRENT);
            return care;
        }
        tag = tag.copy();
        Upgrades.upgrade(Surface.CROP_CARE, tag, stored);
        CropCare care = new CropCare();
        if (stored != DataVersion.CURRENT) {
            care.setDirty();
        }
        for (Tag value : Required.list(tag, "crops", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            ResourceLocation block = ResourceLocation.tryParse(Required.string(entry, "block"));
            long position = Required.longValue(entry, "pos");
            double bonus = Required.doubleValue(entry, "bonus");
            if (block == null) {
                throw new IllegalArgumentException("Invalid CropCare block id");
            }
            care.crops.put(position, new Treatment(block, Math.max(0, Math.min(.6, bonus))));
        }
        return care;
    }
}
