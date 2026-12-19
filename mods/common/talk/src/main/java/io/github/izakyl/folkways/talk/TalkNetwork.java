package io.github.izakyl.folkways.talk;

import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class TalkNetwork {
    static final String VERSION = "5";

    private static Consumer<TalkPacket> receiver = packet -> { };
    private static final ResourceLocation LIVING = PlatformIds.of("folkways_vanilla", "living");

    private TalkNetwork() {
    }

    public static void receiver(Consumer<TalkPacket> installed) {
        receiver = installed;
    }

    static void register(PlayChannel channel) {
        channel.toClient(TalkPacket.TYPE, TalkPacket.CODEC, packet -> receiver.accept(packet));
    }

    public static void started(Residents.Chat chat) {
        try {
            send(chat);
        } catch (RuntimeException failure) {
            LogUtils.getLogger().warn("Could not send resident conversation", failure);
        }
    }

    private static void send(Residents.Chat chat) {
        var firstEntity = chat.level().getEntity(chat.first());
        var secondEntity = chat.level().getEntity(chat.second());
        var source = Residents.source(LIVING).orElse(null);
        if (firstEntity == null || secondEntity == null || source == null) {
            return;
        }
        var first = source.snapshot(chat.level(), chat.colony(), chat.first());
        var second = source.snapshot(chat.level(), chat.colony(), chat.second());
        if (first.isEmpty() || second.isEmpty()) {
            return;
        }
        var viewers = new LinkedHashSet<ServerPlayer>();
        TalkPlatform.addViewers(viewers, chat.level(), firstEntity);
        TalkPlatform.addViewers(viewers, chat.level(), secondEntity);
        UUID session = UUID.randomUUID();
        long duration = Math.max(0, chat.expires() - chat.level().getGameTime());
        var topics = ColonyTopics.select(chat.colony(), chat.level(),
            WorldPos.of(chat.level(), firstEntity.blockPosition()), WorldPos.of(chat.level(), secondEntity.blockPosition()),
            chat.first(), chat.second());
        for (ServerPlayer player : viewers) {
            if (player.distanceToSqr(firstEntity) > 1024 && player.distanceToSqr(secondEntity) > 1024) {
                continue;
            }
            var packet = packet(player, chat.colony(), session, duration,
                first.get(), firstEntity.getId(), second.get(), secondEntity.getId(), chat.interaction(), chat.trigger(), topics);
            Packets.sendToPlayer(player, packet);
        }
    }

    static TalkPacket packet(ServerPlayer player, Colony colony, UUID session, long duration,
            Residents.Snapshot first, int firstEntityId, Residents.Snapshot second, int secondEntityId) {
        return packet(player, colony, session, duration, first, firstEntityId, second, secondEntityId, "", Optional.empty());
    }

    static TalkPacket packet(ServerPlayer player, Colony colony, UUID session, long duration,
            Residents.Snapshot first, int firstEntityId, Residents.Snapshot second, int secondEntityId,
            String interaction, Optional<Residents.Reason> trigger) {
        return packet(player, colony, session, duration, first, firstEntityId, second, secondEntityId,
            interaction, trigger, List.of());
    }

    static TalkPacket packet(ServerPlayer player, Colony colony, UUID session, long duration,
            Residents.Snapshot first, int firstEntityId, Residents.Snapshot second, int secondEntityId,
            String interaction, Optional<Residents.Reason> trigger, List<ColonyTopics.Selected> topics) {
        boolean member = Charters.member(player.getServer(), colony, player.getUUID());
        boolean monologue = trigger.isPresent() || first.id().equals(second.id());
        var access = player.level().registryAccess();
        var left = speaker(access, first, firstEntityId, member, monologue ? first.id() : second.id());
        if (monologue) {
            left = new TalkPacket.Speaker(left.id(), left.entityId(),
                trigger.map(Topics::forReason).orElse(left.topic()), left.snapshot(), left.additionalPersona());
        }
        var right = monologue ? left : speaker(access, second, secondEntityId, member, first.id());
        return new TalkPacket(session, duration, left, right, interaction, trigger, member ? topics : List.of());
    }

    private static TalkPacket.Speaker speaker(net.minecraft.core.RegistryAccess access, Residents.Snapshot snapshot,
            int entityId, boolean member, UUID partner) {
        boolean self = snapshot.id().equals(partner);
        snapshot = new Residents.Snapshot(snapshot.id(), snapshot.name(), snapshot.trades(), snapshot.mood(),
            snapshot.reasons(), snapshot.events(), snapshot.doing(), snapshot.workSpeed(), snapshot.restRate(),
            snapshot.room(), snapshot.bedroom(), snapshot.safety(), snapshot.lastWork(), snapshot.persona(),
            snapshot.relationships().stream().filter(relation -> relation.resident().equals(partner)
                && !self).toList(), snapshot.lookId());
        return new TalkPacket.Speaker(snapshot.id(), entityId, Topics.choose(snapshot),
            member ? Optional.of(snapshot) : Optional.empty(),
            member ? Personas.match(access, snapshot) : Optional.empty());
    }
}
