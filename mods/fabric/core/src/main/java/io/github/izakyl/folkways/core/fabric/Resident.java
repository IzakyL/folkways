package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.preview.Hauling;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class Resident extends PathfinderMob {
    private final Hauling hauling = new Hauling();

    public Resident(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20)
            .add(Attributes.MOVEMENT_SPEED, 0.28)
            .add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    static int recruit(ServerLevel level, Vec3 at) {
        var home = StockOrders.get(level).center();
        if (home == null || home.distSqr(BlockPos.containing(at)) > 64 * 64) {
            return 0;
        }
        Resident resident = new Resident(FolkwaysFabric.RESIDENT, level);
        resident.moveTo(at.x, at.y, at.z, 0, 0);
        return level.noCollision(resident) && level.addFreshEntity(resident) ? 1 : 0;
    }

    @Override
    protected void customServerAiStep() {
        if (tickCount % 5 == 0 && level() instanceof ServerLevel server) {
            hauling.tick(server, StockOrders.get(server), this);
        }
    }
}
