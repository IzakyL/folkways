package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.combat.api.SpottedTargets.Spot;
import io.github.izakyl.folkways.vanilla.combat.SpottedTargets;
import io.github.izakyl.folkways.vanilla.combat.Threats;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

// BodyRunner owns the attack and its drawn weapon, including a weapon's continuing engagement.
final class StrikeNode implements Node {

    private final NodeSpec spec;
    private final UUID foe;
    private WeaponAttack attack;
    private boolean attempted;
    private boolean killed;
    private long advancedAt = Long.MIN_VALUE;
    private final BooleanSupplier authorized;
    private final boolean directTravel;

    StrikeNode(ServerLevel level, Mob foe, Stances stances) {
        this(level, foe, stances, () -> true, false);
    }

    StrikeNode(ServerLevel level, Mob foe, Stances stances, BooleanSupplier authorized, boolean directTravel) {
        this.authorized = authorized;
        this.directTravel = directTravel;
        this.foe = foe.getUUID();
        // The foe, and the cell it is struck at, as the site holds them: aboard the ship it stands on, if it does.
        WorkSite site = WorkSite.on(foe);
        Workload.Continuous attack = (world, worker) -> advance(world, worker);
        this.spec = NodeSpec.of(UUID.randomUUID(), PatrolContent.ID, site, stances, attack)
            .vocation(PatrolContent.trade())
            .doing(PatrolContent.FIGHTING)
            .focus(site.cell())
            .done();
    }

    @Override
    public Optional<ItemStack> heldPresentation(Worker worker) {
        return ResidentWeapons.presentation(worker, standing((ServerLevel) worker.body().level()));
    }

    @Override
    public boolean mountedWork() {
        return true;
    }

    @Override
    public boolean directTravel() {
        return directTravel;
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    @Override
    public Readiness readiness(ServerLevel level) {
        return Readiness.of(authorized.getAsBoolean() && (attempted || standing(level) != null));
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        if (killed) {
            return new Outcome.Done(List.of(), List.of(), Optional.of(new Xp(PatrolContent.trade(), 2)));
        }
        return Outcome.done();
    }

    private boolean advance(ServerLevel level, Worker who) {
        LivingEntity target = standing(level);
        if (!authorized.getAsBoolean() || !(target instanceof Mob mob) || !Threats.hostile(mob, who.body())) {
            return false;
        }
        advancedAt = level.getGameTime();
        WeaponAttack previous = attack;
        attack = ResidentWeapons.select(who, target, attack);
        if (attack == null) {
            return false;
        }
        if (previous != attack) {
            attack.leasedBy(() -> engaged(level));
        }
        if (!attempted || previous != attack) {
            attempted = true;
            if (!fire(level, who, target)) {
                return false;
            }
        }
        if (attack.continuousEngagement() && attack.state() == WeaponAttack.State.READY
            && !fire(level, who, target)) {
            return false;
        }
        attack.tick();
        killed = !target.isAlive();
        return !killed
            && (attack.continuousEngagement() && attack.state() == WeaponAttack.State.READY
            || attack.state() == WeaponAttack.State.FIRING
            || attack.state() == WeaponAttack.State.RELOADING);
    }

    private boolean fire(ServerLevel level, Worker who, LivingEntity target) {
        var colony = Bodies.colonyOf(who.body()).flatMap(id -> Colonies.of(level.getServer(), id));
        if (colony.filter(owner -> !ResidentWeapons.planned(owner, who, target)).isPresent()) {
            return false;
        }
        if (ResidentWeapons.indirect(who, target) || ResidentWeapons.longRange(who, target)) {
            Optional<SpottedTargets> spots = colony.map(SpottedTargets::of);
            Optional<Spot> spot = spots.flatMap(shared -> shared.get(who.body(), foe));
            if (spot.isEmpty() || !attack.spottedTarget(target, spot.get().position(),
                () -> authorized.getAsBoolean() && spots.get().resolve(spot.get(), who.body()).isPresent())) {
                return false;
            }
        }
        return attack.fire(target);
    }

    @Override
    public void released(ServerLevel level, Worker who, Ending how) {
        if (attack != null) {
            attack.stop();
            ResidentWeapons.holster(who);
        }
    }

    // Labor runs after the entity tick, so the lease spans the one tick between two advances.
    private boolean engaged(ServerLevel level) {
        return level.getGameTime() - advancedAt <= 1 && authorized.getAsBoolean();
    }

    private LivingEntity standing(ServerLevel level) {
        Entity found = level.getEntity(foe);
        return found instanceof LivingEntity living && living.isAlive() && !living.isRemoved() ? living : null;
    }
}
