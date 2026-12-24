package io.github.izakyl.folkways.core.command.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.client.CardView;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import io.github.izakyl.folkways.core.card.client.CommandButton;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.client.ControlMenus;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * A facility's card in its menu from above: the controls of its control side, drawn small, one to a line, with the
 * command view's hotkeys on its commands and targets picked in the world. What that side tells stands over them, as
 * the facility's mark tells it. A facility served by posts opens its crew commands
 * beside the staffing count.
 */
final class FacilityCard implements UnitWindow.Panel, CardView.Host {
    static final ItemStack ICON = new ItemStack(Items.LEVER);
    static final CardView.Quadrant QUADRANT = new CardView.Quadrant(Card.Side.CONTROL, Card.Face.CONTROL);
    private static final float FRAME_WIDTH = 8;
    static final float TITLE_AND_FRAME = 22 + 22;
    private static final float WAITING = 12 + 5 + 12;
    static final String CREW = "folkways.rts.facility.crew";

    private final UnitWindow owner;
    private UnitSnapshot.Unit unit;
    private CardView view;
    private CommandButton crew;

    FacilityCard(UnitWindow owner, List<UnitSnapshot.Unit> facilities) {
        this.owner = owner;
        this.unit = facilities.size() == 1 && facilities.getFirst().facility().isPresent() ? facilities.getFirst() : null;
        this.view = unit == null ? null : CardView.of(ClientUnits.facilityStatus(unit.id()).orElseGet(this::known),
            this);
        attachCrew();
    }

    boolean refresh(List<UnitSnapshot.Unit> facilities) {
        if (unit == null || facilities.size() != 1 || facilities.getFirst().facility().isEmpty()
            || !unit.id().equals(facilities.getFirst().id())) {
            return false;
        }
        UnitSnapshot.Unit before = unit;
        unit = facilities.getFirst();
        if (posts(before) != posts(unit)) {
            return false;
        }
        // The window also refreshes on camera mode changes, which change the keys with the same status.
        view = view.redraw(ClientUnits.facilityStatus(unit.id()).orElseGet(this::known));
        attachCrew();
        return true;
    }

    /** Whether the facility's card has no controls on its control side, so nothing stands beside it. */
    boolean empty() {
        return unit == null || QUADRANT.of(ClientUnits.facilityStatus(unit.id()).map(CardStatus::card)
            .orElseGet(() -> unit.facility().orElseThrow().card())).isEmpty();
    }

    /** Until the server's status comes, what the selection already says about the facility. */
    private CardStatus known() {
        UnitSnapshot.FacilityUnit facility = unit.facility().orElseThrow();
        return new CardStatus(unit.owner().orElse(new UUID(0, 0)), unit.id(), unit.name(), facility.card(),
            facility.parameters(), facility.triggers(), List.of(), Map.of(), Set.of(), List.of(), Optional.empty(),
            List.of(), Map.of(), List.of(), List.of(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty());
    }

    @Override
    public Component title() {
        return unit != null ? unit.name() : Component.translatable(UnitPanel.KEY + "selected", 0);
    }

    CardView.Activity activity() {
        return view.activity();
    }

    @Override
    public UIElement commands() {
        return view == null ? CardView.waiting(Component.translatable("folkways.rts.facility.waiting")) : view.body();
    }

    /** Keep the staffing count visible while the orders and idle setting share a side menu. */
    private void attachCrew() {
        if (view == null || posts(unit) == 0) {
            return;
        }
        UnitSnapshot.FacilityUnit facility = unit.facility().orElseThrow();
        UUID id = unit.id();
        crew = new CommandButton(new ItemStack(Items.MINECART)).press().menuRow(staffedText(facility)).submenu();
        Tokens.name(crew, CREW);
        CommandButton board = button("board", Items.MINECART, () -> owner.track(ClientUnits.board(id, List.of()), id));
        CommandButton leave = button("disembark", Items.OAK_DOOR, () -> owner.track(ClientUnits.leave(id, -1), id));
        leave.setActive(facility.staffed() > 0);
        CommandButton release = button("release_idle", Items.CLOCK,
            () -> owner.track(ClientUnits.releaseWhenIdle(id, !unit.releaseWhenIdle()), id)).lamp(unit.releaseWhenIdle());
        ControlMenus.choices(id, crew, List.of(board, leave, release));
        view.card().addChildren(crew);
    }

    private static CommandButton button(String name, net.minecraft.world.item.Item icon, Runnable action) {
        String key = CREW + "." + name;
        CommandButton press = new CommandButton(new ItemStack(icon)).press().menuRow(Component.translatable(key));
        Tokens.name(press, key);
        press.style(style -> style.tooltips(Component.translatable(key + ".tip")));
        press.setOnClick(event -> {
            if (event.button == 0 && press.isActive()) {
                ControlMenus.closeChoices();
                action.run();
            }
        });
        return press;
    }

    private static Component staffedText(UnitSnapshot.FacilityUnit facility) {
        return Component.translatable(CREW + ".staffed", facility.staffed(), facility.posts());
    }

    private static int posts(UnitSnapshot.Unit unit) {
        return unit == null ? 0 : unit.facility().map(UnitSnapshot.FacilityUnit::posts).orElse(0);
    }

    @Override
    public float preferredHeight() {
        float crewHeight = crew == null ? 0 : CommandButton.ROW_HEIGHT + 1;
        return (view == null ? WAITING : view.height()) + crewHeight + TITLE_AND_FRAME;
    }

    /**
     * How tall the card's page is by what it holds, once laid out; zero before. The page itself is stretched to the
     * room it was given, so its own height would only tell that room back.
     */
    float naturalHeight() {
        if (view == null) {
            return 0;
        }
        UIElement page = view.card();
        float bottom = 0;
        for (UIElement child : page.getChildren()) {
            if (child.isDisplayed() && child.getSizeHeight() > 0) {
                bottom = Math.max(bottom, child.getPositionY() + child.getSizeHeight() - page.getPositionY());
            }
        }
        // Include the scroll container's insets so one command never needs a scrollbar.
        return bottom > 0 ? bottom + 5 : 0;
    }

    @Override
    public float preferredWidth() {
        float width = view == null ? 130 : view.width();
        if (crew != null) {
            width = Math.max(width, crew.width());
        }
        return Math.max(width, Window.compactTitleWidth(title())) + FRAME_WIDTH;
    }

    @Override
    public boolean press(String token) {
        if (view == null || !token.startsWith("facility.")) {
            return false;
        }
        try {
            return view.press(Integer.parseInt(token.substring("facility.".length())) - 1);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    // ---------------------------------------------------------------- what the command view does for the card

    @Override
    public Optional<CardView.Quadrant> quadrant() {
        return Optional.of(QUADRANT);
    }

    @Override
    public boolean compact() {
        return true;
    }

    @Override
    public KeyMapping key(int slot) {
        // Only the menu worked last answers the keys, so only it wears them.
        return unit != null && ControlMenus.active().filter(unit.id()::equals).isPresent()
            ? CombatKeys.facilityKey(slot) : null;
    }

    @Override
    public boolean picks() {
        return true;
    }

    @Override
    public void pick(int index, Card.Element.Target target) {
        owner.pickFacilityTarget(unit.id(), index, target);
    }

    @Override
    public void ping(BlockPos at) {
        Overhead.lookAt(Vec3.atCenterOf(at));
    }

    @Override
    public UIElement desk(UIElement asking) {
        return ControlMenus.desk().orElseGet(owner::desk);
    }

    @Override
    public void popup(Dialog dialog) {
        owner.popup(dialog);
    }

    @Override
    public void refused(Component reason) {
        owner.host().failed(reason);
    }
}
