package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ResourceKind;
import io.github.izakyl.folkways.core.facility.api.control.Signal.Write;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class GunDirectorBlockEntity extends BlockEntity {
    private static final List<BlockPos> OFFSETS = BlockPos.betweenClosedStream(-6, -3, -6, 6, 4, 6)
        .filter(offset -> !offset.equals(BlockPos.ZERO))
        .map(BlockPos::immutable)
        .sorted(Comparator.comparingDouble(offset -> offset.distSqr(BlockPos.ZERO)))
        .toList();

    private static final int STALLED = 20;

    // Only the lease that seated a gunner may stand them up again.
    UUID gunner;
    private WorldPos mount;
    private Value.Vector target;
    private Value turning;
    // Where the mount stood when last seen to move, and since when it has not.
    private Value laid;
    private long laidAt;
    private Shot shot;
    private long deadline;
    private Consumer<Write> settled;

    public GunDirectorBlockEntity(BlockPos pos, BlockState state) {
        super(ShipRoomContent.GUN_DIRECTOR_ENTITY.get(), pos, state);
    }

    static Optional<WorldPos> nearest(ServerLevel level, WorldPos origin, Predicate<WorldPos> accepts) {
        var center = origin.block(level);
        for (var offset : OFFSETS) {
            var cell = center.offset(offset);
            if (!level.isLoaded(cell) || level.getBlockState(cell).isAir()) continue;
            var at = WorldPos.of(level, cell);
            if (origin.sameRealm(at) && accepts.test(at)) return Optional.of(at);
        }
        return Optional.empty();
    }

    Optional<WorldPos> seat(ServerLevel level) {
        return nearest(level, WorldPos.of(level, worldPosition), pos -> BlockSeats.at(level, pos.block(level)).isPresent());
    }

    Optional<WorldPos> mount(ServerLevel level) {
        if (mount == null || !GunMount.assembled(level, mount)) {
            mount = nearest(level, WorldPos.of(level, worldPosition), pos -> GunMount.assembled(level, pos)).orElse(null);
        }
        return Optional.ofNullable(mount);
    }

    Optional<GunMount> gun(ServerLevel level) {
        return mount(level).flatMap(pos -> GunMount.read(level, pos));
    }

    boolean busy() {
        return turning != null || shot != null;
    }

    void whenReady(Consumer<Write> settled) {
        if (busy()) this.settled = settled;
        else settled.accept(Write.WRITTEN);
    }

    Value target(GunMount gun) {
        return target == null ? gun.borePoint() : target;
    }

    Write aim(ServerLevel level, WorldPos at, Mob writer, Value.Vector point) {
        var gun = GunMount.read(level, at).orElse(null);
        if (gun == null) return Write.REFUSED;
        var angles = gun.angles(point).orElse(null);
        if (angles == null) return Write.REFUSED;
        var result = gun.aim().write(level, writer, angles);
        if (result == Write.WRITTEN) {
            target = point;
            turning = angles;
            laid = null;
            deadline = level.getGameTime() + 1220;
            setChanged();
        }
        return result;
    }

    Write fire(ServerLevel level, WorldPos at, Mob writer) {
        var operator = writer.getUUID();
        if (GunMount.loaded(level, at)) {
            var result = trigger(level, at, writer);
            if (result != Write.BUSY) return result;
            shot = new Shot(at, operator, null, new ArrayDeque<>());
        } else {
            var breech = Ports.at(level, at, ResourceKind.ITEM, "breech").orElse(null);
            if (breech == null || !breech.valid(level)) return Write.REFUSED;
            var gun = GunMount.read(level, at).orElse(null);
            if (gun == null) return Write.REFUSED;
            var rack = gun.readyRack().orElse(null);
            if (rack == null) return Write.REFUSED;
            var load = gun.load(rack, breech.contents(level));
            if (load.isEmpty()) return Write.REFUSED;
            shot = new Shot(at, operator, rack.anchor(), new ArrayDeque<>(load));
        }
        deadline = level.getGameTime() + 200;
        return Write.WRITTEN;
    }

    private static Write trigger(ServerLevel level, WorldPos mount, Mob writer) {
        return Controls.signal(level, mount, "fire").map(it -> it.write(level, writer, Value.PULSE)).orElse(Write.REFUSED);
    }

    void tick() {
        if (!busy() || !(level instanceof ServerLevel server)) return;
        var result = step(server);
        if (result == Write.BUSY) return;
        turning = null;
        shot = null;
        if (settled != null) {
            settled.accept(result);
            settled = null;
        }
    }

    private Write step(ServerLevel server) {
        if (server.getGameTime() > deadline || mount == null || !GunMount.assembled(server, mount)) {
            return Write.REFUSED;
        }
        if (turning != null) {
            var aim = Controls.signal(server, mount, "aim");
            if (aim.flatMap(it -> it.commandFeedback()).flatMap(it -> it.read(server))
                    .filter(turning::equals).isPresent()) {
                return Write.WRITTEN;
            }
            var now = aim.flatMap(it -> it.feedback()).flatMap(it -> it.read(server)).orElse(null);
            if (now == null || !now.equals(laid)) {
                laid = now;
                laidAt = server.getGameTime();
            }
            // At the end of its travel the mount stops short of the point.
            return server.getGameTime() - laidAt > STALLED ? Write.REFUSED : Write.BUSY;
        }
        return mount.equals(shot.mount()) ? shot.step(server) : Write.REFUSED;
    }

    // Only the request is queued. Items remain in the rack until the native port can take them.
    private record Shot(WorldPos mount, UUID operator, WorldPos rack, ArrayDeque<ItemStack> pending) {
        Write step(ServerLevel level) {
            if (!(level.getEntity(operator) instanceof Mob writer) || !writer.isAlive()) return Write.REFUSED;
            if (GunMount.loaded(level, mount)) return trigger(level, mount, writer);
            if (pending.isEmpty()) return Write.REFUSED;
            var breech = Ports.at(level, mount, ResourceKind.ITEM, "breech").orElse(null);
            var from = Ports.itemAt(level, rack).orElse(null);
            if (breech == null || !breech.valid(level) || from == null) return Write.REFUSED;
            var next = pending.getFirst();
            breech.prepareDeposit(level, writer, next);
            if (breech.deposit(level, writer, next, true).isEmpty()) return Write.BUSY;
            var item = from.draw(level, writer, next, false);
            if (item.isEmpty()) return Write.REFUSED;
            if (breech.deposit(level, writer, item, false).isEmpty()) {
                if (from.deposit(level, writer, item, false).isEmpty()) Block.popResource(level, rack.block(level), item);
                return Write.REFUSED;
            }
            pending.removeFirst();
            return Write.BUSY;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (target != null) tag.put("target", target.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        target = tag.contains("target") && Value.load(tag.getCompound("target")) instanceof Value.Vector point
            ? point : null;
    }
}
