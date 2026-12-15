package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

public final class Placards {

    public static final int MAX_LINES = 12;
    static final int MAX_PLACARDS = 256;
    private static final int MAX_POINTS = 512;

    /** What the facility stands in, a building or a ship, whose facilities the view from above may fold into one card. */
    public record Group(UUID id, Component name) {
    }

    /**
     * What is noted of a thing of the colony's at its site: the card it wears while building, {@code build}, and the
     * one it wears while it is worked, {@code control}, each its card's information on that side; empty when that
     * side tells nothing. A facility's note says where its card stands, {@code at}, in the level's storage
     * coordinates; a zone's and a path's stand where their cards always have. One that {@code warns} says what is
     * wrong with it, and is worn in the player's own eyes too.
     */
    public record Note(UUID id, BlockPos site, Optional<Vec3> at, Optional<Vec3> controlAt, List<Line> build, List<Line> control,
                       boolean warns, Optional<Group> group) {
        public Note {
            Objects.requireNonNull(at);
            Objects.requireNonNull(controlAt);
            Objects.requireNonNull(group);
            build = List.copyOf(build);
            control = List.copyOf(control);
        }

        public Note(UUID id, BlockPos site, Optional<Vec3> at, Optional<Vec3> controlAt, List<Line> build,
                List<Line> control, boolean warns) {
            this(id, site, at, controlAt, build, control, warns, Optional.empty());
        }

        public Note(UUID id, BlockPos site, List<Line> build) {
            this(id, site, Optional.empty(), Optional.empty(), build, List.of(), false);
        }
    }

    static final StreamCodec<FriendlyByteBuf, Placard.Outline> OUTLINE = StreamCodec.of(Placards::writeOutline,
        Placards::readOutline);

    static final StreamCodec<RegistryFriendlyByteBuf, Placard> PLACARD = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, Placard::id,
        OUTLINE, Placard::outline,
        SyncCodecs.lines(MAX_LINES), Placard::lines,
        Placard::new);

    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Group>> GROUP = ByteBufCodecs.optional(
        StreamCodec.composite(UUIDUtil.STREAM_CODEC, Group::id,
            ComponentSerialization.TRUSTED_STREAM_CODEC, Group::name, Group::new));

    static final StreamCodec<RegistryFriendlyByteBuf, Note> NOTE = StreamCodec.of((b, note) -> {
        b.writeUUID(note.id());
        b.writeBlockPos(note.site());
        b.writeOptional(note.at(), (out, at) -> out.writeVec3(at));
        b.writeOptional(note.controlAt(), (out, at) -> out.writeVec3(at));
        SyncCodecs.lines(MAX_LINES).encode(b, note.build());
        SyncCodecs.lines(MAX_LINES).encode(b, note.control());
        b.writeBoolean(note.warns());
        GROUP.encode(b, note.group());
    }, b -> new Note(b.readUUID(), b.readBlockPos(), b.readOptional(FriendlyByteBuf::readVec3),
        b.readOptional(FriendlyByteBuf::readVec3), SyncCodecs.lines(MAX_LINES).decode(b),
        SyncCodecs.lines(MAX_LINES).decode(b), b.readBoolean(), GROUP.decode(b)));

    private Placards() {
    }

    private static void writeOutline(FriendlyByteBuf buffer, Placard.Outline outline) {
        switch (outline) {
            case Placard.Outline.Box box -> {
                buffer.writeVarInt(0);
                buffer.writeBlockPos(box.min());
                buffer.writeBlockPos(box.max());
            }
            case Placard.Outline.Path path -> {
                List<BlockPos> points = path.points().size() > MAX_POINTS
                    ? path.points().subList(0, MAX_POINTS)
                    : path.points();
                buffer.writeVarInt(1);
                buffer.writeVarInt(points.size());
                points.forEach(buffer::writeBlockPos);
            }
        }
    }

    private static Placard.Outline readOutline(FriendlyByteBuf buffer) {
        return switch (buffer.readVarInt()) {
            case 0 -> new Placard.Outline.Box(buffer.readBlockPos(), buffer.readBlockPos());
            case 1 -> {
                int count = buffer.readVarInt();
                if (count < 1 || count > MAX_POINTS) {
                    throw new DecoderException("placard path has " + count + " points");
                }
                BlockPos[] points = new BlockPos[count];
                for (int at = 0; at < count; at++) {
                    points[at] = buffer.readBlockPos();
                }
                yield new Placard.Outline.Path(List.of(points));
            }
            default -> throw new DecoderException("unknown placard outline");
        };
    }
}
