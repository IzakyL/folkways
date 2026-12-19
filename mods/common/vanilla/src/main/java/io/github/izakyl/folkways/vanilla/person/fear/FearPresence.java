package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.combat.api.Panic;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.vanilla.combat.Threats;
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

    static final ResourceLocation FLEE = PlatformIds.of("folkways_vanilla", "flee");

    private static final int SIGHT_INTERVAL = 10;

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
        DamageSource hurt = body.getLastDamageSource();
        double flee = body instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity person
            ? person.traitWeight("flee") : 1;
        Mob pursuer =
            body.getLastHurtByMob() instanceof Mob mob
            && mob.getTarget() == body
            && Threats.hostile(mob, body)
            && body.distanceToSqr(mob) <= 16 * 16 * flee * flee
            ? mob
            : null;
        boolean danger =
            pursuer != null
            || hurt != null && (hurt.is(Panic.CAUSES) || hurt.is(DamageTypeTags.IS_FIRE));
        Escape escape = escapes.get(body);
        long now = body.level().getGameTime();
        boolean failed =
            Bodies.of(body)
            .flatMap(resident -> resident.balk())
            .filter(
            balk ->
                escape != null
                    && balk.at() > escape.started()
                    && balk.doing()
                    .toward()
                    .orElse(balk.doing().what())
                    .equals(FearContent.FLEEING))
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
        if (!danger) {
            sightChecked.remove(body);
            return Optional.empty();
        }
        Entity from = pursuer != null ? pursuer : hurt == null ? null : hurt.getEntity();
        if (from != null) {
            // Urges are polled every tick. Only recheck the relevant attacker when an escape needs planning.
            Long checked = sightChecked.get(body);
            if (checked != null && now - checked < SIGHT_INTERVAL) {
                return Optional.empty();
            }
            sightChecked.put(body, now);
            if (!body.hasLineOfSight(from)) {
                return Optional.empty();
            }
        }
        Optional<BlockPos> to = Fleeing.awayFrom(body, Optional.ofNullable(from).map(Entity::position), colony, view);
        to.ifPresent(point -> escapes.put(body, new Escape(point, now)));
        return to;
    }
}
