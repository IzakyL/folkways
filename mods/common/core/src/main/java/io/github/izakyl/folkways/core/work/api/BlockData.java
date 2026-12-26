package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.BlockEntityData;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Blueprint configuration, kept separate from live block entities and their mutable inventories. */
public record BlockData(CompoundTag tag, List<UnloadedBlock.Turn> turns) {
    public static final BlockData EMPTY = new BlockData(new CompoundTag(), List.of());

    public BlockData {
        tag = new StructurePayload(tag).tag();
        turns = List.copyOf(turns);
    }

    @Override
    public CompoundTag tag() {
        return tag.copy();
    }

    public static BlockData of(CompoundTag tag) {
        return tag.isEmpty() ? EMPTY : new BlockData(tag, List.of());
    }

    public StructurePayload payload(BlockState state) {
        StructurePayload payload = new StructurePayload(tag);
        for (UnloadedBlock.Turn turn : turns) {
            payload = StructureCompat.transform(state, payload, turn.mirror(), turn.rotation());
        }
        return payload;
    }

    public boolean present() {
        return !tag.isEmpty();
    }

    public int previewHash() {
        return turns.isEmpty() ? tag.hashCode() : 31 * tag.hashCode() + turns.hashCode();
    }

    public int bytes() {
        return tag.sizeInBytes();
    }

    public BlockData turned(Mirror mirror, Rotation rotation) {
        if (!present()) {
            return this;
        }
        List<UnloadedBlock.Turn> more = new ArrayList<>(turns);
        more.add(new UnloadedBlock.Turn(mirror, rotation));
        return new BlockData(tag, more);
    }

    /** A detached entity holding this data, turned as the blueprint was; it never touches the world. */
    public BlockEntity entity(Level level, BlockPos pos, BlockState state) {
        StructureCompat.validate(new StructurePayload(tag));
        var handler = StructureCompat.of(state);
        if (handler.isPresent()) {
            BlockEntity entity = handler.get().detached(level.registryAccess(), pos, state, new StructurePayload(tag));
            for (UnloadedBlock.Turn turn : turns) {
                handler.get().turn(entity, turn.mirror(), turn.rotation());
            }
            return entity;
        }
        if (!(state.getBlock() instanceof EntityBlock block)) {
            return null;
        }
        BlockEntity entity = block.newBlockEntity(pos, state);
        if (entity != null) {
            entity.setLevel(level);
            if (present()) {
                CompoundTag data = tag();
                data.putInt("x", pos.getX());
                data.putInt("y", pos.getY());
                data.putInt("z", pos.getZ());
                BlockEntityData.load(level.registryAccess(), entity, data);
            }
            for (UnloadedBlock.Turn turn : turns) {
                SchematicPrinter.adapter().turn(entity, turn.mirror(), turn.rotation());
            }
        }
        return entity;
    }

    public CompoundTag save() {
        return Writer.of().blob("nbt", tag).children("turns", turns, UnloadedBlock.Turn::save).tag();
    }

    public static BlockData load(CompoundTag tag) {
        return new BlockData(Required.compound(tag, "nbt"), UnloadedBlock.turnsOf(Reader.of(tag)));
    }
}
