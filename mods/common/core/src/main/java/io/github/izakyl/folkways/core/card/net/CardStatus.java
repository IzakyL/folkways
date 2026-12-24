package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.CardCodec;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.CardPlaces;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The live side of one facility's card, sent only to the players looking at it: its title and card, what its parameters and
 * switches are set to, the readings its card names, which presses cannot be made now and why, which picks can
 * queue, its runs, its status lines and lists, and its overlays. A facility with nothing loaded sends empty readings, lines and lists. Where the card
 * stands in the world, {@code stands}, is in the level's storage coordinates, beside {@code site}, the block it is
 * carried with when the facility moves.
 */
public record CardStatus(UUID colony, UUID facility, Component title, Card card, Map<String, Value> parameters,
                         Map<String, Boolean> triggers, List<Reading> readings, Map<String, String> disabled,
                         Set<String> queues, List<String> running, Optional<Operating.Recent> recent, List<Line> lines,
                         Map<String, List<Card.Row>> rows, List<Operating.Overlay> overlays, List<String> markers,
                         Optional<GlobalPos> site, Optional<Vec3> stands, Optional<Vec3> buildStands,
                         Optional<Identity> identity)
    implements PlayPayload {
    public static final Type<CardStatus> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "card_status"));
    public static final PacketCodec<FriendlyByteBuf, CardStatus> STREAM_CODEC =
        PacketCodec.ofMember(CardStatus::encode, CardStatus::decode);
    static final int MAX = 256;
    private static final int MOST_LINES = 32;

    public record Identity(Component defaultTitle, Component kindName, Optional<String> name, Optional<ResourceLocation> icon,
                           ResourceLocation shownIcon, Optional<UUID> group, String groupPath) {
        private static final ResourceLocation LEVER = PlatformIds.vanilla("lever");
        // The domain counts code points, but the wire limit counts UTF-16 units.
        private static final int MAX_NAME = FacilityGroups.MAX_NAME * 2;
        private static final int MAX_PATH = FacilityGroups.MAX_DEPTH * (MAX_NAME + 3) - 3;

        private static Identity of(Colony colony, Operating operating) {
            ResourceLocation kind = operating.kind();
            Component kindName = operating instanceof HeldFacilities.Held held
                ? held.kindName()
                : Component.translatableWithFallback(
                    "folkways.book.facilities.kind." + kind.getNamespace() + "." + kind.getPath(), kind.toString());
            FacilityGroups groups = FacilityGroups.read(colony);
            var label = Optional.ofNullable(groups.labels().get(operating.id()));
            var group = groups.groupOf(operating.id()).map(GroupTree.Group::id);
            return new Identity(operating.title(), kindName, label.flatMap(FacilityGroups.Label::name),
                label.flatMap(FacilityGroups.Label::icon), operating.shownIcon(colony).orElse(LEVER),
                group, group.map(groups::path).orElse(""));
        }

        private void encode(FriendlyByteBuf b) {
            NativeFields.COMPONENT.encode(b, defaultTitle);
            NativeFields.COMPONENT.encode(b, kindName);
            b.writeOptional(name, (out, text) -> out.writeUtf(text, MAX_NAME));
            b.writeOptional(icon, (out, id) -> out.writeResourceLocation(id));
            b.writeResourceLocation(shownIcon);
            b.writeOptional(group, (out, id) -> out.writeUUID(id));
            b.writeUtf(groupPath, MAX_PATH);
        }

        private static Identity decode(FriendlyByteBuf b) {
            return new Identity(NativeFields.COMPONENT.decode(b), NativeFields.COMPONENT.decode(b),
                b.readOptional(in -> in.readUtf(MAX_NAME)), b.readOptional(in -> in.readResourceLocation()),
                b.readResourceLocation(), b.readOptional(in -> in.readUUID()), b.readUtf(MAX_PATH));
        }
    }

    /** A reading by name; {@code range} bounds a number when its signal declares one. */
    public record Reading(String name, Optional<Value> value, Optional<double[]> range) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Reading that && name.equals(that.name) && value.equals(that.value)
                && range.map(java.util.Arrays::toString).equals(that.range.map(java.util.Arrays::toString));
        }

        @Override
        public int hashCode() {
            return name.hashCode() * 31 + value.hashCode();
        }
    }

    public CardStatus {
        parameters = Map.copyOf(parameters);
        triggers = Map.copyOf(triggers);
        readings = List.copyOf(readings);
        disabled = Map.copyOf(disabled);
        queues = Set.copyOf(queues);
        running = List.copyOf(running);
        lines = List.copyOf(lines);
        rows = Map.copyOf(rows);
        overlays = List.copyOf(overlays);
        markers = List.copyOf(markers);
        if (markers.size() > overlays.size() || readings.size() > MAX || disabled.size() > MAX
                || queues.size() > MAX
                || running.size() > MAX || overlays.size() > MAX
                || rows.size() > MAX || overlays.stream().anyMatch(overlay -> overlay instanceof Operating.Overlay.Path line
                    && (line.points().isEmpty() || line.points().size() > MAX))) {
            throw new IllegalArgumentException("card status too large");
        }
    }

    /** What a player looking at this facility's card sees now. */
    public static CardStatus of(MinecraftServer server, Colony colony, Operating operating) {
        Card card = operating.card();
        // Supplemental display elements follow the declared elements so order packets keep the same indices.
        var children = Operations.hiddenChildren(colony, operating.id());
        if (!children.isEmpty()) {
            var elements = new ArrayList<>(card.elements());
            elements.add(new Card.Element.Rows("facility_children", Optional.empty()));
            card = card.withElements(elements);
        }
        Optional<Identity> identity = Optional.empty();
        if (operating.operatorAssignment()) {
            identity = Optional.of(Identity.of(colony, operating));
            var elementsWithOperators = new ArrayList<>(card.elements());
            elementsWithOperators.add(new Card.Element.Heading(new Card.Label("folkways.operators.residents.title", true)));
            elementsWithOperators.add(new Card.Element.Rows("operators", Optional.empty()));
            card = card.withElements(elementsWithOperators);
        }
        ServerLevel level = operating.loaded(server).orElse(null);
        if (level != null && operating.facility().invalidReason(level).isPresent()
                && card.elements().stream().noneMatch(Card.Element.Lines.class::isInstance)) {
            var elements = new ArrayList<>(card.elements());
            elements.add(new Card.Element.Lines());
            card = card.withElements(elements);
        }
        Set<String> named = new LinkedHashSet<>();
        Map<String, String> disabled = new LinkedHashMap<>();
        Set<String> queues = new LinkedHashSet<>();
        Map<String, List<Card.Row>> rows = new LinkedHashMap<>();
        Map<String, io.github.izakyl.folkways.core.facility.api.control.Reading> sources =
            level == null ? Map.of() : operating.readings(level);
        Map<String, Value> taken = new LinkedHashMap<>();
        List<Operating.Overlay> overlays = new ArrayList<>();
        List<String> markers = new ArrayList<>();
        if (level != null) {
            overlays.addAll(operating.overlays(level));
            sources.forEach((name, reading) -> reading.read(level).ifPresent(value -> {
                taken.put(name, value);
                if (overlays.size() < MAX && reading.isWorldPoint()) {
                    CardPoints.point(value).ifPresent(point -> {
                        // Only the trailing paths are reading markers, in the same order as their names.
                        markers.add(name);
                        overlays.add(new Operating.Overlay.Path(List.of(point), true));
                    });
                }
            }));
        }
        for (int at = 0; at < card.elements().size(); at++) {
            final int index = at;
            var cardElement = card.elements().get(index);
            if (cardElement instanceof Card.Element.Readout readout) {
                named.add(readout.reading());
            } else if (cardElement instanceof Card.Element.Button button) {
                operating.disabled(button.routine(), button.enabledWhen())
                    .ifPresent(why -> disabled.put(button.routine(), why));
            } else if (cardElement instanceof Card.Element.Target target) {
                String key = Card.Element.Target.statusKey(index);
                boolean queued = target.pick().acceptsPosition() && operating.queues(target.routine());
                if (queued) {
                    queues.add(key);
                }
                operating.disabled(target.routine(), target.enabledWhen())
                    // Another place can still be queued behind the one under way.
                    .filter(why -> !(queued && why.equals("running") && operating.routed(target.routine(), true)))
                    .ifPresent(why -> disabled.put(key, why));
            } else if (cardElement instanceof Card.Element.Choice choice) {
                operating.disabled(choice.run().orElse(""), choice.enabledWhen())
                    .ifPresent(why -> disabled.put(Card.Element.Choice.statusKey(index), why));
            } else if (cardElement instanceof Card.Element.Rows list) {
                if (list.source().equals("facility_children")) {
                    rows.put(list.source(), children.stream().map(child -> Card.Row.of(
                        ItemStack.EMPTY, Line.text(child.shownTitle(colony)), List.of())
                        .with(new Card.Act.Open(child.id(), new Card.Label("folkways.facility.child.open", true))))
                        .toList());
                } else if (list.source().equals("operators")) {
                    // The card's own panel asks for these.
                    rows.put(list.source(), List.of());
                } else if (level != null) {
                    rows.put(list.source(), operating.facility().rows(level, list.source(), taken));
                }
            }
        }
        List<Reading> readings = new ArrayList<>();
        for (String name : named) {
            readings.add(new Reading(name, Optional.ofNullable(taken.get(name)),
                level == null ? Optional.empty() : operating.range(level, name)));
        }
        List<Line> lines = level == null || card.elements().stream().noneMatch(Card.Element.Lines.class::isInstance)
            ? List.of() : operating.facility().lines(level, taken);
        WorldPos at = level == null ? operating.facility().site() : CardPlaces.site(level, operating.facility());
        Optional<GlobalPos> site = level == null || at.equals(WorldPos.of(Level.OVERWORLD, BlockPos.ZERO))
            ? Optional.empty() : Optional.of(GlobalPos.of(level.dimension(), at.block(level)));
        return new CardStatus(colony.id(), operating.id(), operating.shownTitle(colony), card, operating.parameters(),
            operating.switches(), readings, disabled, queues, operating.running(), operating.recent(),
            lines.subList(0, Math.min(lines.size(), MOST_LINES)), rows, overlays, markers, site,
            site.isEmpty() ? Optional.empty() : CardPlaces.at(level, operating.facility(), Card.Side.CONTROL, Card.Face.CONTROL),
            site.isEmpty() ? Optional.empty() : CardPlaces.at(level, operating.facility(), Card.Side.BUILD, Card.Face.CONTROL),
            identity);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf b) {
        b.writeUUID(colony);
        b.writeUUID(facility);
        NativeFields.COMPONENT.encode(b, title);
        CardCodec.write(b, card);
        CardCodec.values(b, parameters);
        b.writeVarInt(triggers.size());
        triggers.forEach((trigger, on) -> {
            b.writeUtf(trigger, MAX);
            b.writeBoolean(on);
        });
        b.writeVarInt(readings.size());
        for (Reading reading : readings) {
            b.writeUtf(reading.name(), MAX);
            CardCodec.value(b, reading.value());
            b.writeBoolean(reading.range().isPresent());
            reading.range().ifPresent(range -> {
                b.writeDouble(range[0]);
                b.writeDouble(range[1]);
            });
        }
        b.writeVarInt(disabled.size());
        disabled.forEach((routine, reason) -> {
            b.writeUtf(routine, MAX);
            b.writeUtf(reason, MAX);
        });
        b.writeVarInt(queues.size());
        queues.forEach(key -> b.writeUtf(key, MAX));
        b.writeVarInt(running.size());
        running.forEach(routine -> b.writeUtf(routine, MAX));
        b.writeBoolean(recent.isPresent());
        recent.ifPresent(last -> {
            b.writeUtf(last.routine(), MAX);
            b.writeUtf(last.ending(), MAX);
            b.writeOptional(last.reason(), (buf, reason) -> buf.writeUtf(reason, MAX));
        });
        Line.encodeAll(b, lines, MOST_LINES);
        b.writeVarInt(rows.size());
        rows.forEach((source, list) -> {
            b.writeUtf(source, MAX);
            CardCodec.rows(b, list);
        });
        b.writeVarInt(overlays.size());
        for (Operating.Overlay overlay : overlays) {
            if (overlay instanceof Operating.Overlay.Ring ring) {
                b.writeByte(0);
                PacketFields.writeVector(b, ring.center());
                b.writeDouble(ring.radius());
            } else if (overlay instanceof Operating.Overlay.Path line) {
                b.writeByte(1);
                b.writeBoolean(line.endsAtMark());
                b.writeVarInt(line.points().size());
                line.points().forEach(point -> PacketFields.writeVector(b, point));
            } else {
                throw new IllegalArgumentException("Unknown overlay " + overlay);
            }
        }
        b.writeVarInt(markers.size());
        markers.forEach(b::writeUtf);
        b.writeOptional(site, NativeFields.GLOBAL_POS::encode);
        b.writeOptional(stands, PacketFields::writeVector);
        b.writeOptional(buildStands, PacketFields::writeVector);
        b.writeBoolean(identity.isPresent());
        identity.ifPresent(value -> value.encode(b));
    }

    private static CardStatus decode(FriendlyByteBuf b) {
        UUID colony = b.readUUID();
        UUID facility = b.readUUID();
        Component title = NativeFields.COMPONENT.decode(b);
        Card card = CardCodec.read(b);
        Map<String, Value> parameters = CardCodec.values(b);
        Map<String, Boolean> triggers = new LinkedHashMap<>();
        for (int n = count(b); n > 0; n--) {
            triggers.put(b.readUtf(MAX), b.readBoolean());
        }
        List<Reading> readings = new ArrayList<>();
        for (int n = count(b); n > 0; n--) {
            String name = b.readUtf(MAX);
            Optional<Value> value = CardCodec.value(b);
            readings.add(new Reading(name, value, b.readBoolean()
                ? Optional.of(new double[] {b.readDouble(), b.readDouble()}) : Optional.empty()));
        }
        Map<String, String> disabled = new LinkedHashMap<>();
        for (int n = count(b); n > 0; n--) {
            disabled.put(b.readUtf(MAX), b.readUtf(MAX));
        }
        Set<String> queues = new LinkedHashSet<>();
        for (int n = count(b); n > 0; n--) {
            queues.add(b.readUtf(MAX));
        }
        List<String> running = new ArrayList<>();
        for (int n = count(b); n > 0; n--) {
            running.add(b.readUtf(MAX));
        }
        Optional<Operating.Recent> recent = b.readBoolean() ? Optional.of(new Operating.Recent(b.readUtf(MAX),
            b.readUtf(MAX), b.readOptional(buf -> buf.readUtf(MAX)))) : Optional.empty();
        List<Line> lines = Line.decodeAll(b, MOST_LINES);
        Map<String, List<Card.Row>> rows = new LinkedHashMap<>();
        for (int n = count(b); n > 0; n--) {
            rows.put(b.readUtf(MAX), CardCodec.rows(b));
        }
        List<Operating.Overlay> overlays = new ArrayList<>();
        for (int n = count(b); n > 0; n--) {
            overlays.add(switch (b.readByte()) {
                case 0 -> new Operating.Overlay.Ring(PacketFields.readVector(b), b.readDouble());
                case 1 -> {
                    boolean endsAtMark = b.readBoolean();
                    List<Vec3> path = new ArrayList<>();
                    for (int p = count(b); p > 0; p--) {
                        path.add(PacketFields.readVector(b));
                    }
                    yield new Operating.Overlay.Path(path, endsAtMark);
                }
                default -> throw new IllegalArgumentException("invalid card overlay");
            });
        }
        List<String> markers = new ArrayList<>();
        for (int n = count(b); n > 0; n--) {
            markers.add(b.readUtf());
        }
        return new CardStatus(colony, facility, title, card, parameters, triggers, readings, disabled, queues, running, recent,
            lines, rows, overlays, markers, b.readOptional(NativeFields.GLOBAL_POS::decode), b.readOptional(PacketFields::readVector),
            b.readOptional(PacketFields::readVector), b.readBoolean() ? Optional.of(Identity.decode(b)) : Optional.empty());
    }

    static int count(FriendlyByteBuf b) {
        int count = b.readVarInt();
        if (count < 0 || count > MAX || count > b.readableBytes()) {
            throw new IllegalArgumentException("invalid card status count");
        }
        return count;
    }
}
