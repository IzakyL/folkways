package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.vanilla.combat.weapon.MountedMelee;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.person.ambient.AmbientLife;
import io.github.izakyl.folkways.vanilla.person.ambient.AmbientResidents;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.look.LookPool;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.name.ColonyNames;
import io.github.izakyl.folkways.vanilla.person.name.ResidentNames;
import io.github.izakyl.folkways.vanilla.person.trait.Traits;
import io.github.izakyl.folkways.core.work.support.walk.OpenDoorwayGoal;
import io.github.izakyl.folkways.core.work.support.walk.ResidentMoveControl;
import io.github.izakyl.folkways.core.work.support.walk.ResidentPathNavigation;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ResidentEntity extends ResidentPlatform implements WeaponHands {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-labor");

    private static final String TAG_LOOK = "Look";
    private static final String TAG_GIVEN = "GivenName";
    private static final String TAG_SURNAME = "Surname";

    private static final EntityDataAccessor<String> DATA_LOOK =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_GIVEN =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_SURNAME =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_CAST_LINE =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);

    private static final EntityDataAccessor<String> DATA_WORK_MOTION =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.STRING);

    // Which way a directed work motion reaches, as a ResidentMotion.Reach ordinal.
    private static final EntityDataAccessor<Byte> DATA_REACH =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.BYTE);

    private static final EntityDataAccessor<String> DATA_LEISURE =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<Integer> DATA_LEISURE_PHASE =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Float> DATA_FOOD_LEVEL =
        SynchedEntityData.defineId(ResidentEntity.class, EntityDataSerializers.FLOAT);

    // A presentation copy of LivingPresence's authoritative Hunger, on the 0..20 scale TLM models read.
    // Entity data also reaches observers who never open the resident's book UI. A new/unbound resident is fed.
    public float foodLevel() { return entityData.get(DATA_FOOD_LEVEL); }
    public void foodLevel(float level) { entityData.set(DATA_FOOD_LEVEL, net.minecraft.util.Mth.clamp(level, 0.0F, 20.0F)); }

    public void leisureMotion(String motion) { leisureMotion(motion, 0); }
    public void leisureMotion(String motion, int phase) {
        entityData.set(DATA_LEISURE, motion);
        entityData.set(DATA_LEISURE_PHASE, phase);
        syncMotion();
    }
    public int leisurePhase() { return entityData.get(DATA_LEISURE_PHASE); }
    public String leisureMotion() { return entityData.get(DATA_LEISURE); }

    private WorkGesture workGesture = WorkGesture.NONE;

    public boolean canLookAtConversation() {
        return doing().map(doing -> doing.what().getPath().equals("walking"))
            .orElse(workGesture == WorkGesture.NONE);
    }

    public ResidentMotion workMotion() {
        ResidentMotion motion = ResidentMotion.named(entityData.get(DATA_WORK_MOTION));
        // Scene previews also set leisure directly, without a server body state.
        return motion == ResidentMotion.NONE && level().isClientSide()
            ? ResidentMotion.from(null, WorkGesture.NONE, leisureMotion(), isSleeping(), castLine().isPresent())
            : motion;
    }

    /** Which way the current directed motion reaches. */
    public ResidentMotion.Reach reach() {
        ResidentMotion.Reach[] reaches = ResidentMotion.Reach.values();
        return reaches[Math.floorMod(entityData.get(DATA_REACH), reaches.length)];
    }

    /** The clip the current motion plays: the motion itself, turned the way it reaches when it is directed. */
    public String workClip() {
        return workMotion().clip(reach());
    }

    @Override
    public void workGesture(WorkGesture gesture) {
        workGesture = gesture;
    }

    @Override
    public void setDoing(Doing doing) {
        WeaponHands.super.setDoing(doing);
        syncMotion();
    }

    @Override
    public void clearDoing() {
        WeaponHands.super.clearDoing();
        workGesture = WorkGesture.NONE;
        syncMotion();
    }

    private void syncMotion() {
        if (!(level() instanceof ServerLevel)) {
            return;
        }
        Doing current = doing().orElse(null);
        ResidentMotion motion = ResidentMotion.from(current, workGesture, leisureMotion(),
            isSleeping(), castLine().isPresent());
        entityData.set(DATA_WORK_MOTION, motion.id());
        if (motion == ResidentMotion.SERVING && current != null) {
            // Serving carries the dish the work names, not the bowl or plate it is taken out with: the hand shows
            // the served item so every look can hold it out in front.
            ServedDish.of(current).filter(dish -> !ItemStack.isSameItem(dish, getMainHandItem()))
                .ifPresent(this::presentHeldItem);
        }
    }

    private List<ResourceLocation> innateTraits;
    public enum Family { SIBLING, COUSIN }
    private final java.util.Map<java.util.UUID, Family> family = new java.util.LinkedHashMap<>();
    private Optional<WorkIdentity> activeWork = Optional.empty();

    public java.util.Map<java.util.UUID, Family> family() {
        return java.util.Map.copyOf(family);
    }

    public void family(java.util.UUID resident, Family relation) {
        if (!resident.equals(getUUID())) {
            family.put(resident, relation);
        }
    }

    @Override
    public void activeWork(Optional<WorkIdentity> work) {
        activeWork = work;
    }

    public Optional<WorkIdentity> activeWork() {
        return activeWork;
    }

    public Optional<ResourceLocation> activeTrade() {
        return activeWork.map(WorkIdentity::trade);
    }

    @Override
    public void completedWork(WorkIdentity work) {
        LivingContent.completedWork(this, work);
    }

    @Override
    public Optional<com.google.gson.JsonObject> relationships() {
        return LivingContent.relationships(this);
    }


    /** None for a kind without the needs of a person, as its personality would show in nothing. */
    public List<ResourceLocation> traits() {
        if (!LivingContent.looksAfter(kind())) {
            return List.of();
        }
        if (innateTraits == null && level() instanceof ServerLevel) {
            innateTraits = Traits.draw(level().registryAccess(), getUUID());
        }
        return innateTraits == null ? List.of() : innateTraits;
    }

    @Override
    public List<ResourceLocation> innateTraitIds() {
        return traits();
    }

    public double traitWeight(String key) {
        return Traits.definitions(level().registryAccess(), traits())
            .stream().mapToDouble(trait -> trait.weights().getOrDefault(key, 1.0)).reduce(1.0, (a, b) -> a * b);
    }

    public double traitOffset(String key) {
        return Traits.definitions(level().registryAccess(), traits())
            .stream().mapToDouble(trait -> trait.weights().getOrDefault(key, 0.0)).sum();
    }

    @Override
    public Effects effects() {
        return abilities().with(LivingContent.effects(this));
    }

    /** Effects of perks and traits alone, without the search for the room the resident is in that living effects need. */
    public Effects abilities() {
        return WeaponHands.super.effects().with(Traits.effects(level().registryAccess(), traits()));
    }

    @Override
    public java.util.Optional<com.google.gson.JsonObject> moodExplanation() {
        return LivingContent.moodExplanation(this);
    }

    private AmbientLife ambient;
    private Runnable interruptScene;

    /** The life an add-on gave this resident in place of a colony's; see {@link AmbientResidents}. */
    public Optional<AmbientLife> ambient() {
        return Optional.ofNullable(ambient);
    }

    /** Makes this an ambient resident for good; do so before it is added to its level. */
    public void ambient(AmbientLife life) {
        if (ambient != null || colonyId().isPresent()) {
            throw new IllegalStateException("resident already has a life of its own: " + getUUID());
        }
        ambient = java.util.Objects.requireNonNull(life);
        interruptScene = AmbientResidents.install(this, life);
    }

    @Override
    public boolean enlistable() {
        return ambient == null;
    }

    // An ambient resident is put out anew by its add-on each time; a saved copy would come back without its life.
    @Override
    public boolean shouldBeSaved() {
        return ambient == null && super.shouldBeSaved();
    }

    @Override
    final boolean isAmbient() {
        return ambient != null;
    }

    private boolean handIsPresentation;
    private WeaponAttack weaponAttack;

    public ResidentEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
        moveControl = new ResidentMoveControl(this);
        setPersistenceRequired();
        setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        setDropChance(EquipmentSlot.OFFHAND, 0.0F);
    }

    @FunctionalInterface
    interface Fields {
        <T> void define(EntityDataAccessor<T> key, T initial);
    }

    static void defineFields(Fields fields) {
        fields.define(DATA_LOOK, "");
        fields.define(DATA_GIVEN, "");
        fields.define(DATA_SURNAME, "");
        fields.define(DATA_CAST_LINE, Optional.empty());
        fields.define(DATA_WORK_MOTION, "");
        fields.define(DATA_REACH, (byte) ResidentMotion.Reach.LEVEL.ordinal());
        fields.define(DATA_LEISURE, "");
        fields.define(DATA_LEISURE_PHASE, 0);
        fields.define(DATA_FOOD_LEVEL, 20.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return withReach(PathfinderMob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.MOVEMENT_SPEED, 0.28)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(Attributes.ATTACK_DAMAGE, 1.0));
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorwayGoal(this));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        GroundPathNavigation navigation = new ResidentPathNavigation(this, level);
        navigation.setMaxVisitedNodesMultiplier(FolkwaysVanillaConfig.pathSearchBudget());
        return navigation;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && level() instanceof ServerLevel serverLevel) {
            syncMotion();
            if (!hasActiveAttack() && weaponDrawn()) {
                holsterWeapon();
            }
            if (tickCount % 20 == 0) {
                pinLook(serverLevel);
                pinName(serverLevel);
                leaveWithARazedColony(serverLevel);
            }
        }
    }

    // Vanilla only runs a swing's clock for monsters and players; without it the first swing never ends, so the
    // server swallows every later one and renderers see a swing stuck at its first tick.
    @Override
    public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    // Only social pushing uses the smaller box; blocks and the shared route graph still see the full body.
    @Override
    public void push(Entity other) {
        if (other instanceof ResidentEntity
                && (Math.abs(getX() - other.getX()) >= 0.36D || Math.abs(getZ() - other.getZ()) >= 0.36D)) {
            return;
        }
        super.push(other);
    }

    @Override
    final void enteredLevel() {
        if (level() instanceof ServerLevel serverLevel) {
            colonyId().flatMap(id -> Colonies.of(serverLevel.getServer(), id))
                .ifPresent(colony -> colony.entered(this));
        }
    }

    @Override
    public void presentHeldItem(ItemStack copy) {
        if (hauling(this) || hasActiveAttack()) {
            return;
        }
        // An idle real hand item goes back to the pack before a presentation copy can cover it.
        holsterWeapon();
        handIsPresentation = !copy.isEmpty();
        super.setItemSlot(EquipmentSlot.MAINHAND, copy);
    }

    @Override
    public void clearHandPresentation() {
        if (hauling(this) || hasActiveAttack()) {
            presentCastLine(Optional.empty());
            return;
        }
        holsterWeapon();
        handIsPresentation = false;
        workGesture = WorkGesture.NONE;
        super.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        presentCastLine(Optional.empty());
    }

    @Override
    public void presentCastLine(Optional<BlockPos> cell) {
        entityData.set(DATA_CAST_LINE, cell);
        syncMotion();
    }

    @Override
    public void presentReach(Optional<BlockPos> cell) {
        ResidentMotion.Reach reach = cell
            .map(at -> ResidentMotion.Reach.of(at.getY() + 0.5 - getY()))
            .orElse(ResidentMotion.Reach.LEVEL);
        entityData.set(DATA_REACH, (byte) reach.ordinal());
        syncMotion();
    }

    public Optional<BlockPos> castLine() {
        return entityData.get(DATA_CAST_LINE);
    }

    @Override
    public void setLevelCallback(net.minecraft.world.level.entity.EntityInLevelCallback callback) {
        super.setLevelCallback(new net.minecraft.world.level.entity.EntityInLevelCallback() {
            private boolean removed;

            @Override
            public void onMove() {
                callback.onMove();
            }

            @Override
            public void onRemove(RemovalReason reason) {
                callback.onRemove(reason);
                // Chunk tracking stops before setRemoved; this callback receives every actual removal.
                if (!removed && level() instanceof ServerLevel serverLevel) {
                    removed = true;
                    if (ambient != null) {
                        interruptScene.run();
                        ambient.removed(ResidentEntity.this, reason);
                    }
                    colonyId().flatMap(id -> Colonies.of(serverLevel.getServer(), id))
                        .ifPresent(colony -> colony.removed(getUUID(), reason));
                }
            }
        });
    }

    @Override
    public Mob mob() {
        return this;
    }

    @Override
    public double meleeReach() {
        return MountedMelee.reach(this);
    }

    @Override
    public void strike(LivingEntity target) {
        if (MountedMelee.hit(this, target)) {
            wearWeapon(target);
        }
    }

    /** The native equipment slot is the only physical record of a drawn weapon. */
    public boolean weaponDrawn() {
        return !hauling(this) && !handIsPresentation && !getMainHandItem().isEmpty();
    }

    /** A transient behavior pointer, never an inventory ownership token. */
    public boolean isActiveAttack(WeaponAttack attack) {
        return weaponAttack == attack;
    }

    public boolean hasActiveAttack() {
        return weaponAttack != null;
    }

    public void beginAttack(WeaponAttack attack) {
        if (weaponAttack != null || !(level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            throw new IllegalStateException("resident already attacking or outside the server thread");
        }
        weaponAttack = java.util.Objects.requireNonNull(attack);
    }

    public void endAttack(WeaponAttack attack) {
        if (weaponAttack == attack) {
            weaponAttack = null;
        }
    }

    /** Move the whole pack stack into MAINHAND, without copying or splitting it. */
    public boolean drawWeapon(int packSlot) {
        if (!(level() instanceof ServerLevel level) || !level.getServer().isSameThread()
            || hauling(this) || weaponDrawn() || hasActiveAttack() || packSlot < 0 || packSlot >= pack().getContainerSize()
            || pack().getItem(packSlot).isEmpty()) {
            return false;
        }
        clearHandPresentation();
        handIsPresentation = false;
        workGesture = WorkGesture.NONE;
        super.setItemSlot(EquipmentSlot.MAINHAND, pack().removeItemNoUpdate(packSlot));
        return true;
    }

    /** Return the current physical hand to the pack, spilling only the remainder. */
    public void holsterWeapon() {
        if (!(level() instanceof ServerLevel)) {
            return;
        }
        stopAttack();
        if (!weaponDrawn()) {
            return;
        }
        stopUsingItem();
        ItemStack actual = getMainHandItem();
        super.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack remainder = pack().insert(actual);
        if (!remainder.isEmpty()) {
            spawnAtLocation(remainder);
        }
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.MAINHAND && hasActiveAttack() && stack != getMainHandItem()) {
            // Preserve the displaced physical item before commands or another mod install a new one.
            // No reference to that item is retained by an attack across ticks.
            stopAttack();
            holsterWeapon();
            handIsPresentation = false;
        }
        super.setItemSlot(slot, stack);
    }

    private void stopAttack() {
        WeaponAttack active = weaponAttack;
        if (active != null) {
            active.stop();
            endAttack(active);
        }
    }

    /** Lifecycle and control changes stop behavior and explicitly put the physical weapon away. */
    public void stopCombat() {
        if (!(level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            throw new IllegalStateException("resident weapon control belongs to the server thread");
        }
        endCombat();
    }

    @Override
    final void endCombat() {
        stopAttack();
        holsterWeapon();
    }

    @Override
    public ItemStack getProjectile(ItemStack weapon) {
        if (weaponDrawn() && weapon.getItem() instanceof ProjectileWeaponItem projectile) {
            for (int slot = 0; slot < pack().getContainerSize(); slot++) {
                ItemStack candidate = pack().getItem(slot);
                if (!candidate.isEmpty() && supports(projectile, weapon, candidate)) {
                    return candidate;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void leaveColony() {
        endCombat();
        WeaponHands.super.leaveColony();
    }

    /** The kind registered under this entity's own type, so an add-on's type can have its own; otherwise a person. */
    @Override
    public ResidentKind kind() {
        return ResidentKinds.of(BuiltInRegistries.ENTITY_TYPE.getKey(getType())).orElseGet(PersonBody::person);
    }

    public Optional<ResourceKey<ResidentLook>> lookId() {
        String written = entityData.get(DATA_LOOK);
        if (written.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(ResourceLocation.tryParse(written))
            .map(id -> ResourceKey.create(ResidentLooks.REGISTRY, id));
    }

    public void setLookId(ResourceKey<ResidentLook> look) {
        entityData.set(DATA_LOOK, look.location().toString());
    }

    // The colony's look pool chooses once, when the resident has none; after that the look is the resident's own.
    private void pinLook(ServerLevel level) {
        if (lookId().isPresent()) {
            return;
        }
        Predicate<ResourceLocation> allowed = colonyId()
            .flatMap(id -> Colonies.of(level.getServer(), id))
            .map(LookPool::of)
            .<Predicate<ResourceLocation>>map(pool -> pool::allows)
            .orElse(LookPool.UNTOUCHED::allows);
        ResidentLooks.draw(level.registryAccess(), getUUID(), allowed)
            .ifPresent(key -> entityData.set(DATA_LOOK, key.location().toString()));
    }

    // Likewise the name: drawn from the colony's name pool once, then kept, whatever the pool becomes.
    private void pinName(ServerLevel level) {
        if (!entityData.get(DATA_GIVEN).isEmpty()) {
            return;
        }
        Optional<Colony> colony = colonyId().flatMap(id -> Colonies.of(level.getServer(), id));
        if (colony.isEmpty()) {
            return;
        }
        ResidentNames.draw(ColonyNames.of(colony.get(), level.registryAccess()), getUUID())
            .ifPresent(drawn -> setNames(drawn.given(), drawn.surname()));
    }

    public String givenName() {
        return entityData.get(DATA_GIVEN);
    }

    public String surname() {
        return entityData.get(DATA_SURNAME);
    }

    public void setNames(String given, String surname) {
        entityData.set(DATA_GIVEN, given);
        entityData.set(DATA_SURNAME, surname);
    }

    private void leaveWithARazedColony(ServerLevel level) {
        if (colonyId().filter(id -> Colonies.razed(level.getServer(), id)).isEmpty()) {
            return;
        }
        endCombat();
        io.github.izakyl.folkways.core.colony.api.Equipment.release(this);
        io.github.izakyl.folkways.core.equipment.api.GearSlots.dropAccessories(this);
        pack().dropContents(this);
        leaveColony();
        discard();
    }

    @Override
    protected Component getTypeName() {
        String given = givenName();
        if (!given.isEmpty()) {
            return new ResidentNames.Drawn(given, surname()).asName();
        }
        return ResidentNames.of(level().registryAccess(), getUUID());
    }

    @Override
    public void load(CompoundTag tag) {
        endCombat();
        handIsPresentation = false;
        super.load(tag);
        // A saved real hand has no live attack after loading. Holster it before work resumes.
        holsterWeapon();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        // Save a drawn weapon in the native hand, outside the pack, without interrupting combat on autosave.
        // Only presentation copies are omitted; loading returns the real hand item to the pack.
        ItemStack shown = ItemStack.EMPTY;
        if (handIsPresentation) {
            shown = getMainHandItem();
            super.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        super.addAdditionalSaveData(tag);
        var savedTraits = new ListTag();
        traits().forEach(id -> savedTraits.add(StringTag.valueOf(id.toString())));
        tag.put("innate_traits", savedTraits);
        var savedFamily = new ListTag();
        family.forEach((id, relation) -> {
            var entry = new CompoundTag();
            entry.putUUID("resident", id);
            entry.putString("kind", relation.name());
            savedFamily.add(entry);
        });
        tag.put("family", savedFamily);
        if (handIsPresentation) {
            super.setItemSlot(EquipmentSlot.MAINHAND, shown);
        }
        String look = entityData.get(DATA_LOOK);
        if (!look.isEmpty()) {
            tag.putString(TAG_LOOK, look);
        }
        if (!givenName().isEmpty()) {
            tag.putString(TAG_GIVEN, givenName());
            tag.putString(TAG_SURNAME, surname());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        innateTraits = null;
        if (tag.contains("innate_traits")) {
            innateTraits = tag.getList("innate_traits", Tag.TAG_STRING).stream()
                .map(entry -> PlatformIds.parse(entry.getAsString())).toList();
        }
        traits();
        family.clear();
        for (var entry : tag.getList("family", Tag.TAG_COMPOUND)) {
            var relation = (CompoundTag) entry;
            if (relation.hasUUID("resident")) {
                for (Family kind : Family.values()) {
                    if (kind.name().equals(relation.getString("kind"))) {
                        family(relation.getUUID("resident"), kind);
                    }
                }
            }
        }
        entityData.set(DATA_LOOK, tag.getString(TAG_LOOK));
        setNames(tag.getString(TAG_GIVEN), tag.getString(TAG_SURNAME));
        refreshEffects();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    public void die(DamageSource cause) {
        if (dead || isRemoved()) {
            super.die(cause);
            return;
        }
        // Looked for while the body still stands.
        Runnable mourned = LivingContent.witnesses(this);
        super.die(cause);
        // A mod may cancel the death and leave the resident downed.
        if (!dead) {
            return;
        }
        mourned.run();
        if (level() instanceof ServerLevel serverLevel) {
            if (ambient != null) {
                interruptScene.run();
                ambient.died(this, cause);
            }
            // The obituary reaches only who carries the colony's book; the log keeps how and where for the rest.
            LOGGER.info("resident died id={} cause={} at={}, {}, {} in={}", getUUID(), cause.getMsgId(),
                blockPosition().getX(), blockPosition().getY(), blockPosition().getZ(),
                serverLevel.getBlockState(blockPosition()).getBlock().builtInRegistryHolder().key().location());
            ResidentObituary.announce(serverLevel, this);
        }
    }

    @Override
    final void dropInventory() {
        io.github.izakyl.folkways.core.equipment.api.GearSlots.dropAccessories(this);
        pack().dropContents(this);
        ItemStack stray = getMainHandItem();
        if (!handIsPresentation && !stray.isEmpty()) {
            super.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            spawnAtLocation(stray);
        }
    }
}
