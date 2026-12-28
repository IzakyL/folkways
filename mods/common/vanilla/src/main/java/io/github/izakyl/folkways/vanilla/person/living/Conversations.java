package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

final class Conversations {
    // The conversation and its longer cooldown never enter saved colony state.
    private record Turn(UUID partner, long until, long cooldown) { }

    private final Colony colony;
    private final LivingPresence living;
    private final Map<UUID, Turn> turns = new HashMap<>();

    Conversations(Colony colony, LivingPresence living) {
        this.colony = colony;
        this.living = living;
    }

    private static boolean awake(ResidentEntity person) {
        return person.isAlive() && !person.isSleeping() && (person.getLastHurtByMob() == null
            || person.tickCount - person.getLastHurtByMobTimestamp() >= 200);
    }

    private boolean available(ResidentEntity person, long now) {
        Turn turn = turns.get(person.id());
        return awake(person) && (turn == null || now >= turn.cooldown());
    }

    void check(ColonyView view, ResidentEntity person) {
        ServerLevel level = view.level();
        long now = level.getGameTime();
        // One roll per ten ticks: an ordinary available resident tries about once per minute.
        if (!available(person, now) || level.random.nextDouble() >= 0.0075 * person.traitWeight("chat")) {
            return;
        }
        view.residents().stream()
            .filter(resident -> !resident.id().equals(person.id()))
            .map(resident -> level.getEntity(resident.id()))
            .filter(entity -> entity instanceof ResidentEntity)
            .map(entity -> (ResidentEntity) entity)
            .filter(peer -> LivingContent.looksAfter(peer.kind()))
            .filter(peer -> available(peer, now) && peer.distanceToSqr(person) <= 36 && person.hasLineOfSight(peer))
            .min(Comparator.comparingDouble(peer -> peer.distanceToSqr(person)
                / (living.sharedRoom(level, person.id(), peer.id()).isEmpty() ? 1 : 2)))
            .ifPresent(peer -> start(view, person, peer, now));
    }

    private void start(ColonyView view, ResidentEntity person, ResidentEntity peer, long now) {
        ServerLevel level = view.level();
        long until = now + 400;
        turns.put(person.id(), new Turn(peer.id(), until, now + 1200 + level.random.nextInt(1201)));
        turns.put(peer.id(), new Turn(person.id(), until, now + 1200 + level.random.nextInt(1201)));
        var interaction = Relationships.choose(living, level, person, peer);
        Relationships.interact(living, level, person.id(), peer.id(), interaction);
        double social = Math.max(view.effectsOf(person.resident()).value(Stats.SOCIAL_RECOVERY),
            view.effectsOf(peer.resident()).value(Stats.SOCIAL_RECOVERY));
        for (ResidentEntity participant : List.of(person, peer)) {
            Mood mood = living.assignMood(participant.id());
            mood.enjoyed("chatting", 1, 1, 18 * social
                * view.effectsOf(participant.resident()).value(Stats.LEISURE_RATE), now);
            mood.repetitions.merge("chatting", 1, Integer::sum);
        }
        living.changed();
        Residents.chatStarted(new Residents.Chat(level, colony, person.id(), peer.id(), until, Optional.empty(),
            interaction.name().toLowerCase(Locale.ROOT)));
    }

    void look(ServerLevel level, ResidentEntity person) {
        Turn turn = turns.get(person.id());
        if (turn != null && level.getGameTime() < turn.until() && awake(person) && person.canLookAtConversation()
                && turns.containsKey(turn.partner())
                && level.getEntity(turn.partner()) instanceof ResidentEntity peer && awake(peer)) {
            person.getLookControl().setLookAt(peer, 30, 30);
        }
    }

    void retain(Set<UUID> residents) {
        turns.keySet().retainAll(residents);
    }

    void clear() {
        turns.clear();
    }
}
