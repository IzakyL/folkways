package io.github.izakyl.folkways.core.world.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.net.RoomsPacket;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * A room's card standing by its label in the view from above: its grade and what it is for, its three scores and
 * what would raise it, as the colony's own survey has them.
 */
final class RoomCard implements Dock.Content {
    private static final String KEY = "folkways.room.card.";
    // A score's line: words, a meter and its figure, as tall as a line of words; nothing on it is pressed.
    private static final float LINE = 12;
    private static final float METER = 72;
    private static final float SWATCH = 7;
    // How tall the card is taken to be until it is first laid out.
    private static final float GUESS = 160;

    private final BlockPos anchor;
    private final UIElement holder = new UIElement()
        .layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
    private UIElement drawnCard;
    private long drawn = -1;
    private RoomsPacket.Room last;
    private Object signature;

    RoomCard(BlockPos anchor) {
        this.anchor = anchor;
        Tokens.name(holder, KEY.substring(0, KEY.length() - 1));
    }

    /** The room whose card is docked, if one is. */
    static Optional<BlockPos> open() {
        return Dock.shown().filter(RoomCard.class::isInstance).map(card -> ((RoomCard) card).anchor);
    }

    static Optional<Dock.Content> at(BlockPos spot) {
        return ClientRooms.at(spot).map(room -> new RoomCard(room.room().anchor()));
    }

    private Optional<RoomsPacket.Room> room() {
        return ClientRooms.room(anchor).map(ClientRooms.Shown::room).or(() -> Optional.ofNullable(last));
    }

    @Override
    public Component title() {
        return room().map(RoomsPacket.Room::title).orElseGet(() -> Component.translatable(KEY + "title"));
    }

    @Override
    public UIElement body() {
        tick();
        return holder;
    }

    @Override
    public float height() {
        // As tall as the card laid out, so a short room leaves no empty glass and a long one is not cut.
        float laid = drawnCard == null ? 0 : drawnCard.getSizeHeight();
        return laid > 0 ? laid + 4 : GUESS;
    }

    @Override
    public Optional<Dock.Spot> stands() {
        return Optional.of(new Dock.Spot(anchor, ClientRooms.room(anchor).map(ClientRooms.Shown::labelPoint)
            .orElseGet(() -> Vec3.atCenterOf(anchor).add(0, 1, 0))));
    }

    @Override
    public boolean alive() {
        return ClientRooms.showing() && room().isPresent();
    }

    @Override
    public void tick() {
        if (drawn == ClientRooms.told()) {
            return;
        }
        drawn = ClientRooms.told();
        Optional<RoomsPacket.Room> room = ClientRooms.room(anchor).map(ClientRooms.Shown::room);
        if (room.isEmpty()) {
            return;
        }
        last = room.get();
        Object now = List.of(last.tier(), last.title(), last.scores(), last.advice(), last.completeness(),
            last.spaciousness(), last.comfort(), last.criteria(), last.uses());
        if (now.equals(signature)) {
            return;
        }
        signature = now;
        holder.clearAllChildren();
        drawnCard = card(last);
        holder.addChildren(drawnCard);
    }

    private static UIElement card(RoomsPacket.Room room) {
        UIElement stack = Rows.page();
        int color = RoomOverlay.color(room.tier()) | 0xFF000000;
        for (var criterion : room.criteria().entrySet()) {
            UIElement line = Rows.strip();
            line.layout(layout -> layout.height(LINE).flexShrink(0));
            UIElement meter = Rows.meter();
            Rows.meterFill(meter, 25f * criterion.getValue(), color);
            meter.layout(layout -> layout.width(METER).flexGrow(0).flexShrink(0));
            line.addChildren(Rows.name(Component.translatable(KEY + criterion.getKey())), meter,
                Rows.value(Component.literal(criterion.getValue() + " / 4")));
            stack.addChildren(line);
        }
        for (String use : room.uses()) {
            if (use.contains(":")) {
                String label = use.startsWith("folkways_core:") ? "folkways.activity." + use.split(":")[1]
                    : "folkways.vocation." + use.replace(':', '.');
                stack.addChildren(Rows.note(Component.translatable(label).append(" ×"
                    + HousingRooms.workFactor(room.tier()))));
            }
        }
        if (room.useId().equals("farm")) {
            stack.addChildren(Rows.note(Component.translatable(KEY + "growth",
                HousingRooms.cropFactor(room.tier()))));
        } else if (room.useId().equals("pasture")) {
            stack.addChildren(Rows.note(Component.translatable(KEY + "breeding",
                HousingRooms.breedingFactor(room.tier()))));
        }
        UIElement swatch = new UIElement().layout(layout -> layout.width(SWATCH).height(SWATCH).flexShrink(0)
                // Level with the middle of the grade's capitals, as a card's lamp is.
                .marginBottom(2))
            .style(style -> style.background(new ColorRectTexture(color)));
        UIElement grade = Rows.strip();
        grade.layout(layout -> layout.height(LINE).flexShrink(0).gapAll(4));
        grade.addChildren(swatch, Rows.name(room.grade()));
        stack.addChildren(grade);
        stack.addChildren(Rows.note(room.advice()));
        return stack;
    }
}
