package io.github.izakyl.folkways.core.front;

import static io.github.izakyl.folkways.core.front.ForgePanel.message;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import io.github.izakyl.folkways.core.front.ForgePanel.Action;
import io.github.izakyl.folkways.core.front.ForgePanel.Job;
import io.github.izakyl.folkways.core.front.ForgePanel.Request;
import io.github.izakyl.folkways.core.front.ForgePanel.Storage;
import io.github.izakyl.folkways.core.front.ForgePanel.View;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class BookScreen extends ModularUIScreen {
    private static final Component TITLE = Component.translatable("item.folkways_core.colony_book");

    private BookScreen(ModularUI ui) {
        super(ui, TITLE);
    }

    static void show(View view) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !(minecraft.screen instanceof BookScreen)
            && (!view.opening() || minecraft.screen != null)) {
            return;
        }

        UIElement root = new UIElement().addClass("folkways_desk")
            .layout(layout -> layout.width(312).height(224).paddingAll(8).gapAll(3))
            .style(style -> style.background(new ColorRectTexture(Inks.HOVER)));
        root.addChildren(Rows.title(TITLE).addChildren(Rows.spacer(), Rows.value(Component.literal(view.center().toShortString())),
            button("close", Component.literal("×"), 20, () -> minecraft.setScreen(null))));
        if (view.colony().equals(ForgePanel.NONE)) {
            root.addChildren(Rows.spacer(), Rows.text(message("missing")), Rows.note(message("hint")),
                Rows.actions(button("found", message("create"), 110, () ->
                    new Request(view.colony(), false, 0, Action.FOUND, view.center()).send())));
        } else {
            root.addChildren(Rows.strip().addChildren(
                button("storage", message("storage"), 84, () -> read(view, false, 0)),
                button("work", message("work"), 84, () -> read(view, true, 0)),
                Rows.spacer(), button("refresh", Component.translatable("folkways.metrics.refresh"), 64,
                    () -> read(view, view.workforce(), view.page()))));
            if (view.workforce()) {
                root.addChildren(Rows.heading(message(view.jobs().isEmpty() ? "no_workers" : "priorities")));
                for (Job job : view.jobs()) {
                    root.addChildren(job(view, job));
                }
            } else {
                root.addChildren(Rows.heading(message(view.storage().isEmpty() ? "no_storage" : "offhand")));
                for (Storage site : view.storage()) {
                    root.addChildren(storage(view, site));
                }
            }
        }
        UIElement footer = Rows.strip();
        if (!view.warning().isEmpty()) {
            footer.addChildren(Rows.name(message(view.warning())).textStyle(style -> style.textColor(Inks.BAD)));
        }
        footer.addChildren(button("panel", Component.translatable("folkways.panel.title"), 90, () ->
            new Request(view.colony(), false, 0, Action.PANEL, view.center()).send()));
        footer.addChildren(Rows.spacer());
        if (view.page() > 0) {
            footer.addChildren(button("prev", Component.literal("<"), 20,
                () -> read(view, view.workforce(), view.page() - 1)));
        }
        if (view.pages() > 1) {
            footer.addChildren(Rows.value(Component.literal((view.page() + 1) + " / " + view.pages())));
        }
        if (view.page() + 1 < view.pages()) {
            footer.addChildren(button("next", Component.literal(">"), 20,
                () -> read(view, view.workforce(), view.page() + 1)));
        }
        root.addChildren(Rows.spacer(), footer);
        UI ui = UI.of(root, StylesheetManager.MC, ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"));
        minecraft.setScreen(new BookScreen(new ModularUI(ui, minecraft.player)));
    }

    private static void read(View view, boolean workforce, int page) {
        new Request(view.colony(), workforce, page, Action.READ, view.center()).send();
    }

    private static UIElement storage(View view, Storage site) {
        UIElement row = Rows.row().setId("storage." + site.pos().asLong());
        row.addChildren(Rows.value(Component.literal(site.pos().toShortString())));
        if (!site.available()) {
            return row.addChildren(Rows.name(message("offline")));
        }
        if (site.target().isEmpty()) {
            row.addChildren(Rows.name(message("unset")));
        } else {
            row.addChildren(Rows.icon(site.target()), Rows.name(site.target().getHoverName()),
                stock(view, site, Action.LESS, Component.literal("−"), 18),
                Rows.value(Component.literal(Integer.toString(site.target().getCount()))),
                stock(view, site, Action.MORE, Component.literal("+"), 18),
                stock(view, site, Action.CLEAR, message("clear"), 34));
        }
        return row.addChildren(stock(view, site, Action.SET, message("set"), 34));
    }

    private static Button stock(View view, Storage site, Action action, Component text, int width) {
        return button(action.name(), text, width, () ->
            new Request(view.colony(), false, view.page(), action, site.pos()).send());
    }

    private static UIElement job(View view, Job job) {
        UIElement row = Rows.row().setId(job.worker() + "." + job.vocation());
        row.addChildren(Rows.name(job.name().copy().append(" · ").append(job.worker().toString().substring(0, 4))),
            Rows.name(Component.translatable(job.vocation().toLanguageKey("folkways.vocation"))));
        if (job.optional()) {
            row.addChildren(button("allow", message(job.allowed() ? "enabled" : "disabled"), 60, () ->
                new Request(view, job, job.allowed() ? Action.DENY : Action.ALLOW).send()));
        } else {
            row.addChildren(Rows.value(message("mandatory")));
        }
        return row.addChildren(button("priority", Component.literal(Integer.toString(job.priority())), 22, () ->
            new Request(view, job, Action.PRIORITY).send()));
    }

    private static Button button(String id, Component text, int width, Runnable click) {
        Button button = new Button().setText(text).setOnClick(event -> click.run());
        button.setId(id).layout(layout -> layout.width(width).height(20).flexShrink(0));
        return button;
    }
}
