package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.vanilla.combat.SpottedTargets;
import io.github.izakyl.folkways.vanilla.combat.Threats;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

final class FearPresence {

    static final ResourceLocation FLEE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "flee");

    private static final int SIGHT_INTERVAL = 10;
    private static final int DANGER_RANGE = 16;
    private static final int MAX_SCAN_RANGE = 32;

    private record Escape(BlockPos to, long started) {
    }

    // A fresh random search can return nothing and withdraw a running escape. Keep the point
    // until reached, failed or timed out; weak keys retain no unloaded bodies.
    private final Map<Mob, Escape> escapes = new WeakHashMap<>();

    private final Map<Mob, Long> sightChecked = new WeakHashMap<>();

    public List<Urge> urges(Colony colony, Worker who, ColonyView view) {
        Optional<BlockPos> away = away(colony, who, view);
        if (away.isEmpty()) {
            return List.of();
        }
        ServerLevel level = view.level();
        BlockPos to = away.get();
        return List.of(new Urge(FLEE, Urge.DIRE, true,
            () -> new FleeAction(level, who.resident().id(), to)));
    }

    private Optional<BlockPos> away(Colony colony, Worker who, ColonyView view) {
        Mob body = who.body();
        Escape escape = escapes.get(body);
        long now = body.level().getGameTime();
        boolean failed = escape != null && Bodies.of(body)
            .flatMap(resident -> resident.balk())
            .filter(balk -> balk.at() > escape.started()
                && balk.doing().toward().orElse(balk.doing().what()).equals(FearContent.FLEEING))
            .isPresent();
        if (!body.isAlive() || body.isRemoved() || body.isPassenger()) {
            escapes.remove(body);
            sightChecked.remove(body);
            return Optional.empty();
        }
        if (escape != null
            && now - escape.started() < 120
            && !failed
            && !Reach.standingAt(body.position(), escape.to())) {
            return Optional.of(escape.to());
        }
        escapes.remove(body);
        DamageSource hurt = body.getLastDamageSource();
        boolean panic = hurt != null && (hurt.is(DamageTypeTags.PANIC_CAUSES) || hurt.is(DamageTypeTags.IS_FIRE));
        Entity from = pursuer(body);
        if (from == null && panic) {
            from = hurt.getEntity();
        }
        // Fire can cause panic without any attacker to look at.
        boolean danger = from == null ? panic : seesAttacker(body, from, now);
        if (from == null) {
            sightChecked.remove(body);
        }
        if (!danger) {
            // Spread routine scans across ticks without delaying the response to damage.
            if (body.isSleeping() || (now + body.getId()) % SIGHT_INTERVAL != 0) {
                return Optional.empty();
            }
            from = visibleThreat(view.level(), body, from).orElse(null);
            if (from == null) {
                return Optional.empty();
            }
        }
        Optional<BlockPos> to = Fleeing.awayFrom(body, Optional.ofNullable(from).map(Entity::position), colony, view);
        to.ifPresent(point -> escapes.put(body, new Escape(point, now)));
        return to;
    }

    private boolean seesAttacker(Mob body, Entity attacker, long now) {
        Long checked = sightChecked.get(body);
        if (checked != null && now - checked < SIGHT_INTERVAL) {
            return false;
        }
        sightChecked.put(body, now);
        return body.hasLineOfSight(attacker);
    }

    private static double dangerRange(Mob body) {
        return DANGER_RANGE * (body instanceof ResidentEntity person ? person.traitWeight("flee") : 1);
    }

    private static Mob pursuer(Mob body) {
        if (!(body.getLastHurtByMob() instanceof Mob mob) || mob.getTarget() != body || !Threats.hostile(mob, body)) {
            return null;
        }
        double range = dangerRange(body);
        return body.distanceToSqr(mob) <= range * range ? mob : null;
    }

    // Personal sightings do not broadcast targets to patrols. Only raycast until the first visible threat.
    private static Optional<Mob> visibleThreat(ServerLevel level, Mob body, Entity alreadyChecked) {
        double range = Math.clamp(dangerRange(body), 0, MAX_SCAN_RANGE);
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(range),
            mob -> mob != alreadyChecked && body.distanceToSqr(mob) <= range * range && Threats.hostile(mob, body));
        if (nearby.isEmpty()) {
            return Optional.empty();
        }
        nearby.sort(Comparator.comparingDouble(body::distanceToSqr));
        return nearby.stream().filter(mob -> SpottedTargets.sees(body, mob)).findFirst();
    }
}
