package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Where a window's subject stands, in place of its title: the groups around it, each a link that opens its window, and
 * the name of the subject itself. What is in no group stands under the colony.
 */
final class LevelPath extends UIElement {
    private record Step(Component name, Optional<UUID> opens) {
    }

    // How long the subject's own name may be and still stand whole.
    private static final int OWN = 120;

    private final String token;
    private final Consumer<UUID> open;
    private List<Step> shown = List.of();

    /** {@code open} hears the group pressed, or {@link GroupTree#COLONY} for the colony. */
    LevelPath(String token, Consumer<UUID> open) {
        this.token = token;
        this.open = open;
        layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(3)
            .flexShrink(1).minWidth(0));
        Tokens.name(this, token + "path");
    }

    /** {@code linked} tells whether the colony has a window of its own to open. */
    void show(Component colony, boolean linked, GroupList groups, Optional<UUID> in, Component own) {
        List<Step> steps = new ArrayList<>();
        for (Optional<GroupList.Group> at = in.flatMap(groups::find); at.isPresent()
                && steps.size() < groups.groups().size(); at = at.get().parent().flatMap(groups::find)) {
            steps.addFirst(new Step(Component.literal(at.get().name()), Optional.of(at.get().id())));
        }
        if (steps.isEmpty()) {
            steps.add(new Step(colony, linked ? Optional.of(GroupTree.COLONY) : Optional.empty()));
        }
        steps.add(new Step(own, Optional.empty()));
        lay(steps);
    }

    /** For what stands under nothing. */
    void show(Component own) {
        lay(List.of(new Step(own, Optional.empty())));
    }

    private void lay(List<Step> steps) {
        if (steps.equals(shown)) {
            return;
        }
        shown = steps;
        clearAllChildren();
        Component path = steps.stream().map(Step::name).reduce((left, right) ->
            Component.empty().append(left).append(" / ").append(right)).orElse(Component.empty());
        for (int index = 0; index < steps.size(); index++) {
            boolean last = index == steps.size() - 1;
            Label name = part(steps.get(index).name());
            // The groups around give way before the name of the subject.
            boolean whole = last && Minecraft.getInstance().font.width(steps.get(index).name()) <= OWN;
            name.layout(layout -> layout.flexShrink(whole ? 0 : 1).minWidth(12));
            name.style(style -> style.tooltips(path));
            Tokens.name(name, token + "path." + (last ? "own" : String.valueOf(index)));
            steps.get(index).opens().ifPresent(level -> {
                name.addClass("folkways_link");
                name.textStyle(style -> style.textColor(Inks.LINK));
                name.addEventListener(UIEvents.CLICK, event -> open.accept(level));
            });
            addChildren(name);
            if (!last) {
                Label stroke = part(Component.literal("/"));
                stroke.textStyle(style -> style.textColor(Rows.QUIET));
                addChildren(stroke);
            }
        }
    }

    private static Label part(Component words) {
        Label label = Rows.value(words);
        label.setOverflowVisible(false);
        label.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL).adaptiveWidth(false));
        label.layout(layout -> layout.width(Minecraft.getInstance().font.width(words) + 1).flexShrink(0));
        return label;
    }
}
