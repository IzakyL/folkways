package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.ColonyDamage;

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
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.Direction;

import net.minecraft.world.phys.Vec3;

public final class DropPodEntity extends Entity {

    private static final EntityDataAccessor<Integer> PHASE =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    // A just-placed seat may not yet be in the level's entity lookup while its chunk is being loaded.
    private static final java.util.Map<ServerLevel, java.util.List<java.lang.ref.WeakReference<DropPodEntity>>> DOCKED =
        new java.util.WeakHashMap<>();
    private WorldPos anchor;
    private static final EntityDataAccessor<Integer> KIND =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private String cargo = "";

    private int landedTicks;

    private UUID colony;

    public DropPodEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, 0);
        builder.define(KIND, 0);
    }

    public boolean docked() {
        return entityData.get(PHASE) == 0;
    }

    public boolean landed() {
        return entityData.get(PHASE) == 2;
    }

    public PodBlock.Kind kind() {
        return PodBlock.Kind.values()[entityData.get(KIND)];
    }

    public String cargo() {
        return cargo;
    }

    public static Optional<DropPodEntity> at(ServerLevel level, BlockPos pos) {
        WorldPos address = WorldSpaces.at(level, pos);
        var pending = DOCKED.get(level);
        if (pending != null) {
            pending.removeIf(reference -> reference.get() == null || reference.get().isRemoved()
                || !reference.get().docked());
            for (var reference : pending) {
                DropPodEntity pod = reference.get();
                if (pod != null && address.equals(pod.anchor)) return Optional.of(pod);
            }
        }
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof DropPodEntity pod && pod.docked() && address.equals(pod.anchor)) {
                return Optional.of(pod);
            }
        }
        return Optional.empty();
    }

    public static DropPodEntity createDocked(ServerLevel level, BlockPos pos, PodBlock.Kind kind, String cargo) {
        DropPodEntity pod = DropPodContent.POD_ENTITY.get().create(level);
        if (pod == null) return null;
        pod.anchor = WorldSpaces.at(level, pos);
        pod.entityData.set(KIND, kind.ordinal());
        pod.cargo = cargo;
        pod.setPos(WorldSpaces.world(level, pod.anchor).orElse(Vec3.atBottomCenterOf(pos)));
        if (!level.addFreshEntity(pod)) return null;
        DOCKED.computeIfAbsent(level, ignored -> new java.util.ArrayList<>())
            .add(new java.lang.ref.WeakReference<>(pod));
        return pod;
    }

    public void unpack(boolean creative) {
        if (!docked()) return;
        ejectPassengers();
        ItemStack stack = DropPodContent.stack(kind(), cargo);
        if (!creative && !stack.isEmpty()) level().addFreshEntity(new ItemEntity(level(), getX(), getY(), getZ(), stack));
        discard();
    }

    public void launch(Vec3 start, Vec3 velocity) {
        colony = getFirstPassenger() == null ? colony : Bodies.colonyOf(getFirstPassenger()).orElse(colony);
        setPos(start);
        if (getFirstPassenger() != null) getFirstPassenger().fallDistance = 0;
        setDeltaMovement(velocity);
        entityData.set(PHASE, 1);
        anchor = null;
    }

    public Optional<UUID> owner() {
        return Optional.ofNullable(colony);
    }

    public void owner(UUID id) {
        colony = id;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return docked() && kind() == PodBlock.Kind.CREW && getPassengers().isEmpty();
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
            if (anchor == null || !anchor.in(server)) return;
            BlockPos cell = anchor.block(server);
            if (!server.hasChunkAt(cell)) return;
            if (!PodBlock.lower(server.getBlockState(cell))) {
                // The pushable cells carry no block entity. Follow the moving piston's lower cell.
                boolean found = false;
                for (Direction direction : Direction.values()) {
                    BlockPos next = cell.relative(direction);
                    if (server.getBlockEntity(next) instanceof PistonMovingBlockEntity moving
                        && PodBlock.lower(moving.getMovedState()) && moving.getMovementDirection() == direction
                        || PodBlock.lower(server.getBlockState(next)) && !at(server, next).isPresent()) {
                        anchor = WorldSpaces.at(server, next);
                        found = true;
                        break;
                    }
                }
                if (!found && !(server.getBlockEntity(cell) instanceof PistonMovingBlockEntity)) {
                    unpack(false);
                    return;
                }
            }
            WorldSpaces.world(server, anchor).ifPresent(this::setPos);
            return;
        }
        if (getFirstPassenger() != null) getFirstPassenger().fallDistance = 0;
        if (landed()) {
            if (++landedTicks >= 600) discard();
            return;
        }
        Vec3 velocity = PodFlight.step(getDeltaMovement());
        Vec3 next = position().add(velocity);
        var hit = PodFlight.collision(server, position(), next);
        setDeltaMovement(velocity);
        setPos(hit.orElse(next));
        server.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 3, .1, .1, .1, .02);
        server.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 4, .1, .1, .1, .02);
        if (hit.isPresent() || getY() < server.getMinBuildHeight()) land(server);
    }

    private void land(ServerLevel server) {
        entityData.set(PHASE, 2);
        setDeltaMovement(Vec3.ZERO);
        Entity rider = getFirstPassenger();
        if (kind() == PodBlock.Kind.CREW) {
            var owner = colony == null ? java.util.Optional.<io.github.izakyl.folkways.core.colony.api.Colony>empty()
                : Colonies.of(server.getServer(), colony);
            for (LivingEntity other : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4),
                candidate -> candidate instanceof Enemy && candidate != rider)) {
                if (other.position().distanceToSqr(position()) > 16
                    || owner.filter(c -> ColonyDamage.belongs(server, c, other)).isPresent()) continue;
                other.hurt(damageSources().generic(), 6);
                Vec3 offset = other.position().subtract(position());
                other.knockback(1, -offset.x, -offset.z);
            }
            server.playSound(null, blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
        }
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
        if (kind() != PodBlock.Kind.CREW && !cargo.isEmpty()) {
            io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload.deliver(server, position(), cargo, colony);
            if (kind() == PodBlock.Kind.BOMBARD) discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(PHASE, tag.getInt("phase"));
        anchor = WorldPos.load(Reader.of(tag.getCompound("anchor"))).orElse(null);
        entityData.set(KIND, tag.getInt("kind"));
        cargo = tag.getString("cargo");
        colony = tag.hasUUID("colony") ? tag.getUUID("colony") : null;
        landedTicks = tag.getInt("landed_ticks");

    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("phase", entityData.get(PHASE));
        if (anchor != null) tag.put("anchor", anchor.save());
        tag.putInt("kind", entityData.get(KIND));
        tag.putString("cargo", cargo);
        if (colony != null) tag.putUUID("colony", colony);
        tag.putInt("landed_ticks", landedTicks);

    }
}
