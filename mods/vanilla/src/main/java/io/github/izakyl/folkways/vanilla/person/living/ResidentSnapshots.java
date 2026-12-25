package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.resources.ResourceKey;
import java.util.List;
import net.minecraft.network.chat.Component;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

final class ResidentSnapshots implements Residents.Source {

    @Override
    public Optional<Residents.Snapshot> snapshot(ServerLevel level, Colony colony, UUID resident) {
        if (colony.residents().stream().noneMatch(entry -> entry.id().equals(resident))) {
            return Optional.empty();
        }
        var entity = level.getEntity(resident);
        var living = colony.service(LivingContent.ID, LivingPresence.class).orElse(null);
        if (entity == null || living == null) {
            return Optional.empty();
        }
        return Bodies.of(entity).map(body -> {
            Mood mood = living.mood(resident);
            var trades = Vocations.ids().stream()
                .filter(id -> Vocations.of(id).flatMap(body.licences()::trade).isPresent())
                .sorted().map(id -> new Residents.Trade(id, body.perks().level(id))).toList();
            var reasons = mood.situations.stream()
                .filter(part -> part.amount() != 0)
                .map(part -> new Residents.Reason(part.id(), part.amount())).toList();
            var events = mood.experiences.stream().filter(part -> part.amount() != 0)
                .map(part -> new Residents.Event(part.id(), part.amount(),
                    Math.max(0, level.getGameTime() - mood.sinceId(part.id())),
                    part.id().equals("rested") && !mood.groupOf(part.id()).isEmpty()
                        ? Optional.of(Component.translatable("folkways.housing." + mood.groupOf(part.id())))
                        : Optional.empty())).toList();
            var effects = body.effects();
            return new Residents.Snapshot(resident, entity.getDisplayName(), trades, mood.value, reasons, events,
                body.doing().map(doing -> doing.toward().orElse(doing.what())),
                EffectLines.statComponents(effects, List.of(Stats.WORK_SPEED)),
                EffectLines.statComponents(effects, List.of(Stats.REST_RATE)),
                living.roomAt(level, entity.blockPosition()).map(HousingRooms.Room::title),
                living.bedroom(level.getServer(), resident).map(HousingRooms.Room::title),
                Fields.value(level, Fields.SAFETY, entity.blockPosition()), living.lastWork(resident), body.innateTraitIds(), living.relationships(level, resident),
                entity instanceof ResidentEntity person ? person.lookId().map(ResourceKey::location) : Optional.empty());
        });
    }
}
