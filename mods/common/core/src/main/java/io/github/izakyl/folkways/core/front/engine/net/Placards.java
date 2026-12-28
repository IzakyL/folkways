package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

public final class Placards {

    public static final int MAX_LINES = 12;
    static final int MAX_PLACARDS = 256;
    private static final int MAX_POINTS = 512;

    /**
     * What is noted of a thing of the colony's at its site: the card it wears while building, {@code build}, and the
     * one it wears while it is worked, {@code control}, each its card's information on that side; empty when that
     * side tells nothing except that a control mark with no readings still shows the facility's name.
     * A facility's note says where its card stands, {@code at}, in the level's storage
     * coordinates; a zone's and a path's stand where their cards always have. One that {@code warns} says what is
     * wrong with it, and is worn in the player's own eyes too.
     */
    public record Note(UUID id, BlockPos site, Optional<Vec3> at, Optional<Vec3> controlAt, List<Line> build, List<Line> control,
                       boolean warns, Optional<String> customName) {
        public Note {
            Objects.requireNonNull(at);
            Objects.requireNonNull(controlAt);
            build = List.copyOf(build);
            control = List.copyOf(control);
        }

        public Note(UUID id, BlockPos site, List<Line> build) {
            this(id, site, Optional.empty(), Optional.empty(), build, List.of(), false, Optional.empty());
        }
    }

    static final PacketCodec<FriendlyByteBuf, Placard.Outline> OUTLINE = PacketCodec.of(Placards::writeOutline,
        Placards::readOutline);

    static final PacketCodec<FriendlyByteBuf, Placard> PLACARD = PacketCodec.composite(
        PacketFields.UUID_CODEC, Placard::id,
        OUTLINE, Placard::outline,
        SyncCodecs.lines(MAX_LINES), Placard::lines,
        Placard::new);

    static final PacketCodec<FriendlyByteBuf, Note> NOTE = PacketCodec.of((b, note) -> {
        b.writeUUID(note.id());
        b.writeBlockPos(note.site());
        b.writeOptional(note.at(), PacketFields::writeVector);
        b.writeOptional(note.controlAt(), PacketFields::writeVector);
        SyncCodecs.lines(MAX_LINES).encode(b, note.build());
        SyncCodecs.lines(MAX_LINES).encode(b, note.control());
        b.writeBoolean(note.warns());
        b.writeOptional(note.customName(), (out, name) -> out.writeUtf(name, 2 * FacilityGroups.MAX_NAME));
    }, b -> new Note(b.readUUID(), b.readBlockPos(), b.readOptional(PacketFields::readVector),
        b.readOptional(PacketFields::readVector), SyncCodecs.lines(MAX_LINES).decode(b),
        SyncCodecs.lines(MAX_LINES).decode(b), b.readBoolean(), b.readOptional(in -> in.readUtf(2 * FacilityGroups.MAX_NAME))));

    private Placards() {
    }

    private static void writeOutline(FriendlyByteBuf buffer, Placard.Outline outline) {
        if (outline instanceof Placard.Outline.Box box) {
            buffer.writeVarInt(0);
            buffer.writeBlockPos(box.min());
            buffer.writeBlockPos(box.max());
        } else if (outline instanceof Placard.Outline.Path path) {
            List<BlockPos> points = path.points().size() > MAX_POINTS
                ? path.points().subList(0, MAX_POINTS)
                : path.points();
            buffer.writeVarInt(1);
            buffer.writeVarInt(points.size());
            points.forEach(buffer::writeBlockPos);
        } else {
            throw new IllegalArgumentException("Unknown outline " + outline);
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
