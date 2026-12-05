package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TalkPacket(UUID session, long duration, Speaker first, Speaker second, String interaction,
        Optional<Residents.Reason> trigger, List<ColonyTopics.Selected> colonyTopics) implements CustomPacketPayload {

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

    public static final Type<TalkPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(TalkMod.ID, "talk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TalkPacket> CODEC = StreamCodec.of(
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
            buffer.writeCollection(packet.colonyTopics(), (buf, topic) -> {
                buf.writeResourceLocation(topic.kind());
                buf.writeEnum(topic.content().type());
                buf.writeResourceLocation(topic.content().id());
                buf.writeVarLong(topic.content().count());
                buf.writeOptional(topic.place(), (out, place) -> ComponentSerialization.STREAM_CODEC.encode(buffer, place));
                buf.writeUtf(topic.when());
                buf.writeBoolean(topic.participated());
            });
        }, buffer -> new TalkPacket(buffer.readUUID(), buffer.readVarLong(), readSpeaker(buffer), readSpeaker(buffer), buffer.readUtf(),
            buffer.readOptional(buf -> new Residents.Reason(buf.readUtf(256), buf.readVarInt())),
            buffer.readCollection(ArrayList::new, buf -> new ColonyTopics.Selected(buf.readResourceLocation(),
                new ColonyTopics.Content(buf.readEnum(ColonyTopics.ContentType.class), buf.readResourceLocation(), buf.readVarLong()),
                buf.readOptional(in -> ComponentSerialization.STREAM_CODEC.decode(buffer)), buf.readUtf(), buf.readBoolean()))));

    private static void writeSpeaker(RegistryFriendlyByteBuf buffer, Speaker speaker) {
        buffer.writeUUID(speaker.id());
        buffer.writeVarInt(speaker.entityId());
        buffer.writeUtf(speaker.topic().key());
        buffer.writeBoolean(speaker.topic().positive());
        buffer.writeBoolean(speaker.snapshot().isPresent());
        speaker.snapshot().ifPresent(snapshot -> {
            ComponentSerialization.STREAM_CODEC.encode(buffer, snapshot.name());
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
                buffer.writeOptional(event.detail(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            }
            buffer.writeBoolean(snapshot.doing().isPresent());
            snapshot.doing().ifPresent(buffer::writeResourceLocation);
            buffer.writeCollection(snapshot.workSpeed(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            buffer.writeCollection(snapshot.restRate(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            buffer.writeOptional(snapshot.room(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            buffer.writeOptional(snapshot.bedroom(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            buffer.writeDouble(snapshot.safety());
            buffer.writeOptional(snapshot.lastWork(), (ignored, component) -> ComponentSerialization.STREAM_CODEC.encode(buffer, component));
            buffer.writeCollection(snapshot.persona(), (ignored, id) -> buffer.writeResourceLocation(id));
            buffer.writeCollection(snapshot.relationships(), (buf, relation) -> {
                buf.writeUUID(relation.resident());
                buf.writeVarInt(relation.opinion());
                buf.writeUtf(relation.label());
                buf.writeUtf(relation.family());
                buf.writeUtf(relation.housing());
                buf.writeCollection(relation.reasons(), (out, reason) -> {
                    out.writeUtf(reason.key());
                    out.writeVarInt(reason.amount());
                });
                buf.writeCollection(relation.memories(), (out, memory) -> {
                    out.writeUtf(memory.kind());
                    out.writeVarInt(memory.amount());
                    out.writeVarLong(memory.ageTicks());
                });
            });
            buffer.writeOptional(snapshot.lookId(), (buf, look) -> buf.writeResourceLocation(look));
            buffer.writeOptional(speaker.additionalPersona(), (buf, persona) -> {
                buf.writeResourceLocation(persona.id());
                buf.writeUtf(persona.description(), Persona.MAX_DESCRIPTION);
            });
        });
    }

    private static Speaker readSpeaker(RegistryFriendlyByteBuf buffer) {
        UUID id = buffer.readUUID();
        int entityId = buffer.readVarInt();
        Topics.Topic topic = new Topics.Topic(buffer.readUtf(), buffer.readBoolean());
        if (!buffer.readBoolean()) {
            return new Speaker(id, entityId, topic, Optional.empty());
        }
        var name = ComponentSerialization.STREAM_CODEC.decode(buffer);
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
                buffer.readOptional(ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer))));
        }
        Optional<ResourceLocation> doing = buffer.readBoolean() ? Optional.of(buffer.readResourceLocation())
            : Optional.empty();
        var snapshot = new Residents.Snapshot(id, name, trades, mood, reasons, events, doing,
            buffer.readCollection(ArrayList::new, ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer)),
            buffer.readCollection(ArrayList::new, ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer)),
            buffer.readOptional(ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer)),
            buffer.readOptional(ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer)), buffer.readDouble(),
            buffer.readOptional(ignored -> ComponentSerialization.STREAM_CODEC.decode(buffer)),
            buffer.readCollection(ArrayList::new, ignored -> buffer.readResourceLocation()),
            buffer.readCollection(ArrayList::new, buf -> new Residents.Relationship(buf.readUUID(), buf.readVarInt(),
                buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readCollection(ArrayList::new,
                    in -> new Residents.Reason(in.readUtf(), in.readVarInt())),
                buf.readCollection(ArrayList::new, in -> new Residents.SocialMemory(in.readUtf(), in.readVarInt(),
                    in.readVarLong())))),
            buffer.readOptional(buf -> buf.readResourceLocation()));
        var persona = buffer.readOptional(buf -> new PersonaContext(buf.readResourceLocation(),
            buf.readUtf(Persona.MAX_DESCRIPTION)));
        return new Speaker(id, entityId, topic, Optional.of(snapshot), persona);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
