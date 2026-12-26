package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public record TalkPacket(UUID session, long duration, Speaker first, Speaker second, String interaction,
        Optional<Residents.Reason> trigger, List<ColonyTopics.Selected> colonyTopics) implements PlayPayload {

    public TalkPacket(UUID session, long duration, Speaker first, Speaker second) {
        this(session, duration, first, second, "");
    }

    public TalkPacket(UUID session, long duration, Speaker first, Speaker second, String interaction) {
        this(session, duration, first, second, interaction, Optional.empty());
    }

    public TalkPacket(UUID session, long duration, Speaker first, Speaker second, String interaction,
            Optional<Residents.Reason> trigger) {
        this(session, duration, first, second, interaction, trigger, List.of());
    }

    public TalkPacket {
        colonyTopics = List.copyOf(colonyTopics);
    }

    public boolean monologue() {
        return first.id().equals(second.id());
    }

    public record PersonaContext(ResourceLocation id, String description) {
    }

    public record Speaker(UUID id, int entityId, Topics.Topic topic, Optional<Residents.Snapshot> snapshot,
            Optional<PersonaContext> additionalPersona) {
        public Speaker(UUID id, int entityId, Topics.Topic topic, Optional<Residents.Snapshot> snapshot) {
            this(id, entityId, topic, snapshot, Optional.empty());
        }
    }

    private static final PacketCodec<FriendlyByteBuf, List<Component>> TEXTS =
        NativeFields.COMPONENT.apply(PacketFields.list());
    private static final PacketCodec<FriendlyByteBuf, List<ResourceLocation>> PERSONA =
        PacketFields.RESOURCE_LOCATION.apply(PacketFields.list());
    private static final PacketCodec<FriendlyByteBuf, List<Residents.Reason>> REASONS =
        PacketCodec.<FriendlyByteBuf, Residents.Reason>of((out, reason) -> {
            out.writeUtf(reason.key());
            out.writeVarInt(reason.amount());
        }, in -> new Residents.Reason(in.readUtf(), in.readVarInt())).apply(PacketFields.list());
    private static final PacketCodec<FriendlyByteBuf, List<Residents.SocialMemory>> MEMORIES =
        PacketCodec.<FriendlyByteBuf, Residents.SocialMemory>of((out, memory) -> {
            out.writeUtf(memory.kind());
            out.writeVarInt(memory.amount());
            out.writeVarLong(memory.ageTicks());
        }, in -> new Residents.SocialMemory(in.readUtf(), in.readVarInt(), in.readVarLong())).apply(PacketFields.list());
    private static final PacketCodec<FriendlyByteBuf, List<Residents.Relationship>> RELATIONSHIPS =
        PacketCodec.<FriendlyByteBuf, Residents.Relationship>of((buf, relation) -> {
            buf.writeUUID(relation.resident());
            buf.writeVarInt(relation.opinion());
            buf.writeUtf(relation.label());
            buf.writeUtf(relation.family());
            buf.writeUtf(relation.housing());
            REASONS.encode(buf, relation.reasons());
            MEMORIES.encode(buf, relation.memories());
        }, buf -> new Residents.Relationship(buf.readUUID(), buf.readVarInt(),
            buf.readUtf(), buf.readUtf(), buf.readUtf(), REASONS.decode(buf), MEMORIES.decode(buf)))
            .apply(PacketFields.list());
    private static final PacketCodec<FriendlyByteBuf, List<ColonyTopics.Selected>> TOPICS =
        PacketCodec.<FriendlyByteBuf, ColonyTopics.Selected>of((buf, topic) -> {
            buf.writeResourceLocation(topic.kind());
            buf.writeEnum(topic.content().type());
            buf.writeResourceLocation(topic.content().id());
            buf.writeVarLong(topic.content().count());
            buf.writeOptional(topic.place(), (out, place) -> NativeFields.COMPONENT.encode(buf, place));
            buf.writeUtf(topic.when());
            buf.writeBoolean(topic.participated());
        }, buf -> new ColonyTopics.Selected(buf.readResourceLocation(),
            new ColonyTopics.Content(buf.readEnum(ColonyTopics.ContentType.class), buf.readResourceLocation(), buf.readVarLong()),
            buf.readOptional(in -> NativeFields.COMPONENT.decode(buf)), buf.readUtf(), buf.readBoolean()))
            .apply(PacketFields.list());

    public static final Type<TalkPacket> TYPE = new Type<>(
        PlatformIds.of(TalkMod.ID, "talk"));
    public static final PacketCodec<FriendlyByteBuf, TalkPacket> CODEC = PacketCodec.of(
        (buffer, packet) -> {
            buffer.writeUUID(packet.session());
            buffer.writeVarLong(packet.duration());
            writeSpeaker(buffer, packet.first());
            writeSpeaker(buffer, packet.second());
            buffer.writeUtf(packet.interaction());
            buffer.writeOptional(packet.trigger(), (buf, reason) -> {
                buf.writeUtf(reason.key(), 256);
                buf.writeVarInt(reason.amount());
            });
            TOPICS.encode(buffer, packet.colonyTopics());
        }, buffer -> new TalkPacket(buffer.readUUID(), buffer.readVarLong(), readSpeaker(buffer), readSpeaker(buffer), buffer.readUtf(),
            buffer.readOptional(buf -> new Residents.Reason(buf.readUtf(256), buf.readVarInt())),
            TOPICS.decode(buffer)));

    private static void writeSpeaker(FriendlyByteBuf buffer, Speaker speaker) {
        buffer.writeUUID(speaker.id());
        buffer.writeVarInt(speaker.entityId());
        buffer.writeUtf(speaker.topic().key());
        buffer.writeBoolean(speaker.topic().positive());
        buffer.writeBoolean(speaker.snapshot().isPresent());
        speaker.snapshot().ifPresent(snapshot -> {
            NativeFields.COMPONENT.encode(buffer, snapshot.name());
            buffer.writeVarInt(snapshot.trades().size());
            for (var trade : snapshot.trades()) {
                buffer.writeResourceLocation(trade.id());
                buffer.writeVarInt(trade.level());
            }
            buffer.writeDouble(snapshot.mood());
            buffer.writeVarInt(snapshot.reasons().size());
            for (var reason : snapshot.reasons()) {
                buffer.writeUtf(reason.key());
                buffer.writeVarInt(reason.amount());
            }
            buffer.writeVarInt(snapshot.events().size());
            for (var event : snapshot.events()) {
                buffer.writeUtf(event.reason());
                buffer.writeVarInt(event.amount());
                buffer.writeVarLong(event.ageTicks());
                buffer.writeOptional(event.detail(), (ignored, component) -> NativeFields.COMPONENT.encode(buffer, component));
            }
            buffer.writeBoolean(snapshot.doing().isPresent());
            snapshot.doing().ifPresent(buffer::writeResourceLocation);
            TEXTS.encode(buffer, snapshot.workSpeed());
            TEXTS.encode(buffer, snapshot.restRate());
            buffer.writeOptional(snapshot.room(), (ignored, component) -> NativeFields.COMPONENT.encode(buffer, component));
            buffer.writeOptional(snapshot.bedroom(), (ignored, component) -> NativeFields.COMPONENT.encode(buffer, component));
            buffer.writeDouble(snapshot.safety());
            buffer.writeOptional(snapshot.lastWork(), (ignored, component) -> NativeFields.COMPONENT.encode(buffer, component));
            PERSONA.encode(buffer, snapshot.persona());
            RELATIONSHIPS.encode(buffer, snapshot.relationships());
            buffer.writeOptional(snapshot.lookId(), (buf, look) -> buf.writeResourceLocation(look));
            buffer.writeOptional(speaker.additionalPersona(), (buf, persona) -> {
                buf.writeResourceLocation(persona.id());
                buf.writeUtf(persona.description(), Persona.MAX_DESCRIPTION);
            });
        });
    }

    private static Speaker readSpeaker(FriendlyByteBuf buffer) {
        UUID id = buffer.readUUID();
        int entityId = buffer.readVarInt();
        Topics.Topic topic = new Topics.Topic(buffer.readUtf(), buffer.readBoolean());
        if (!buffer.readBoolean()) {
            return new Speaker(id, entityId, topic, Optional.empty());
        }
        var name = NativeFields.COMPONENT.decode(buffer);
        List<Residents.Trade> trades = new ArrayList<>();
        for (int i = 0, n = buffer.readVarInt(); i < n; i++) {
            trades.add(new Residents.Trade(buffer.readResourceLocation(), buffer.readVarInt()));
        }
        double mood = buffer.readDouble();
        List<Residents.Reason> reasons = new ArrayList<>();
        for (int i = 0, n = buffer.readVarInt(); i < n; i++) {
            reasons.add(new Residents.Reason(buffer.readUtf(), buffer.readVarInt()));
        }
        List<Residents.Event> events = new ArrayList<>();
        for (int i = 0, n = buffer.readVarInt(); i < n; i++) {
            events.add(new Residents.Event(buffer.readUtf(), buffer.readVarInt(), buffer.readVarLong(),
                buffer.readOptional(ignored -> NativeFields.COMPONENT.decode(buffer))));
        }
        Optional<ResourceLocation> doing = buffer.readBoolean() ? Optional.of(buffer.readResourceLocation())
            : Optional.empty();
        var snapshot = new Residents.Snapshot(id, name, trades, mood, reasons, events, doing,
            TEXTS.decode(buffer),
            TEXTS.decode(buffer),
            buffer.readOptional(ignored -> NativeFields.COMPONENT.decode(buffer)),
            buffer.readOptional(ignored -> NativeFields.COMPONENT.decode(buffer)), buffer.readDouble(),
            buffer.readOptional(ignored -> NativeFields.COMPONENT.decode(buffer)),
            PERSONA.decode(buffer),
            RELATIONSHIPS.decode(buffer),
            buffer.readOptional(buf -> buf.readResourceLocation()));
        var persona = buffer.readOptional(buf -> new PersonaContext(buf.readResourceLocation(),
            buf.readUtf(Persona.MAX_DESCRIPTION)));
        return new Speaker(id, entityId, topic, Optional.of(snapshot), persona);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
