package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Pack;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.vanilla.person.walk.Walking;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraftforge.common.ForgeMod;

public final class ResidentEntity extends PathfinderMob implements Body {
    private final Hauling hauling = new Hauling();
    private boolean showingTool;
    @Nullable
    private BlockPos bed;

    public ResidentEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        Walking.INSTANCE.fit(this);
    }

    @Override
    public PathfinderMob mob() {
        return this;
    }

    @Override
    public ResidentKind kind() {
        return PersonBody.person();
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level() instanceof ServerLevel server) {
            colonyId().flatMap(id -> Colonies.of(server.getServer(), id))
                .ifPresent(home -> home.entered(this));
            refreshEffects();
        }
    }

    @Override
    public void setLevelCallback(EntityInLevelCallback callback) {
        super.setLevelCallback(new EntityInLevelCallback() {
            private boolean removed;

            @Override
            public void onMove() {
                callback.onMove();
            }

            @Override
            public void onRemove(RemovalReason reason) {
                // Tracking may stop before the actual removal. Only this callback knows why it left.
                callback.onRemove(reason);
                if (!removed && level() instanceof ServerLevel server) {
                    removed = true;
                    colonyId().flatMap(id -> Colonies.of(server.getServer(), id))
                        .ifPresent(home -> home.removed(getUUID(), reason));
                }
            }
        });
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.MOVEMENT_SPEED, 0.28)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(ForgeMod.BLOCK_REACH.get(), 4.5)
            .add(Attributes.ATTACK_DAMAGE, 1.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    boolean join(Colony colony, @Nullable BlockPos bed) {
        if (colony.hold(PersonBody.ID, Claimed.Entity.of(this)).isEmpty()) {
            return false;
        }
        this.bed = bed;
        return true;
    }

    @Override
    public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    @Override
    public void presentHeldItem(ItemStack copy) {
        // A delivery may already occupy this hand with real goods.
        if (showingTool || getMainHandItem().isEmpty()) {
            showingTool = !copy.isEmpty();
            super.setItemSlot(EquipmentSlot.MAINHAND, copy);
        }
    }

    @Override
    public void clearHandPresentation() {
        if (showingTool) {
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.MAINHAND) {
            showingTool = false;
        }
        super.setItemSlot(slot, stack);
    }

    @Override
    protected void customServerAiStep() {
        if (tickCount % 5 == 0 && !showingTool && doing().isEmpty() && level() instanceof ServerLevel server) {
            colonyId().flatMap(Colonies.get(server)::find).ifPresent(home -> hauling.tick(server, home, this));
        }
    }

    @Override
    public void die(DamageSource cause) {
        clearHandPresentation();
        super.die(cause);
        if (dead && bed != null && level() instanceof ServerLevel server) {
            colonyId().flatMap(Colonies.get(server)::find)
                .filter(home -> getUUID().equals(home.resident(bed)))
                .ifPresent(home -> home.house(bed, null));
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource cause, int looting, boolean hitByPlayer) {
        super.dropCustomDeathLoot(cause, looting, hitByPlayer);
        Pack pack = pack();
        // Storage items carry their nested slots with them.
        for (int slot = 0; slot < pack.ownCells(); slot++) {
            if (!pack.getItem(slot).isEmpty()) {
                spawnAtLocation(pack.removeItemNoUpdate(slot));
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag raw) {
        if (showingTool) {
            ItemStack shown = getMainHandItem();
            super.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            try {
                super.addAdditionalSaveData(raw);
            } finally {
                super.setItemSlot(EquipmentSlot.MAINHAND, shown);
            }
        } else {
            super.addAdditionalSaveData(raw);
        }
        if (bed != null) {
            raw.putLong("Bed", bed.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag raw) {
        super.readAdditionalSaveData(raw);
        bed = raw.contains("Bed") ? BlockPos.of(raw.getLong("Bed")) : null;
    }
}
