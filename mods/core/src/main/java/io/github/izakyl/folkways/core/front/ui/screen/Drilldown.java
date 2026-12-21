package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One book page's sub-screens. The root view stays as the page's own content; a press on a drill row swaps the
 * page for a full-height screen with a Back button and a breadcrumb trail above it. The root is put back as it was
 * when the player walks back, and a view built again starts at its top.
 */
final class Drilldown {

    /** One step of the breadcrumb: the name shown, the token it answers to, and where pressing it goes. */
    record Step(Component name, String token, Runnable open) {
    }

    private final UIElement frame = Rows.page();
    private final UIElement bar = Rows.strip();
    private final Button back = new Button();
    private final UIElement crumbs = Rows.strip();
    private final UIElement view = new UIElement();
    private Runnable backAction = () -> {
    };

    Drilldown() {
        frame.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100)
            .flexGrow(1).flexShrink(1).minHeight(0).gapAll(Rows.GAP));

        back.setText(Component.translatable("folkways.action.back"));
        back.layout(layout -> layout.widthAuto().flexShrink(0).height(Rows.ROW_HEIGHT - 4).paddingHorizontal(4));
        back.setOnClick(event -> backAction.run());
        Tokens.name(back, "folkways.book.back");

        crumbs.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
            .flexGrow(1).flexShrink(1).minWidth(0).gapAll(3));
        crumbs.setOverflowVisible(false);

        bar.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
            .height(Rows.ROW_HEIGHT - 2).flexShrink(0).alignItems(AlignItems.CENTER).gapAll(Rows.GAP));
        bar.setOverflowVisible(false);
        bar.addChildren(back, crumbs);
        bar.setDisplay(false);
        Tokens.name(bar, "folkways.book.navigation");

        view.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100)
            .flexGrow(1).flexShrink(1).minHeight(0));
        frame.addChildren(bar, view);
    }

    UIElement frame() {
        return frame;
    }

    /** Shows the page's own view, with no breadcrumb or back button. */
    void showRoot(UIElement root) {
        bar.setDisplay(false);
        backAction = () -> {
        };
        crumbs.clearAllChildren();
        place(root);
    }

    /** Shows a full-page sub-screen under a breadcrumb trail; the trail's last step is the current screen. */
    void show(List<Step> trail, UIElement content) {
        if (trail.isEmpty()) {
            showRoot(content);
            return;
        }
        bar.setDisplay(true);
        Runnable backTo = trail.size() >= 2 ? trail.get(trail.size() - 2).open() : null;
        backAction = backTo == null ? () -> {
        } : backTo;
        crumbs.clearAllChildren();
        for (int index = 0; index < trail.size(); index++) {
            Step step = trail.get(index);
            if (index > 0) {
                Label divider = Rows.value(Component.literal("›"));
                divider.textStyle(style -> style.textColor(Rows.QUIET));
                crumbs.addChildren(divider);
            }
            if (index == trail.size() - 1) {
                Label current = Rows.value(step.name().copy().withStyle(ChatFormatting.BOLD));
                current.setOverflowVisible(false);
                Tokens.name(current, step.token() + ".crumb");
                crumbs.addChildren(current);
            } else {
                Button jump = Rows.wearing();
                jump.layout(layout -> layout.widthAuto().flexShrink(1).minWidth(0).height(Rows.ROW_HEIGHT - 4));
                Label label = Rows.value(step.name());
                label.setOverflowVisible(false);
                jump.addChildren(label);
                Runnable open = step.open();
                if (open != null) {
                    jump.setOnClick(event -> open.run());
                } else {
                    jump.setActive(false);
                }
                Tokens.name(jump, step.token() + ".crumb");
                crumbs.addChildren(jump);
            }
        }
        place(content);
    }

    private void place(UIElement content) {
        List<UIElement> children = view.getChildren();
        if (children.size() == 1 && children.getFirst() == content) {
            return;
        }
        view.clearAllChildren();
        content.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100)
            .flexGrow(1).flexShrink(1).minHeight(0));
        view.addChildren(content);
    }

    /** A row that opens a deeper screen: its icon, name, an optional trailing count, and a chevron. */
    static Button openRow(String token, Component name, Optional<ResourceLocation> icon, Component trailing) {
        Button row = Rows.wearing();
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
            .height(Rows.ROW_HEIGHT - 2).minHeight(Rows.ROW_HEIGHT - 2)
            .flexShrink(1).minWidth(0).alignItems(AlignItems.CENTER)
            .gapAll(Rows.GAP - 1).paddingLeft(2).paddingRight(Rows.GAP));
        row.addClass("folkways_nav");
        row.setOverflowVisible(false);
        icon.ifPresent(item -> row.addChildren(Rows.icon(SettingsPage.iconOf(item))));
        Label title = Rows.name(name);
        title.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        title.setOverflowVisible(false);
        row.addChildren(title);
        if (trailing != null) {
            Label count = Rows.worn(trailing);
            count.textStyle(style -> style.textColor(Rows.QUIET));
            row.addChildren(count);
        }
        Label arrow = Rows.value(Component.literal("›"));
        arrow.textStyle(style -> style.textColor(Rows.QUIET));
        row.addChildren(arrow);
        row.style(style -> style.tooltips(Component.translatable("folkways.action.open")));
        Tokens.name(row, token);
        return row;
    }

    /** A leaf row: its optional icon and name, no chevron, for a press that does something rather than drill down. */
    static Button leafRow(String token, Component name, Optional<ResourceLocation> icon) {
        Button row = Rows.wearing();
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
            .height(Rows.ROW_HEIGHT - 2).minHeight(Rows.ROW_HEIGHT - 2)
            .flexShrink(1).minWidth(0).alignItems(AlignItems.CENTER)
            .gapAll(Rows.GAP - 1).paddingLeft(2).paddingRight(Rows.GAP));
        row.addClass("folkways_nav");
        row.setOverflowVisible(false);
        icon.ifPresent(item -> row.addChildren(Rows.icon(SettingsPage.iconOf(item))));
        Label title = Rows.name(name);
        title.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        title.setOverflowVisible(false);
        row.addChildren(title);
        Tokens.name(row, token);
        return row;
    }
}
