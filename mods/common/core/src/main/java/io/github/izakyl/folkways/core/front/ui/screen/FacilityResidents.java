package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * Whom a facility takes, set in place on its card and in force at once. The list unfolds once it is in force. While it
 * is on screen it asks the server anew, so what others change shows too.
 */
public final class FacilityResidents {
    /** The prefix of every element id in here. */
    public static final String TOKEN = "folkways.card.operators.";
    private static final int ASK_TICKS = 20;

    private final UUID colony;
    private final UUID facility;
    private final UIElement element = Rows.page();
    private final UIElement fold = Rows.table();
    private final UIElement names;
    private final AccessPanel panel = new AccessPanel(GroupScope.FACILITY, TOKEN, TOKEN + "resident.", this::open,
        this::send);
    private Optional<Boolean> limited = Optional.empty();
    // Due at once when first shown.
    private int waited = ASK_TICKS;

    public FacilityResidents(UUID colony, UUID facility) {
        this.colony = colony;
        this.facility = facility;
        names = Rows.page().addChildren(panel.finding(), panel.list());
        element.addChildren(panel.summary(), fold, names);
        fold.setDisplay(false);
        names.setDisplay(false);
        Tokens.name(element, TOKEN + "panel");
        element.addEventListener(UIEvents.TICK, event -> tick());
    }

    /** Leaves out the heading, where the section it is shown in has it already. */
    public FacilityResidents untitled() {
        panel.untitled();
        return this;
    }

    public UIElement element() {
        return element;
    }

    private void open(UUID group) {
        LevelWindow.open(element, colony, GroupScope.FACILITY, group);
    }

    private void send(CompoundTag action, Consumer<GroupReply> then) {
        ClientGroups.send(colony, action, then);
    }

    private void tick() {
        if (!panel.limited().equals(limited)) {
            limited = panel.limited();
            limited.ifPresent(this::unfold);
        }
        if (++waited >= ASK_TICKS) {
            ask();
        }
    }

    private void unfold(boolean open) {
        fold.clearAllChildren();
        fold.addChildren(LessonsPage.branch(TOKEN + "names", Component.translatable("folkways.operators.names"),
            Optional.empty(), 0, open, false, names::setDisplay));
        fold.setDisplay(true);
        names.setDisplay(open);
    }

    private void ask() {
        waited = 0;
        CompoundTag asked = NameEditor.action("inspect");
        asked.putUUID("scope", facility);
        ClientGroups.send(colony, asked, reply -> {
            if (reply.ok() && Minecraft.getInstance().level != null) {
                panel.show(reply.detail(), Minecraft.getInstance().level.registryAccess());
            }
        });
    }
}
