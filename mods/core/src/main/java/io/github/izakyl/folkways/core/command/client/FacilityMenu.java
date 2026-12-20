package io.github.izakyl.folkways.core.command.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.card.client.CardView;
import io.github.izakyl.folkways.core.card.client.ClientCards;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import io.github.izakyl.folkways.core.front.client.ControlMenus;
import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/**
 * What a facility's menu from above holds under its card's words: the controls of its card's control side and, for a
 * facility served by posts, its crew. While the menu is open the server tells this client the card's live status, as it
 * does a card window's.
 */
final class FacilityMenu implements ControlMenus.Content {
    private final UnitWindow owner;
    private final UUID id;
    private final Optional<UUID> colony;
    private final UIElement body = new UIElement()
        .layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100).flexGrow(1).flexShrink(1)
            .minHeight(0));
    private UnitSnapshot.Unit unit;
    private FacilityCard card;
    private Object drawn;

    FacilityMenu(UnitWindow owner, UnitSnapshot.Unit unit) {
        this.owner = owner;
        this.id = unit.id();
        this.unit = unit;
        this.colony = unit.owner();
        colony.ifPresent(watched -> ClientCards.watch(watched, id, true));
        redraw();
    }

    // Rebuilt when the facility or what the server last told changes; refreshed in place when it can be.
    private void redraw() {
        Object signature = Arrays.asList(unit, ClientUnits.facilityStatus(id), Overhead.edgeScroll(),
            ControlMenus.active().filter(id::equals).isPresent());
        if (Objects.equals(signature, drawn)) {
            return;
        }
        drawn = signature;
        if (card == null || !card.refresh(List.of(unit))) {
            card = new FacilityCard(owner, List.of(unit));
            body.clearAllChildren();
            body.addChildren(card.commands());
        }
    }

    @Override
    public Component title() {
        return unit.name();
    }

    @Override
    public CardView.Activity activity() {
        return card.activity();
    }

    @Override
    public UIElement body() {
        return body;
    }

    @Override
    public float width() {
        return card.preferredWidth();
    }

    @Override
    public float height() {
        float laid = card.naturalHeight();
        return laid > 0 ? laid : card.preferredHeight() - FacilityCard.TITLE_AND_FRAME + 4;
    }

    @Override
    public void tick() {
        ClientUnits.unit(id).filter(found -> found.kind() == UnitSnapshot.Kind.FACILITY && found.facility().isPresent())
            .ifPresent(found -> unit = found);
        redraw();
    }

    @Override
    public boolean alive() {
        return ClientUnits.snapshot().isEmpty() || ClientUnits.unit(id).filter(UnitWindow::workable).isPresent();
    }

    @Override
    public void closed() {
        colony.ifPresent(watched -> ClientCards.watch(watched, id, false));
    }

    @Override
    public boolean press(String token) {
        return card.press(token);
    }
}
