package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.solve.api.Ballistics;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.ItemStackHandler;

public final class BombRackBlockEntity extends BlockEntity {
    private static final int OPEN_TICKS = 30;
    private long closeAt;

    final ItemStackHandler inventory = new ItemStackHandler(9) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(Items.TNT) || warnautics(stack).isPresent();
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    };

    public BombRackBlockEntity(BlockPos pos, BlockState state) {
        super(ShipRoomContent.BOMB_RACK_ENTITY.get(), pos, state);
    }

    private static boolean bombId(ResourceLocation id) {
        return id.getNamespace().equals("cbc_more_content") && id.getPath().endsWith("_bomb");
    }

    private static Optional<BlockState> warnautics(ItemStack stack) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!bombId(id)) return Optional.empty();
        return BuiltInRegistries.BLOCK.getOptional(id).map(Block::defaultBlockState)
            .filter(state -> state.hasProperty(BlockStateProperties.FACING))
            .map(state -> state.setValue(BlockStateProperties.FACING, Direction.DOWN));
    }

    int bombs() {
        int count = 0;
        for (int i = 0; i < inventory.getSlots(); i++) count += inventory.getStackInSlot(i).getCount();
        return count;
    }

    private BlockPos hatch() {
        BlockPos below = worldPosition.below();
        return level.getBlockState(below.below()).getBlock() instanceof TrapDoorBlock ? below.below() : below;
    }

    private BlockPos outlet() {
        BlockPos door = hatch();
        return level.getBlockState(door).getBlock() instanceof TrapDoorBlock ? door.below() : door;
    }

    private void open(boolean open) {
        BlockPos door = hatch();
        var state = level.getBlockState(door);
        if (state.getBlock() instanceof TrapDoorBlock && !state.getValue(BlockStateProperties.POWERED)) {
            level.setBlockAndUpdate(door, state.setValue(BlockStateProperties.OPEN, open));
        }
    }

    boolean powering() {
        // DropBombBlock checks for a live neighbour again on its scheduled tick, including on Sable plots.
        if (closeAt == 0) return false;
        var below = level.getBlockState(worldPosition.below());
        return bombId(BuiltInRegistries.BLOCK.getKey(below.getBlock()));
    }

    void tick() {
        if (closeAt == 0 || level.getGameTime() < closeAt) return;
        closeAt = 0;
        open(false);
        setChanged();
    }

    boolean release(ServerLevel server) {
        BlockPos below = worldPosition.below();
        BlockPos outlet = outlet();
        if (!server.isEmptyBlock(outlet)) return false;
        var gap = server.getBlockState(below);
        if (!gap.isAir() && !(gap.getBlock() instanceof TrapDoorBlock)) return false;

        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            long previous = closeAt;
            closeAt = server.getGameTime() + OPEN_TICKS;
            open(true);
            boolean released = stack.is(Items.TNT) ? dropTnt(server, outlet)
                : server.isEmptyBlock(below) && warnautics(stack)
                    .map(state -> server.setBlockAndUpdate(below, state)).orElse(false);
            if (!released) {
                closeAt = previous;
                if (previous == 0) open(false);
                return false;
            }
            inventory.extractItem(slot, 1, false);
            return true;
        }
        return false;
    }

    private record Drop(Vec3 start, Vec3 velocity) {
        Ballistics.Landing landing(ServerLevel level) {
            Vec3 position = start;
            Vec3 motion = velocity;
            // PrimedTnt applies gravity before moving and drag afterwards.
            for (int tick = 1; tick <= Ballistics.MAX_TICKS; tick++) {
                motion = motion.add(0, -.04, 0);
                Vec3 next = position.add(motion);
                var hit = level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.BLOCK) return new Ballistics.Landing(hit.getLocation(), tick);
                if (next.y < level.getMinBuildHeight()) return new Ballistics.Landing(next, tick);
                position = next;
                motion = motion.scale(.98);
            }
            return new Ballistics.Landing(position, Ballistics.MAX_TICKS);
        }
    }

    private Drop drop(BlockPos outlet) {
        return WorldSpaces.containing(level, worldPosition).map(frame -> {
            Vec3 local = Vec3.atBottomCenterOf(frame.local(outlet));
            return new Drop(frame.toWorld(local), frame.velocity(local));
        }).orElseGet(() -> new Drop(Vec3.atBottomCenterOf(outlet), Vec3.ZERO));
    }

    Vec3 impact(ServerLevel server) {
        return drop(outlet()).landing(server).point();
    }

    private boolean dropTnt(ServerLevel server, BlockPos outlet) {
        Drop drop = drop(outlet);
        Vec3 start = drop.start();
        PrimedTnt tnt = new PrimedTnt(server, start.x, start.y, start.z, null);
        tnt.setDeltaMovement(drop.velocity());
        tnt.setFuse(Math.max(10, (int) drop.landing(server).ticks()));
        return server.addFreshEntity(tnt);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.put("inventory", inventory.serializeNBT(lookup));
        if (closeAt != 0) tag.putLong("closeAt", closeAt);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        inventory.deserializeNBT(lookup, tag.getCompound("inventory"));
        closeAt = tag.getLong("closeAt");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
