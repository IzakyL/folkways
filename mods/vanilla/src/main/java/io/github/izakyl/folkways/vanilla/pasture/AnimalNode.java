package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.work.support.WorkerTopics;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.front.api.PastDay;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;

abstract class AnimalNode extends PenNode {

    AnimalNode(NodeSpec spec, Chore chore) {
        super(spec, chore);
    }

    AnimalNode(NodeSpec spec, UUID animal, PastDay made) {
        super(spec, animal, made);
    }

    final UUID animal() {
        return subject();
    }

    @Override
    public final Readiness readiness(ServerLevel level) {
        return Readiness.of(standing(level) != null);
    }

    @Override
    public final Outcome commit(ServerLevel level, Worker who) {
        Animal beast = standing(level);
        if (beast == null) return refuse(PastureRefusal.BEAST_GONE);
        Outcome outcome = counted(level, work(level, who, beast));
        if (this instanceof ShearNode && outcome instanceof Outcome.Done done) {
            WorkerTopics.items(level, who, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sheared"), spec().site().where(), done.made());
        }
        return outcome;
    }

    private Animal standing(ServerLevel level) {
        Entity found = level.getEntity(animal());
        return found instanceof Animal beast && beast.isAlive() && !beast.isRemoved() ? beast : null;
    }

    abstract Outcome work(ServerLevel level, Worker who, Animal beast);
}
