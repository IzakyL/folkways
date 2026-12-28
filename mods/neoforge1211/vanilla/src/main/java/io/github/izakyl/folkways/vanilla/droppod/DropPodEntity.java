package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.ColonyDamage;
import io.github.izakyl.folkways.core.command.api.CrewSelection;
import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.person.MovingCabin;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

public final class DropPodEntity extends Entity implements MovingCabin {

    private static final EntityDataAccessor<Integer> PHASE =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    // A just-placed seat may not yet be in the level's entity lookup while its chunk is being loaded.
    private static final java.util.Map<ServerLevel, java.util.List<java.lang.ref.WeakReference<DropPodEntity>>> DOCKED =
        new java.util.WeakHashMap<>();
    private WorldPos anchor;
    private WorldPos launchGate;
    private static final EntityDataAccessor<Integer> KIND =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FACING =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> CARGO =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> CARRIER_ID =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> CARRIER_CELL =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.BLOCK_POS);
    private UUID moving;
    private BlockPos movingCell;
    private int missingTicks;

    private static final EntityDataAccessor<Integer> DEPLOYMENT =
        SynchedEntityData.defineId(DropPodEntity.class, EntityDataSerializers.INT);
    private static final float FLOOR = -2 / 16f;
    private static final float BASE = -3 / 16f;
    private static final int OPEN_AT = 2;
    private static final int LIFT_AT = OPEN_AT + 4;
    private static final int RELEASE_AT = LIFT_AT + 10;
    private int landedTicks;

    private UUID colony;
    private final SimpleContainer supplies = new SimpleContainer(27) {
        @Override
        public boolean stillValid(Player player) {
            return isAlive() && landed() && player.distanceToSqr(DropPodEntity.this) <= 64;
        }
    };

    public Optional<Container> crate(UUID owner) {
        return isAlive() && landed() && kind() == PodBlock.Kind.SUPPLY && owner.equals(colony)
            ? Optional.of(supplies) : Optional.empty();
    }

    public SimpleContainer supplies() {
        return supplies;
    }

    public void loadSupplies(CompoundTag tag, Direction facing) {
        loadSupplies(tag);
        entityData.set(FACING, facing.get3DDataValue());
    }

    private void loadSupplies(CompoundTag tag) {
        PodBlockEntity.readItems(tag, supplies, registryAccess());
    }

    public DropPodEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        supplies.addListener(ignored -> {
            if (level() instanceof ServerLevel server && landed() && isAddedToLevel()) {
                InventoryFeedback.store(server, WorldPos.of(server, blockPosition()));
            }
        });
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, 0);
        builder.define(DEPLOYMENT, 0);
        builder.define(KIND, 0);
        builder.define(FACING, Direction.NORTH.get3DDataValue());
        builder.define(CARGO, "");
        builder.define(CARRIER_ID, -1);
        builder.define(CARRIER_CELL, BlockPos.ZERO);
    }

    public Optional<Vec3> movingCabin(float partialTick) {
        int id = entityData.get(CARRIER_ID);
        if (!docked() || id == -1) return Optional.empty();
        return CreatePodMotion.renderPosition(level().getEntity(id), entityData.get(CARRIER_CELL), partialTick);
    }

    public boolean docked() {
        return entityData.get(PHASE) == 0;
    }

    public boolean landed() {
        return entityData.get(PHASE) == 2;
    }

    private float progress(float partial, int start, int end) {
        // A partial frame only advances the deployment clock after touchdown.
        if (!landed()) return 0;
        float t = net.minecraft.util.Mth.clamp((entityData.get(DEPLOYMENT) + partial - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    float shellOffset(float partial) {
        // Bury the walls up to the underside of the roof, leaving the collision point untouched.
        return -31 / 16f * progress(partial, 0, OPEN_AT);
    }

    float roofOpening(float partial) {
        return progress(partial, OPEN_AT, LIFT_AT);
    }

    public float liftOffset(float partial) {
        // At full extension the underside of the platform rests on the impact surface.
        return net.minecraft.util.Mth.lerp(progress(partial, LIFT_AT, RELEASE_AT), shellOffset(partial), -BASE);
    }

    public float cabinFloor(float partial) {
        return FLOOR + liftOffset(partial);
    }

    boolean supplyOpen() {
        return landed() && entityData.get(DEPLOYMENT) >= LIFT_AT;
    }

    public PodBlock.Kind kind() {
        return PodBlock.Kind.values()[entityData.get(KIND)];
    }

    public Direction facing() {
        return Direction.from3DDataValue(entityData.get(FACING));
    }

    public Optional<WorldPos> anchor() {
        return Optional.ofNullable(anchor);
    }

    public String cargo() {
        return entityData.get(CARGO);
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
        pod.entityData.set(CARGO, cargo);
        if (PodBlock.lower(level.getBlockState(pos)) || DropPodLauncher.lower(level.getBlockState(pos))) {
            pod.entityData.set(FACING, level.getBlockState(pos).getValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).get3DDataValue());
        }
        pod.setPos(WorldSpaces.world(level, pod.anchor).orElse(Vec3.atBottomCenterOf(pos)));
        if (!level.addFreshEntity(pod)) return null;
        DOCKED.computeIfAbsent(level, ignored -> new java.util.ArrayList<>())
            .add(new java.lang.ref.WeakReference<>(pod));
        return pod;
    }

    public static Optional<DropPodEntity> byStoredSeat(ServerLevel level, StructureBlockInfo info) {
        if (info == null || info.nbt() == null || !info.nbt().hasUUID("seat")) return Optional.empty();
        UUID id = info.nbt().getUUID("seat");
        Entity entity = level.getEntity(id);
        if (entity instanceof DropPodEntity pod && pod.docked()) return Optional.of(pod);
        var pending = DOCKED.get(level);
        if (pending != null) {
            for (var ref : pending) {
                DropPodEntity pod = ref.get();
                if (pod != null && pod.docked() && !pod.isRemoved() && id.equals(pod.getUUID())) return Optional.of(pod);
            }
        }
        return Optional.empty();
    }

    private Vec3 storedWorld(ServerLevel level, BlockPos cell) {
        Vec3 stored = Vec3.atBottomCenterOf(cell);
        return WorldSpaces.containing(level, cell).map(frame ->
            frame.toWorld(stored.subtract(Vec3.atLowerCornerOf(frame.storageOrigin())))).orElse(stored);
    }

    public void dockAt(ServerLevel level, BlockPos cell) {
        anchor = WorldSpaces.at(level, cell);
        moving = null;
        movingCell = null;
        entityData.set(CARRIER_ID, -1);
        setPos(storedWorld(level, cell));
    }

    private boolean owns(ServerLevel level, BlockPos cell) {
        if (level.getBlockEntity(cell) instanceof PodBlockEntity data) return getUUID().equals(data.seat());
        if (level.getBlockEntity(cell) instanceof LauncherBlockEntity tube) {
            var info = tube.contained();
            return info != null && info.nbt() != null && info.nbt().hasUUID("seat")
                && getUUID().equals(info.nbt().getUUID("seat"));
        }
        return false;
    }

    private boolean followBlocks(ServerLevel level, BlockPos cell) {
        if (moving == null && owns(level, cell)) {
            dockAt(level, cell);
            return true;
        }
        var carried = CreatePodMotion.find(level, getUUID());
        if (carried.isPresent()) {
            moving = carried.get().entity().getUUID();
            entityData.set(CARRIER_ID, carried.get().entity().getId());
            entityData.set(CARRIER_CELL, carried.get().cell());
            movingCell = carried.get().cell();
            setPos(carried.get().world());
            return true;
        }
        BlockPos last = anchor.realm() instanceof io.github.izakyl.folkways.core.world.api.Realm.Frame frame
            ? WorldSpaces.frame(level, frame.structure()).map(space ->
                space.storage(BlockPos.containing(space.toLocal(position()).add(0, .05, 0)))).orElse(cell)
            : BlockPos.containing(position().add(0, .05, 0));
        for (BlockPos base : java.util.List.of(cell, last)) {
            for (BlockPos next : BlockPos.betweenClosed(base.offset(-1, -1, -1), base.offset(1, 1, 1))) {
                if (owns(level, next)) {
                    dockAt(level, next);
                    return true;
                }
            }
        }
        return false;
    }

    public void disembark() {
        if (!(level() instanceof ServerLevel server)) return;
        Entity rider = getFirstPassenger();
        if (rider == null) return;
        Vec3 beside = PodLanding.safe(server, position());
        rider.stopRiding();
        if (rider.getVehicle() != this) {
            rider.teleportTo(beside.x, beside.y, beside.z);
            rider.setDeltaMovement(Vec3.ZERO);
            rider.fallDistance = 0;
            if (landed() && colony != null && kind() == PodBlock.Kind.CREW) {
                Colonies.of(server.getServer(), colony).ifPresent(owner ->
                    CrewSelection.landed(owner, rider.getUUID(), getUUID()));
            }
        }
    }

    public void unpack(boolean creative) {
        if (!docked()) return;
        disembark();
        ItemStack stack = DropPodContent.stack(kind(), cargo());
        if (!creative && !stack.isEmpty()) level().addFreshEntity(new ItemEntity(level(), getX(), getY(), getZ(), stack));
        discard();
    }

    public void launch(Vec3 start, Vec3 velocity, WorldPos gate) {
        Entity rider = getFirstPassenger();
        if (rider != null) {
            rider.fallDistance = 0;
            colony = Bodies.colonyOf(rider).orElse(colony);
            // Residents may have formed their squad after boarding the docked pods.
            if (level() instanceof ServerLevel server && colony != null && kind() == PodBlock.Kind.CREW) {
                Colonies.of(server.getServer(), colony).ifPresent(owner ->
                    CrewSelection.launch(owner, rider.getUUID(), getUUID()));
            }
        }
        launchGate = gate;
        setPos(start);
        setDeltaMovement(velocity);
        entityData.set(PHASE, 1);
        anchor = null;
        moving = null;
        movingCell = null;
        entityData.set(CARRIER_ID, -1);
    }

    public Optional<UUID> owner() {
        return Optional.ofNullable(colony);
    }

    public void owner(UUID id) {
        colony = id;
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, net.minecraft.world.entity.EntityDimensions dimensions,
                                               float partialTick) {
        // Entity.positionRider subtracts the passenger's hip attachment. Keep the feet on the recessed floor.
        return passenger.getVehicleAttachmentPoint(this).add(0, FLOOR, 0);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return docked() && kind() == PodBlock.Kind.CREW && getPassengers().isEmpty();
    }

    @Override
    public boolean isPickable() {
        return docked() && kind() != PodBlock.Kind.SUPPLY || landed() && kind() == PodBlock.Kind.SUPPLY;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!landed() || kind() != PodBlock.Kind.SUPPLY) return super.interact(player, hand);
        if (!level().isClientSide()) {
            player.openMenu(new SimpleMenuProvider(
                (id, inventory, viewer) -> ChestMenu.threeRows(id, inventory, supplies),
                DropPodContent.stack(kind(), "").getHoverName()));
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide() || isRemoved() || !landed() || kind() != PodBlock.Kind.SUPPLY
            || !(source.getEntity() instanceof Player)) return false;
        spill();
        return true;
    }

    /** A landed supply pod is spent: its supplies fall out where it stands and the pod itself is gone. */
    private void spill() {
        for (ItemStack stack : supplies.getItems()) {
            if (!stack.isEmpty()) spawnAtLocation(stack);
        }
        supplies.clearContent();
        discard();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        if (docked()) {
            if (anchor == null || !anchor.in(server)) return;
            BlockPos cell = anchor.block(server);
            if (!server.hasChunkAt(cell)) return;
            if (followBlocks(server, cell)) {
                missingTicks = 0;
            } else if (++missingTicks > 20) {
                unpack(false);
            }
            return;
        }
        if (getFirstPassenger() != null) getFirstPassenger().fallDistance = 0;
        if (landed()) {
            landedTicks++;
            if (landedTicks <= RELEASE_AT) {
                entityData.set(DEPLOYMENT, landedTicks);
                if (landedTicks == OPEN_AT) {
                    server.playSound(null, blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
                }
                if (landedTicks < RELEASE_AT) return;
            }
            if (getFirstPassenger() != null) disembark();
            if (landedTicks >= 600 && getFirstPassenger() == null) {
                if (kind() == PodBlock.Kind.SUPPLY) spill();
                else discard();
            }
            return;
        }
        Vec3 velocity = getDeltaMovement();
        Vec3 next = position().add(velocity);
        var hit = PodFlight.collision(server, position(), next, launchGate);
        setDeltaMovement(PodFlight.step(velocity));
        setPos(hit.orElse(next));
        server.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 3, .1, .1, .1, .02);
        server.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 4, .1, .1, .1, .02);
        if (hit.isPresent() || getY() < server.getMinBuildHeight()) {
            server.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY(), getZ(), 12, .25, .1, .25, .02);
            land(server);
        }
    }

    private void land(ServerLevel server) {
        entityData.set(PHASE, 2);
        setDeltaMovement(Vec3.ZERO);
        Entity rider = getFirstPassenger();
        if (kind() == PodBlock.Kind.CREW) {
            var owner = colony == null ? java.util.Optional.<io.github.izakyl.folkways.core.colony.api.Colony>empty()
                : Colonies.of(server.getServer(), colony);
            for (LivingEntity other : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4),
                candidate -> candidate instanceof net.minecraft.world.entity.Mob && candidate != rider)) {
                if (other.position().distanceToSqr(position()) > 16
                    || owner.filter(c -> ColonyDamage.belongs(server, c, other)).isPresent()
                    || owner.isEmpty() && Bodies.colonyOf(other).isPresent()) continue;
                other.hurt(damageSources().generic(), 6);
                Vec3 offset = other.position().subtract(position());
                other.knockback(1, -offset.x, -offset.z);
            }
            server.playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, .6f, .8f);
            return;
        }
        disembark();
        if (kind() == PodBlock.Kind.SUPPLY) {
            PodInventory.landed(server, this);
        } else if (kind() == PodBlock.Kind.EMPLACEMENT) {
            try {
                if (!cargo().isEmpty()) {
                    io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload.deliver(
                        server, position(), cargo(), colony, facing().toYRot());
                }
            } finally {
                discard();
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(PHASE, tag.getInt("phase"));
        anchor = WorldPos.load(Reader.of(tag.getCompound("anchor"))).orElse(null);
        launchGate = WorldPos.load(Reader.of(tag.getCompound("gate"))).orElse(null);
        entityData.set(KIND, tag.getInt("kind"));
        entityData.set(CARGO, tag.getString("cargo"));
        entityData.set(FACING, tag.contains("facing") ? tag.getInt("facing") : Direction.NORTH.get3DDataValue());
        colony = tag.hasUUID("colony") ? tag.getUUID("colony") : null;
        landedTicks = tag.getInt("landed_ticks");
        entityData.set(DEPLOYMENT, Math.min(landedTicks, RELEASE_AT));
        if (kind() == PodBlock.Kind.SUPPLY) loadSupplies(tag);
        moving = tag.hasUUID("carrier") ? tag.getUUID("carrier") : null;
        movingCell = moving == null ? null : net.minecraft.core.BlockPos.of(tag.getLong("carrier_cell"));

    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("phase", entityData.get(PHASE));
        if (anchor != null) tag.put("anchor", anchor.save());
        if (launchGate != null) tag.put("gate", launchGate.save());
        tag.putInt("kind", entityData.get(KIND));
        tag.putString("cargo", cargo());
        tag.putInt("facing", entityData.get(FACING));
        if (colony != null) tag.putUUID("colony", colony);
        tag.putInt("landed_ticks", landedTicks);
        if (kind() == PodBlock.Kind.SUPPLY) PodBlockEntity.writeItems(tag, supplies, registryAccess());
        if (moving != null && movingCell != null) {
            tag.putUUID("carrier", moving);
            tag.putLong("carrier_cell", movingCell.asLong());
        }

    }

    // The piston animation and the free-falling cabin both lead the passenger's network updates.
    @Override
    public Vec3 cabinFloorAt(float partialTick) {
        return movingCabin(partialTick).orElseGet(() -> new Vec3(xOld, yOld, zOld).lerp(position(), partialTick))
            .add(0, cabinFloor(partialTick), 0);
    }
}
