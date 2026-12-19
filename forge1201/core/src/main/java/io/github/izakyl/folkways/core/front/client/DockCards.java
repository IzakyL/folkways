package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.client.CardLines;
import io.github.izakyl.folkways.core.card.client.CardPane;
import io.github.izakyl.folkways.core.card.client.CardView;
import io.github.izakyl.folkways.core.card.client.ClientCards;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.engine.net.ClientPicks;
import io.github.izakyl.folkways.core.front.engine.net.PickAtPacket;
import io.github.izakyl.folkways.core.front.engine.net.PickedPacket;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;

/**
 * What a click from above opens in the dock, and the cards it shows: a resident's, and while building a facility's.
 * The server is asked what stands at the spot (a resident, then the facilities holding the block, the nearest first).
 * Building, a facility's card stands beside it with the controls of its build side, its settings; where it has none,
 * or the server holds nothing there, the dock's pickers are asked, a district's among them. In control mode a
 * facility's card is the command view's.
 */
public final class DockCards {
    private static final String KEY = "folkways.dock.";
    /** How often a resident's card asks again for what they are doing. */
    private static final int RESIDENT_TICKS = 20;

    private static int request;
    private static int asked = -1;
    private static BlockHitResult askedAt;

    private DockCards() {
    }

    static void install() {
        Dock.install(CardDock.DOCK);
        ClientPicks.listen(DockCards::picked);
    }

    // ------------------------------------------------------------------------------------------------- picking

    /** Asks what stands where the mouse is, and docks its card; false when there is no colony to ask about. */
    static boolean pick(Minecraft minecraft) {
        Optional<HeldBook> book = HeldBook.bound(minecraft.player);
        if (book.isEmpty()) {
            return false;
        }
        Aim aim = Aim.of(minecraft.player);
        Optional<EntityHitResult> entity = aim.entity(minecraft.player);
        Optional<BlockHitResult> block = aim.block(minecraft.player);
        // A lens that claims the ground answers a click on it without asking the server what the colony holds.
        Optional<Dock.Content> claimed = entity.isEmpty() ? block.flatMap(Dock::claimed) : Optional.empty();
        if (claimed.isPresent()) {
            Dock.show(claimed.get());
            return true;
        }
        Optional<UUID> holding = ZoneSelection.aimedZone(minecraft.player).map(zone -> zone.id())
            .or(() -> PathSelection.aimedPath(minecraft));
        asked = ++request;
        askedAt = block.orElse(null);
        PacketDistributor.sendToServer(new PickAtPacket(book.get().colonyId(), asked,
            block.map(hit -> hit.getBlockPos().immutable()), holding,
            entity.map(hit -> hit.getEntity().getId())));
        return true;
    }

    private static void picked(PickedPacket packet) {
        if (Dock.shown().orElse(null) instanceof Resident resident && resident.asking == packet.request()) {
            resident.heard(packet);
            return;
        }
        if (packet.request() != asked) {
            return;
        }
        asked = -1;
        BlockHitResult at = askedAt;
        askedAt = null;
        switch (packet.kind()) {
            case RESIDENT -> packet.id().ifPresent(id -> Dock.show(new Resident(packet)));
            // Building, a facility's settings stand beside it; one without any is ground like any other.
            case FACILITY -> {
                if (packet.id().isPresent()) {
                    Dock.show(new Building(packet.colonyId(), packet.id().get(), at));
                } else {
                    ground(at);
                }
            }
            case NONE -> ground(at);
        }
    }

    private static void ground(BlockHitResult at) {
        Optional<Dock.Content> found = at == null ? Optional.empty() : Dock.pick(at);
        if (found.isPresent()) {
            Dock.show(found.get());
        } else {
            // A click on nothing of the colony's puts the card away.
            Dock.shown().filter(shown -> !shown.inspects()).ifPresent(Dock::close);
        }
    }

    // ------------------------------------------------------------------------------------------- the cards

    /**
     * Over the view from above a facility's card stands beside it: building, the card of its settings; in control
     * mode the command view's, where the facility is selected. True while the view is open, whether or not the
     * facility has such a card, so no card window opens over the view.
     */
    public static boolean dock(UUID colony, UUID facility) {
        if (!Overhead.activeScreen()) {
            return false;
        }
        // An inspector in front gives way, as it did to the card of what it handed over.
        Dock.shown().filter(Dock.Content::inspects).ifPresent(Dock::close);
        if (OverheadTools.mode().equals(OverheadTools.BUILD)) {
            Dock.show(new Building(colony, facility, null));
        } else {
            Dock.command(facility);
        }
        return true;
    }

    /**
     * Shows a place on the map: from the book or a card window, the view from above opens (or comes back) looking at
     * it, pinged, and the facility is selected in the command view if it is one the command view works. False when
     * the view cannot be opened, or the place is elsewhere.
     */
    public static boolean onMap(UUID colony, UUID facility, GlobalPos at) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
            || !minecraft.level.dimension().equals(at.dimension()) || HeldBook.bound(minecraft.player).isEmpty()) {
            return false;
        }
        if (!Overhead.show(minecraft, Vec3.atCenterOf(at.pos()))) {
            return false;
        }
        ColonyHighlightState.pingBlock(at.pos());
        Dock.command(facility);
        return true;
    }

    /** Opens the view from above looking at a place, with nothing docked; false when it cannot be opened now. */
    public static boolean lookAt(BlockPos at) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!Overhead.show(minecraft, Vec3.atCenterOf(at))) {
            return false;
        }
        ColonyHighlightState.pingBlock(at);
        return true;
    }

    /**
     * A facility's card while building: the controls of its build side, its settings and its release, drawn small and
     * standing beside it where its card that works it stands. It is watched while shown. Once the server tells that
     * the side has no controls it gives way to what the dock's pickers find at the spot clicked.
     */
    private static final class Building extends CardPane implements Dock.Content {
        private static final CardView.Quadrant QUADRANT = new CardView.Quadrant(Card.Side.BUILD, Card.Face.CONTROL);
        private static final float FRAME = 8;
        private final UIElement holder = new UIElement();
        private final UUID colony;
        private final UUID facility;
        private final BlockHitResult clicked;
        private boolean empty;

        private Building(UUID colony, UUID facility, BlockHitResult clicked) {
            this(new UIElement(), colony, facility, clicked);
        }

        private Building(UIElement into, UUID colony, UUID facility, BlockHitResult clicked) {
            super(into, title -> { }, Dock.desk().orElse(into));
            into.layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
            holder.layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
            holder.addChildren(into);
            Tokens.name(holder, KEY + "building");
            this.colony = colony;
            this.facility = facility;
            this.clicked = clicked;
            show(colony, facility);
        }

        @Override
        public Optional<CardView.Quadrant> quadrant() {
            return Optional.of(QUADRANT);
        }

        @Override
        public boolean compact() {
            return true;
        }

        // What it runs is the control mode's to tell; building, the card holds settings alone.
        @Override
        public boolean states() {
            return false;
        }

        @Override
        public Component title() {
            return status().map(CardStatus::title).orElse(Component.translatable(CardView.ID + "window"));
        }

        @Override
        public UIElement body() {
            // Watched once shown: the card it takes the place of, this facility's too, stops watching first.
            ClientCards.watch(colony, facility, true);
            return holder;
        }

        @Override
        public float width() {
            return super.width() + FRAME;
        }

        @Override
        public void tick() {
            refresh();
            if (!empty && status().filter(status -> QUADRANT.of(status.card()).isEmpty()).isPresent()) {
                empty = true;
                Dock.close(this);
                ground(clicked);
            }
        }

        @Override
        public boolean alive() {
            return !empty;
        }

        @Override
        public void closed() {
            ClientCards.watch(colony, facility, false);
        }

        @Override
        public boolean shows(UUID shown) {
            return facility.equals(shown);
        }

        @Override
        public boolean standing() {
            return true;
        }

        @Override
        public Optional<Dock.Spot> stands() {
            Optional<Dock.Spot> told = status().flatMap(status -> status.site()
                .flatMap(site -> status.buildStands().map(at -> new Dock.Spot(site.pos(), at))));
            if (told.isPresent() || clicked == null) {
                return told;
            }
            // Until the server tells, over the block clicked.
            BlockPos block = clicked.getBlockPos();
            return Optional.of(new Dock.Spot(block, Vec3.atBottomCenterOf(block).add(0, 1.6D, 0)));
        }

        @Override
        public UIElement desk(UIElement asking) {
            return Dock.desk().orElse(asking);
        }

        @Override
        public void ping(BlockPos at) {
            ColonyHighlightState.pingBlock(at);
        }
    }

    /** A resident's card: who they are and what they are doing, asked again while it is shown. */
    private static final class Resident implements Dock.Content {
        private final UUID colony;
        private final UUID resident;
        private final int entity;
        private final UIElement holder = Rows.page();
        private Component title;
        private List<Line> lines;
        private int asking = -1;
        private int ticks;

        private Resident(PickedPacket packet) {
            this.colony = packet.colonyId();
            this.resident = packet.id().orElseThrow();
            this.entity = packet.entityId();
            this.title = packet.title();
            this.lines = packet.lines();
            Tokens.name(holder, KEY + "resident");
            draw();
        }

        private void heard(PickedPacket packet) {
            asking = -1;
            if (packet.kind() != PickedPacket.Kind.RESIDENT || packet.entityId() != entity) {
                return;
            }
            title = packet.title();
            if (!packet.lines().equals(lines)) {
                lines = packet.lines();
                draw();
            }
        }

        private void draw() {
            holder.clearAllChildren();
            if (lines.isEmpty()) {
                holder.addChildren(Rows.note(Component.translatable(KEY + "resident.quiet")));
            }
            for (Line line : lines) {
                UIElement row = Rows.row();
                CardLines.of(line, Rows.INK).forEach(row::addChildren);
                holder.addChildren(row);
            }
        }

        @Override
        public Component title() {
            return title;
        }

        @Override
        public UIElement body() {
            return holder;
        }

        @Override
        public float height() {
            return Math.max(1, lines.size()) * (Rows.ROW_HEIGHT - 4) + 8;
        }

        @Override
        public void tick() {
            if (++ticks % RESIDENT_TICKS != 0 || asking >= 0) {
                return;
            }
            asking = ++request;
            PacketDistributor.sendToServer(new PickAtPacket(colony, asking, Optional.empty(), Optional.empty(),
                Optional.of(entity)));
        }

        @Override
        public boolean alive() {
            Minecraft minecraft = Minecraft.getInstance();
            return minecraft.level != null && minecraft.level.getEntity(entity) != null;
        }

        @Override
        public boolean standing() {
            return true;
        }

        @Override
        public Optional<Dock.Spot> stands() {
            var level = Minecraft.getInstance().level;
            var mob = level == null ? null : level.getEntity(entity);
            return mob == null ? Optional.empty() : Optional.of(new Dock.Spot(mob.blockPosition(),
                mob.position().add(0, mob.getBbHeight() + 0.4D, 0)));
        }

        @Override
        public Optional<Runnable> inBook() {
            return Optional.of(() -> BookPages.open(PageKinds.CITIZENS.id(), resident));
        }
    }
}
