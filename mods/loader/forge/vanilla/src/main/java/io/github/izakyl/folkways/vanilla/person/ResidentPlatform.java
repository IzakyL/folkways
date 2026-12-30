package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.world.api.Reach;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeMod;

/** Minecraft callback signatures and loader-specific equipment rules for residents. */
abstract class ResidentPlatform extends PathfinderMob {
    ResidentPlatform(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        ResidentEntity.defineFields(entityData::define);
    }

    static AttributeSupplier.Builder withReach(AttributeSupplier.Builder attributes) {
        return attributes.add(ForgeMod.BLOCK_REACH.get(), Reach.PLAYER_BLOCK_REACH);
    }

    static boolean hauling(ResidentEntity resident) {
        return ForgeImmigration.hauling(resident);
    }

    static boolean supports(ProjectileWeaponItem projectile, ItemStack weapon, ItemStack candidate) {
        return projectile.getAllSupportedProjectiles().test(candidate);
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    abstract void enteredLevel();

    abstract void endCombat();

    abstract void dropInventory();

    /** Whether an add-on gave this resident its life; such a one is never saved and leaves nothing behind. */
    abstract boolean isAmbient();

    // Changing dimension copies the entity through its saved form, and an ambient resident has none.
    @Override
    public boolean canChangeDimensions() {
        return !isAmbient() && super.canChangeDimensions();
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        enteredLevel();
    }

    @Override
    public void onRemovedFromWorld() {
        endCombat();
        super.onRemovedFromWorld();
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        endCombat();
        if (isAmbient()) {
            return;
        }
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        dropInventory();
    }
}
