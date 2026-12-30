package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Placement;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Drops everything to fight whatever comes close, or to run from it without a weapon to fight with. */
final class AmbientDefence extends Goal {

    private static final double NOTICE = 10;
    private static final double LEASH = 20;
    private static final double RUSH = 1.2;

    private final ResidentEntity resident;
    private final Worker fighter;
    private Mob foe;
    private WeaponAttack attack;
    private Vec3 post;
    private boolean fighting;

    AmbientDefence(ResidentEntity resident) {
        this.resident = resident;
        this.fighter = new Fighter(resident);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if ((resident.tickCount + resident.getId()) % 10 != 0) {
            return false;
        }
        foe = resident.getLastHurtByMob() instanceof Mob attacker && worthFighting(attacker) ? attacker
            : resident.level().getEntitiesOfClass(Mob.class, resident.getBoundingBox().inflate(NOTICE, 4, NOTICE),
                mob -> worthFighting(mob) && resident.hasLineOfSight(mob)).stream()
                .min(Comparator.comparingDouble(resident::distanceToSqr)).orElse(null);
        return foe != null;
    }

    private boolean worthFighting(Mob mob) {
        return mob.isAlive() && Combatant.get().hostile(mob, resident);
    }

    @Override
    public boolean canContinueToUse() {
        return worthFighting(foe) && foe.position().closerThan(post, LEASH);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        post = resident.position();
        fighting = true;
        if (resident.isSleeping()) {
            resident.stopSleeping();
        }
        resident.setDoing(Doing.open(PatrolContent.FIGHTING));
    }

    @Override
    public void tick() {
        WeaponAttack last = attack;
        attack = Combatant.get().select(fighter, foe, attack);
        if (attack == null) {
            run();
            return;
        }
        if (attack != last) {
            attack.leasedBy(() -> fighting);
        }
        resident.getLookControl().setLookAt(foe);
        if (resident.distanceTo(foe) > Combatant.get().range(fighter, foe) * 0.8 || !resident.hasLineOfSight(foe)) {
            if (resident.getNavigation().isDone() || resident.tickCount % 10 == 0) {
                resident.getNavigation().moveTo(foe, RUSH);
            }
        } else {
            resident.getNavigation().stop();
        }
        if (attack.state() == WeaponAttack.State.READY) {
            attack.fire(foe);
        }
        attack.tick();
    }

    private void run() {
        if (resident.getNavigation().isDone()) {
            Vec3 away = DefaultRandomPos.getPosAway(resident, 12, 4, foe.position());
            if (away != null) {
                resident.getNavigation().moveTo(away.x, away.y, away.z, RUSH);
            }
        }
    }

    @Override
    public void stop() {
        fighting = false;
        foe = null;
        if (attack != null) {
            attack.stop();
            attack = null;
        }
        resident.stopCombat();
        resident.getNavigation().stop();
        resident.clearDoing();
    }

    private record Fighter(ResidentEntity body) implements Worker {

        @Override
        public Resident resident() {
            return body.resident();
        }

        @Override
        public Container pack() {
            return body.pack();
        }

        @Override
        public List<Store> within() {
            return List.of();
        }

        @Override
        public ItemStack held(ToolNeed need) {
            return ItemStack.EMPTY;
        }

        @Override
        public void spill(ItemStack stack) {
        }

        @Override
        public Effects effects() {
            return body.effects();
        }

        @Override
        public List<Node> route() {
            return List.of();
        }

        @Override
        public Placement placement() {
            return Placement.NOWHERE;
        }
    }
}
