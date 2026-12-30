package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.world.api.Reach;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;

/** Minecraft callback signatures and loader-specific equipment rules for residents. */
abstract class ResidentPlatform extends PathfinderMob {
    ResidentPlatform(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        ResidentEntity.defineFields(builder::define);
    }

    static AttributeSupplier.Builder withReach(AttributeSupplier.Builder attributes) {
        return attributes.add(Attributes.BLOCK_INTERACTION_RANGE, Reach.PLAYER_BLOCK_REACH);
    }

    static boolean hauling(ResidentEntity resident) {
        return false;
    }

    static boolean supports(ProjectileWeaponItem projectile, ItemStack weapon, ItemStack candidate) {
        return projectile.getAllSupportedProjectiles(weapon).test(candidate);
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    abstract void enteredLevel();

    abstract void endCombat();

    abstract void dropInventory();

    /** Whether an add-on gave this resident its life; such a one is never saved and leaves nothing behind. */
    abstract boolean isAmbient();

    // Changing dimension copies the entity through its saved form, and an ambient resident has none.
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return !isAmbient() && super.canUsePortal(allowPassengers);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        enteredLevel();
    }

    @Override
    public void onRemovedFromLevel() {
        endCombat();
        super.onRemovedFromLevel();
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        endCombat();
        if (isAmbient()) {
            return;
        }
        super.dropCustomDeathLoot(level, source, recentlyHit);
        dropInventory();
    }
}
