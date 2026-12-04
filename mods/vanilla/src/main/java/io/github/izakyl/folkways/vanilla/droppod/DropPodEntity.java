package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.solve.api.Ballistics;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class DropPodEntity extends Entity {
    private static final Ballistics.Model FLIGHT = new Ballistics.Model(4, .08, 1);
    private static final EntityDataAccessor<Integer> PHASE =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private WorldPos launcher;
    private Vec3 origin;
    private Ballistics.Shot shot;
    private int flightTicks;
    private int landedTicks;
    private PodPayload payload = new PodPayload.Crew();
    private UUID colony;

    public DropPodEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, 0);
    }

    public boolean docked() {
        return entityData.get(PHASE) == 0;
    }

    public boolean landed() {
        return entityData.get(PHASE) == 2;
    }

    public Optional<LauncherBlockEntity> launcher() {
        if (launcher == null || !launcher.in(level())) return Optional.empty();
        return level().getBlockEntity(launcher.block(level())) instanceof LauncherBlockEntity block
            ? Optional.of(block) : Optional.empty();
    }

    public void dock(WorldPos address, Vec3 where) {
        launcher = address;
        setPos(where);
    }

    public boolean launch(Vec3 start, Vec3 target, PodPayload carrying) {
        Vec3 from = start.add(0, 2, 0);
        var solutions = Ballistics.solve(FLIGHT, target.subtract(from));
        if (solutions.isEmpty()) return false;
        shot = solutions.getLast();
        origin = from;
        payload = carrying;
        colony = getFirstPassenger() == null ? colony : Bodies.colonyOf(getFirstPassenger()).orElse(colony);
        setPos(start);
        entityData.set(PHASE, 1);
        launcher = null;
        return true;
    }

    public Optional<UUID> owner() {
        return Optional.ofNullable(colony);
    }

    public void owner(UUID id) {
        colony = id;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return docked() && getPassengers().isEmpty() && launcher().filter(LauncherBlockEntity::loaded).isPresent();
    }

    @Override
    public boolean isPickable() {
        return docked();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        if (docked()) {
            if (launcher != null && launcher.in(server) && server.hasChunkAt(launcher.block(server))) {
                launcher().ifPresentOrElse(block -> setPos(block.world(0)), () -> {
                    ejectPassengers();
                    discard();
                });
            }
            return;
        }
        if (landed()) {
            if (++landedTicks >= 600) discard();
            return;
        }
        if (shot == null || origin == null) {
            land(server);
            return;
        }
        flightTicks++;
        double time = flightTicks - 4;
        Vec3 next = time < 0 ? origin.add(0, time * .5, 0)
            : origin.add(Ballistics.position(FLIGHT, shot.aim(), Math.min(time, shot.ticks())));
        setDeltaMovement(next.subtract(position()));
        setPos(next);
        server.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 3, .1, .1, .1, .02);
        server.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 4, .1, .1, .1, .02);
        if (time >= shot.ticks()) land(server);
    }

    private void land(ServerLevel server) {
        entityData.set(PHASE, 2);
        setDeltaMovement(Vec3.ZERO);
        Entity rider = getFirstPassenger();
        if (rider != null) {
            rider.stopRiding();
            for (BlockPos cell : BlockPos.betweenClosed(blockPosition().offset(-2, 0, -2),
                blockPosition().offset(2, 1, 2))) {
                if (server.getBlockState(cell.below()).isSolidRender(server, cell.below())
                    && server.isEmptyBlock(cell) && server.isEmptyBlock(cell.above())) {
                    rider.teleportTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
                    break;
                }
            }
            rider.fallDistance = 0;
        }
        if (payload instanceof PodPayload.Supply supply) {
            io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload.deliver(server, position(), supply.arguments());
            discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(PHASE, tag.getInt("phase"));
        launcher = WorldPos.load(Reader.of(tag.getCompound("launcher"))).orElse(null);
        colony = tag.hasUUID("colony") ? tag.getUUID("colony") : null;
        landedTicks = tag.getInt("landed_ticks");
        if (tag.contains("payload")) payload = new PodPayload.Supply(tag.getCompound("payload"));
        if (tag.contains("origin_x")) {
            origin = new Vec3(tag.getDouble("origin_x"), tag.getDouble("origin_y"), tag.getDouble("origin_z"));
            shot = new Ballistics.Shot(new Ballistics.Aim(tag.getDouble("yaw"), tag.getDouble("pitch")),
                tag.getDouble("duration"));
            flightTicks = tag.getInt("flight_ticks");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("phase", entityData.get(PHASE));
        if (launcher != null) tag.put("launcher", launcher.save());
        if (colony != null) tag.putUUID("colony", colony);
        tag.putInt("landed_ticks", landedTicks);
        if (payload instanceof PodPayload.Supply supply) tag.put("payload", supply.arguments());
        if (origin != null && shot != null) {
            tag.putDouble("origin_x", origin.x);
            tag.putDouble("origin_y", origin.y);
            tag.putDouble("origin_z", origin.z);
            tag.putDouble("yaw", shot.aim().yaw());
            tag.putDouble("pitch", shot.aim().pitch());
            tag.putDouble("duration", shot.ticks());
            tag.putInt("flight_ticks", flightTicks);
        }
    }
}
