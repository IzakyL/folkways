package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

final class PodSeating implements Seating.Adapter {
    @Override
    public boolean seats(Entity seat) {
        return seat instanceof DropPodEntity pod && pod.kind() == PodBlock.Kind.CREW;
    }

    @Override
    public Set<WorldPos> footings(ServerLevel level, Entity seat, int index, Mob body) {
        DropPodEntity pod = (DropPodEntity) seat;
        if (index != 0 || !pod.docked() || pod.anchor().isEmpty()) return Set.of();
        WorldPos anchor = pod.anchor().get();
        if (!anchor.in(level)) return Set.of();
        return Reach.workableCells(level, anchor.block(level)).stream().map(cell -> WorldPos.of(level, cell))
            .filter(cell -> WorldSpaces.world(level, cell)
                .filter(at -> at.distanceToSqr(pod.position()) < LauncherVehicles.BOARDING_SQR).isPresent())
            .collect(Collectors.toSet());
    }

    @Override
    public boolean in(Entity seat, int index, Mob body) {
        return index == 0 && seat.getFirstPassenger() == body;
    }

    @Override
    public boolean sit(Entity seat, int index, Mob body) {
        return index == 0 && Bodies.of(body).filter(resident ->
            new LauncherVehicles().board(seat, resident).accepted()).isPresent();
    }

    @Override
    public boolean temporary(Entity seat, int index, Mob body) {
        return false;
    }
}
