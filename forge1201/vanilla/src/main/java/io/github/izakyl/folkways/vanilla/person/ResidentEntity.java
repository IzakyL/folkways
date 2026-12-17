package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.UUID;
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
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;

public final class ResidentEntity extends PathfinderMob {
    private final Hauling hauling = new Hauling();
    @Nullable
    private UUID colony;
    @Nullable
    private BlockPos bed;

    public ResidentEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.MOVEMENT_SPEED, 0.28)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(Attributes.ATTACK_DAMAGE, 1.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    void join(Colony colony, @Nullable BlockPos bed) {
        this.colony = colony.id();
        this.bed = bed;
    }

    @Override
    protected void customServerAiStep() {
        if (colony != null && tickCount % 5 == 0 && level() instanceof ServerLevel server) {
            Colonies.get(server).find(colony).ifPresent(home -> hauling.tick(server, home, this));
        }
    }

    @Override
    public void die(DamageSource cause) {
        super.die(cause);
        if (dead && bed != null && colony != null && level() instanceof ServerLevel server) {
            Colonies.get(server).find(colony)
                .filter(home -> getUUID().equals(home.resident(bed)))
                .ifPresent(home -> home.house(bed, null));
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag raw) {
        super.addAdditionalSaveData(raw);
        if (colony != null) {
            raw.putUUID("Colony", colony);
        }
        if (bed != null) {
            raw.putLong("Bed", bed.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag raw) {
        super.readAdditionalSaveData(raw);
        colony = raw.hasUUID("Colony") ? raw.getUUID("Colony") : null;
        bed = raw.contains("Bed") ? BlockPos.of(raw.getLong("Bed")) : null;
    }
}
