package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Scope;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.trait.Traits;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

final class Relationships {
    enum Interaction { CHITCHAT, DEEP_TALK, SLIGHT }

    static Residents.Relationship read(LivingPresence living, ServerLevel level, UUID first, UUID second) {
        long now = level.getGameTime();
        var memories = living.mood(first).about(second, now);
        int opinion = memories.stream().mapToInt(memory -> memory.opinion(now)).sum();
        var reasons = new ArrayList<Residents.Reason>();
        memories.stream().filter(memory -> memory.opinion(now) != 0)
            .collect(java.util.stream.Collectors.groupingBy(Mood.Memory::kind,
                java.util.stream.Collectors.summingInt(memory -> memory.opinion(now))))
            .forEach((kind, amount) -> reasons.add(new Residents.Reason(kind.id, amount)));
        String housing = living.sharedRoom(level, first, second);
        int room = housing.equals("cramped") ? -8 : housing.equals("goodRoom") ? 6 : 0;
        if (room != 0) {
            reasons.add(new Residents.Reason(housing, room));
        }
        opinion += room;
        String family = "";
        if (level.getEntity(first) instanceof ResidentEntity person) {
            var relation = person.family().get(second);
            if (relation != null) {
                family = relation.name().toLowerCase(java.util.Locale.ROOT);
                opinion += 25;
                reasons.add(new Residents.Reason(family, 25));
            }
        }
        opinion = net.minecraft.util.Mth.clamp(opinion, -100, 100);
        boolean sustained = memories.stream().filter(memory -> now - memory.start() >= Mood.DAY)
            .mapToInt(memory -> memory.opinion(now)).sum() + room + (family.isEmpty() ? 0 : 25) >= 60;
        String label = opinion >= 60 && sustained ? "companion" : opinion >= 20 ? "friend"
            : opinion <= -20 ? "rival" : "neutral";
        reasons.sort(Comparator.comparingInt((Residents.Reason reason) -> Math.abs(reason.amount())).reversed()
            .thenComparing(Residents.Reason::key));
        var experiences = memories.stream().map(memory ->
            new Residents.SocialMemory(memory.kind().id, memory.amount(), Math.max(0, now - memory.start()))).toList();
        return new Residents.Relationship(second, opinion, label, family, housing, reasons, experiences);
    }

    static Interaction choose(LivingPresence living, ServerLevel level, ResidentEntity first, ResidentEntity second) {
        int opinion = living.relationship(level, first.id(), second.id()).opinion();
        double affinity = net.minecraft.util.Mth.clamp(Traits.compatibility(level.registryAccess(), first.id(), first.traits(),
            second.id(), second.traits()) + opinion, -100, 100);
        double chat = 5;
        double deep = Math.max(0.5, 2 + affinity / 20) * first.traitWeight("deep_talk");
        double slight = Math.max(0.25, 1 - affinity / 25) * first.traitWeight("slight");
        double roll = level.random.nextDouble() * (chat + deep + slight);
        return roll < chat ? Interaction.CHITCHAT : roll < chat + deep ? Interaction.DEEP_TALK : Interaction.SLIGHT;
    }

    static void interact(LivingPresence living, ServerLevel level, UUID first, UUID second, Interaction kind) {
        long now = level.getGameTime();
        Mood a = living.assignMood(first);
        Mood b = living.assignMood(second);
        switch (kind) {
            case CHITCHAT -> {
                a.remember(Mood.Kind.CHITCHAT, second, 5, now);
                b.remember(Mood.Kind.CHITCHAT, first, 5, now);
            }
            case DEEP_TALK -> {
                a.remember(Mood.Kind.DEEP_TALK, second, 12, now);
                b.remember(Mood.Kind.DEEP_TALK, first, 12, now);
            }
            case SLIGHT -> {
                boolean argument = living.relationship(level, second, first).opinion() <= -20;
                a.remember(Mood.Kind.SLIGHT, second, -8, now);
                b.remember(Mood.Kind.SLIGHT, first, -20, now);
                if (argument) {
                    a.remember(Mood.Kind.ARGUMENT, second, -5, now);
                    b.remember(Mood.Kind.ARGUMENT, first, -5, now);
                }
            }
        }
        living.changed();
    }

    static List<Effects.Part> parts(LivingPresence living, ServerLevel level, ResidentEntity person) {
        var trade = person.activeTrade();
        if (trade.isEmpty()) {
            return List.of();
        }
        boolean friend = false, rival = false, mentor = false;
        for (ResidentEntity peer : level.getEntitiesOfClass(ResidentEntity.class, person.getBoundingBox().inflate(6),
                other -> other != person && other.isAlive() && other.colonyId().equals(person.colonyId())
                    && other.activeTrade().equals(trade))) {
            int opinion = living.relationship(level, person.id(), peer.id()).opinion();
            if (person.activeWork().equals(peer.activeWork())) {
                friend |= opinion >= 20;
                rival |= opinion <= -20;
            }
            mentor |= person.perks().level(trade.get()) <= 2 && peer.perks().level(trade.get()) >= 5;
        }
        List<Effects.Part> parts = new ArrayList<>();
        if (friend) {
            parts.add(new Effects.Part("social/friend", new Modifier.Multiply(Stats.WORK_SPEED, 1.03, Scope.trade(trade.get()))));
        }
        if (rival) {
            parts.add(new Effects.Part("social/rival", new Modifier.Multiply(Stats.WORK_SPEED, 0.97, Scope.trade(trade.get()))));
        }
        if (mentor) {
            parts.add(new Effects.Part("social/mentor", new Modifier.Multiply(Stats.PROFICIENCY, 1.15, Scope.trade(trade.get()))));
        }
        return parts;
    }
}
