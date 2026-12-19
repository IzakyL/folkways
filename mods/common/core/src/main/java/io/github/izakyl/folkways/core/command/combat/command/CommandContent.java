package io.github.izakyl.folkways.core.command.combat.command;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

public final class CommandContent {
    static final ResourceLocation ID = Commands.ORDERS;

    private CommandContent() {
    }

    public static void declare(Declaring declaring) {
        KitRules.supplyPolicy(
            ID,
            (colony, body) ->
                colony.service(ID, ResidentCommands.class)
                    .map(commands -> commands.current(body.id()).filter(commands::active).isEmpty())
                    .orElse(true));
        declaring.colony(
            ID,
            scope -> {
                ResidentCommands commands = new ResidentCommands(scope.colony(), scope.server());
                scope.share(commands);
                scope.urges((who, view) -> commands.urges(who));
                scope.tick(commands::tick);
                scope.closed(why -> commands.clear());
            });
    }

    static boolean causesPanic(DamageSource source) {
        return source.is(io.github.izakyl.folkways.core.combat.api.Panic.CAUSES);
    }

    static boolean defeated(Entity target) {
        // isAlive also becomes false for a healthy discarded, unloaded or transferred entity.
        return target instanceof Mob mob && mob.isDeadOrDying()
            || target.getRemovalReason() == Entity.RemovalReason.KILLED;
    }

    public static void left(ServerLevel level, Entity target) {
        if (target instanceof Mob || Vehicles.of(target).isPresent()) {
            Colonies.all(level.getServer()).forEach(colony ->
                colony.service(ID, ResidentCommands.class)
                    .ifPresent(commands -> commands.targetLeft(target.getUUID(), defeated(target))));
        }
        Bodies.of(target).ifPresent(body -> body.colonyId()
            .flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(colony -> colony.service(ID, ResidentCommands.class))
            .ifPresent(commands -> commands.release(body.id())));
    }
}
