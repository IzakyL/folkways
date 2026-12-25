package io.github.izakyl.folkways.core.shell.golems.resident;

import com.mojang.datafixers.util.Pair;
import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import dev.xkmc.modulargolems.content.item.equipments.IGolemEquipmentItem;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.combat.weapon.api.NativeProjectiles;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.shell.api.GolemKindIds;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;

/** A golem as a resident. It is made anew for every question, so what it must remember is kept in {@link GolemHands}. */
final class GolemBody implements WeaponHands {

    private final AbstractGolemEntity<?, ?> golem;
    private final ResidentKind kind;

    private GolemBody(AbstractGolemEntity<?, ?> golem, ResidentKind kind) {
        this.golem = golem;
        this.kind = kind;
    }

    static Optional<Body> of(AbstractGolemEntity<?, ?> golem, ResidentKind kind) {
        return Optional.of(new GolemBody(golem, kind));
    }

    @Override
    public Mob mob() {
        return golem;
    }

    @Override
    public ResidentKind kind() {
        return kind;
    }

    @Override
    public void enrolled() {
        GolemAi.takeOver(golem);
        refreshEffects();
    }

    @Override
    public void leaveColony() {
        settle();
        WeaponHands.super.leaveColony();
    }

    @Override
    public void dismissed() {
        GolemAi.release(golem);
        Bodies.shed(this);
    }

    boolean endorsableBy(Player player) {
        UUID owner = golem.getOwnerUUID();
        return owner != null && owner.equals(player.getUUID());
    }

    // ---------------------------------------------------------------- the hand

    /** Leaves the hand as the golem's own: no attack, no drawn weapon, no picture of a tool. */
    void settle() {
        holsterWeapon();
        show(ItemStack.EMPTY);
    }

    // Only clients see the tool a golem works with: a copy in the hand itself would hide the golem's own item, and
    // could be saved, dropped or taken as if it were real.
    @Override
    public void presentHeldItem(ItemStack copy) {
        if (!hasActiveAttack()) {
            holsterWeapon();
            show(copy);
        }
    }

    @Override
    public void clearHandPresentation() {
        if (!hasActiveAttack()) {
            settle();
        }
    }

    private void show(ItemStack picture) {
        if (!(golem.level() instanceof ServerLevel level) || ItemStack.matches(GolemHands.shown(golem), picture)) {
            return;
        }
        GolemHands.of(golem).show(picture);
        level.getChunkSource().broadcast(golem, inHand(picture.isEmpty() ? golem.getMainHandItem() : picture));
    }

    /** What tells a client that the golem's main hand holds this. */
    ClientboundSetEquipmentPacket inHand(ItemStack stack) {
        return new ClientboundSetEquipmentPacket(golem.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, stack.copy())));
    }

    @Override
    public boolean weaponDrawn() {
        return GolemHands.drawn(golem);
    }

    @Override
    public boolean hasActiveAttack() {
        return GolemHands.attack(golem) != null;
    }

    @Override
    public boolean isActiveAttack(WeaponAttack attack) {
        return GolemHands.attack(golem) == attack;
    }

    @Override
    public void beginAttack(WeaponAttack attack) {
        if (hasActiveAttack() || !onServerThread()) {
            throw new IllegalStateException("golem already attacking or outside the server thread");
        }
        GolemHands.of(golem).engage(Objects.requireNonNull(attack));
    }

    @Override
    public void endAttack(WeaponAttack attack) {
        if (isActiveAttack(attack)) {
            GolemHands.of(golem).engage(null);
        }
    }

    @Override
    public boolean drawWeapon(int packSlot) {
        if (!onServerThread() || weaponDrawn() || hasActiveAttack()
            || packSlot < 0 || packSlot >= pack().getContainerSize() || pack().getItem(packSlot).isEmpty()) {
            return false;
        }
        show(ItemStack.EMPTY);
        GolemHands.of(golem).draw(golem.getMainHandItem());
        golem.setItemSlot(EquipmentSlot.MAINHAND, pack().removeItemNoUpdate(packSlot));
        return true;
    }

    /** Whatever the hand now holds goes to the pack, as an owner may have swapped the weapon in the golem's menu. */
    @Override
    public void holsterWeapon() {
        if (!(golem.level() instanceof ServerLevel)) {
            return;
        }
        WeaponAttack active = GolemHands.attack(golem);
        if (active != null) {
            active.stop();
            endAttack(active);
        }
        if (!weaponDrawn()) {
            return;
        }
        golem.stopUsingItem();
        ItemStack actual = golem.getMainHandItem();
        golem.setItemSlot(EquipmentSlot.MAINHAND, GolemHands.of(golem).putAway());
        ItemStack rest = pack().insert(actual);
        if (!rest.isEmpty()) {
            golem.spawnAtLocation(rest);
        }
    }

    private boolean onServerThread() {
        return golem.level() instanceof ServerLevel level && level.getServer().isSameThread();
    }

    // ---------------------------------------------------------------- what it fights with

    /** A humanoid golem holds what people hold; a metal golem only what is made for it, and a dog golem nothing. */
    @Override
    public boolean wields(ItemStack weapon) {
        if (weapon.getItem() instanceof IGolemEquipmentItem made) {
            return made.isFor(golem.getType()) && made.getSlot() == EquipmentSlot.MAINHAND;
        }
        return kind.id().equals(GolemKindIds.HUMANOID);
    }

    @Override
    public boolean mansWeapons() {
        return kind.id().equals(GolemKindIds.HUMANOID);
    }

    @Override
    public boolean fightsBarehanded() {
        return !kind.id().equals(GolemKindIds.HUMANOID);
    }

    // What the golem holds of its own is part of it, and does not keep it from striking.
    @Override
    public boolean handsFree() {
        return !weaponDrawn();
    }

    @Override
    public boolean armedByProfile() {
        return false;
    }

    // The golem's own attack already wears the weapon.
    @Override
    public void strike(LivingEntity target) {
        golem.doHurtTarget(target);
    }

    /** The pack's rounds for a drawn weapon; the arrows in the golem's own slots stay its own. */
    ItemStack projectile(ItemStack weapon) {
        if (weapon.getItem() instanceof ProjectileWeaponItem projectile) {
            for (int slot = 0; slot < pack().getContainerSize(); slot++) {
                ItemStack candidate = pack().getItem(slot);
                if (!candidate.isEmpty() && NativeProjectiles.accepts(projectile, weapon, candidate)) {
                    return candidate;
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
