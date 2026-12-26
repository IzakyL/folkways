package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.combat.api.Panic;
import io.github.izakyl.folkways.core.combat.api.SpottedTargets.Spot;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.vanilla.combat.ThreatMap;
import io.github.izakyl.folkways.vanilla.combat.Threats;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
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
import net.minecraft.world.phys.Vec3;

final class FearPresence {

    static final ResourceLocation FLEE = PlatformIds.of("folkways_vanilla", "flee");

    private record Escape(BlockPos to, long started, boolean environmental) {
    }

    // A fresh random search can return nothing and withdraw a running escape. Keep the point
    // until reached, failed or timed out; weak keys retain no unloaded bodies.
    private final Map<Mob, Escape> escapes = new WeakHashMap<>();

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
            return Optional.empty();
        }
        if (escape != null
            && (escape.environmental() || !standsGround(colony, body))
            && now - escape.started() < 120
            && !failed
            && !Reach.standingAt(body.position(), escape.to())) {
            return Optional.of(escape.to());
        }
        escapes.remove(body);
        DamageSource hurt = body.getLastDamageSource();
        Entity attacker = hurt == null ? null : hurt.getEntity();
        boolean panic = hurt != null && (hurt.is(Panic.CAUSES) || hurt.is(DamageTypeTags.IS_FIRE));
        boolean environmental = panic && attacker == null;
        Optional<Vec3> from;
        if (panic || attacker instanceof Mob mob && Threats.hostile(mob, body)) {
            from = Optional.ofNullable(attacker).map(Entity::position);
        } else {
            if (body.isSleeping() || (now + body.getId()) % ThreatMap.LOOK_INTERVAL != 0) {
                return Optional.empty();
            }
            from = ThreatMap.of(colony).nearest(body, ThreatMap.dangerRange(body)).map(Spot::position);
            if (from.isEmpty()) {
                return Optional.empty();
            }
        }
        if (!environmental && standsGround(colony, body)) {
            return Optional.empty();
        }
        Optional<BlockPos> to = Fleeing.awayFrom(body, from, colony, view);
        to.ifPresent(point -> escapes.put(body, new Escape(point, now, environmental)));
        return to;
    }

    private static boolean standsGround(Colony colony, Mob body) {
        return PatrolContent.defender(colony, body.getUUID())
            || DefenseControl.of(colony).current(body.getUUID()).filter(DefenseControl.Order::guarding).isPresent();
    }
}
