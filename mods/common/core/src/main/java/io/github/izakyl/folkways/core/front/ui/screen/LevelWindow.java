package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.card.client.GroupEffects;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.ItemPicker;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * The window on one group of residents or facilities, or on the whole colony: its name, icon and place among the
 * groups, and what it sets for those in it. Every level has a window of its own, so that following a link puts another
 * over the one it is in; opened again, it comes to the front. It asks the server anew while it is open. In the book
 * its changes wait in the draft, anywhere else each is made at once, after the player has seen what it does.
 */
final class LevelWindow {
    private static final String KEY = "folkways.groups.";
    private static final String TOKEN = "folkways.level.";
    private static final float WIDTH = Rows.CONTENT_WIDTH + 20;
    private static final float HEIGHT = 300;
    private static final int ASK_TICKS = 20;

    private final UUID colony;
    private final GroupScope side;
    private final UUID scope;
    private final Optional<BookDraft> draft;
    private final Pane window;
    private final String token;

    private final UIElement body = Rows.page();
    private final LevelPath path;
    private final Button face = Rows.act();
    private final Button plain = new Button().setText("↺");
    private final TextField name = new TextField();
    private final Button place = new Button();
    private final Label refused = Rows.note(Component.empty());
    private final AccessPanel access;
    private final LevelSettings settings;

    private GroupList groups = GroupList.NONE;
    private String filled = "";
    private long asked;
    // Due at once when first shown.
    private int waited = ASK_TICKS;

    /** Opens the window on a level, over the one {@code from} is in. */
    static void open(UIElement from, UUID colony, GroupScope side, UUID scope) {
        String id = "level." + side.name().toLowerCase(Locale.ROOT) + "." + word(scope);
        Optional<Desk> around = Desk.around(from);
        if (around.isEmpty()) {
            // Docked beside the view from above, a card has no desk to put another window on.
            LonePanels.open(id, Component.empty(), WIDTH, HEIGHT, pane ->
                new LevelWindow(pane, Optional.empty(), colony, side, scope).body);
            return;
        }
        Desk desk = around.get();
        Optional<Window> standing = desk.find(id);
        if (standing.isPresent()) {
            standing.get().raise();
            return;
        }
        Window window = desk.add(Window.of(id, Component.empty(), 0, 0, WIDTH, HEIGHT, 200, 140)).passing();
        desk.windowOf(from).ifPresent(window::beside);
        window.setOnClose(() -> desk.remove(window));
        window.body().addChildren(new LevelWindow(window, desk.draft(), colony, side, scope).body);
        window.open();
    }

    private static String word(UUID scope) {
        return scope.equals(GroupTree.COLONY) ? "colony" : scope.toString();
    }

    private LevelWindow(Pane window, Optional<BookDraft> draft, UUID colony, GroupScope side, UUID scope) {
        this.window = window;
        this.draft = draft;
        this.colony = colony;
        this.side = side;
        this.scope = scope;
        token = TOKEN + word(scope) + ".";
        path = new LevelPath(token, this::jump);
        if (window instanceof Window framed) {
            framed.lead(path);
        }
        access = new AccessPanel(side, token + "access.", token + "member.", this::jump, this::send);
        settings = new LevelSettings(token + "settings.", this::jump, action -> send(action, reply -> ask()));
        refused.textStyle(style -> style.textColor(Inks.BAD));
        refused.setDisplay(false);
        Tokens.name(refused, token + "refused");
        if (!scope.equals(GroupTree.COLONY)) {
            body.addChildren(naming(), placing(), acts());
        }
        body.addChildren(refused);
        UIElement list = Rows.page().addChildren(access.summary(), access.finding(), access.list());
        if (side == GroupScope.RESIDENT) {
            Tabs tabs = new Tabs(token + "tab.");
            tabs.add("settings", Component.translatable("folkways.resident.detail.settings"), settings.page());
            tabs.add("facilities", Component.translatable("folkways.resident.detail.facilities"), list);
            tabs.select(0);
            body.addChildren(tabs.strip(), tabs.content());
        } else {
            ScrollerView scroller = Rows.fills(Rows.box());
            scroller.addScrollViewChild(list);
            body.addChildren(scroller);
        }
        body.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        body.addEventListener(UIEvents.TICK, event -> {
            if (++waited >= ASK_TICKS || draft.isPresent() && draft.get().version() != asked) {
                ask();
            }
        });
        Tokens.name(body, token + "page");
    }

    private UIElement naming() {
        face.style(style -> style.tooltips(Component.translatable(KEY + "icon")));
        face.setOnClick(event -> group().ifPresent(group -> ItemPicker.one(face, Component.translatable(KEY + "icon"),
            group.icon().orElse(null), false, picked -> edit(group.name(), Optional.of(picked), group.parent()))));
        Tokens.name(face, token + "icon");
        plain.layout(layout -> layout.width(Rows.ACT_SIZE).height(Rows.ACT_SIZE).flexShrink(0).paddingAll(0));
        plain.style(style -> style.tooltips(Component.translatable(KEY + "icon.reset")));
        plain.setOnClick(event -> group().ifPresent(group -> edit(group.name(), Optional.empty(), group.parent())));
        plain.setDisplay(false);
        Tokens.name(plain, token + "icon.reset");
        name.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        name.setTextRegexValidator(".{0," + GroupTree.MAX_NAME + "}");
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(Component.translatable(KEY + "name.hint"))));
        name.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                event.stopPropagation();
                rename();
            }
        });
        Tokens.name(name, token + "name");
        Button rename = new Button().setText(Component.translatable("folkways.action.rename"))
            .setOnClick(event -> rename());
        rename.layout(layout -> layout.flexShrink(0));
        Tokens.name(rename, token + "rename");
        return Rows.strip().addChildren(face, plain, name, rename);
    }

    private UIElement placing() {
        Label caption = Rows.value(Component.translatable(KEY + "parent"));
        caption.layout(layout -> layout.flexShrink(0));
        place.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).height(Rows.ACT_SIZE));
        // A group cannot go into itself or into one it holds.
        place.setOnClick(event -> group().ifPresent(group -> Picker.open(place, Component.translatable(KEY + "parent"),
            new GroupList(side, groups.groups().stream().filter(one -> !groups.within(one.id(), scope)).toList())
                .choices(Component.translatable(KEY + "top")),
            group.parent().map(UUID::toString).orElse(GroupList.TOP),
            key -> edit(group.name(), group.icon(), GroupList.picked(key)))));
        Tokens.name(place, token + "parent");
        return Rows.strip().addChildren(caption, place);
    }

    private UIElement acts() {
        Button make = new Button().setText(Component.translatable(KEY + "new.child"));
        make.layout(layout -> layout.flexShrink(0));
        make.setOnClick(event -> NameEditor.group(make, draft.isPresent(), colony, groups, Optional.of(scope)));
        Tokens.name(make, token + "new");
        Button delete = new Button().setText(Component.translatable(KEY + "delete"));
        delete.addClass("folkways_danger");
        delete.layout(layout -> layout.flexShrink(0));
        delete.style(style -> style.tooltips(Component.translatable(KEY + "delete.tip")));
        delete.setOnClick(event -> delete());
        Tokens.name(delete, token + "delete");
        return Rows.strip().addChildren(make, Rows.spacer(), delete);
    }

    private Optional<GroupList.Group> group() {
        return groups.find(scope);
    }

    private void jump(UUID level) {
        open(body, colony, side, level);
    }

    private void rename() {
        String typed = name.getValue().trim();
        group().filter(group -> !group.name().equals(typed))
            .ifPresent(group -> edit(typed, group.icon(), group.parent()));
    }

    private void edit(String name, Optional<ResourceLocation> icon, Optional<UUID> parent) {
        send(NameEditor.edited(scope, name, icon, parent), reply -> told(reply, "refused"));
    }

    private void delete() {
        CompoundTag action = NameEditor.action("delete");
        action.putUUID("group", scope);
        Consumer<GroupReply> then = reply -> told(reply, "delete.refused");
        if (draft.isPresent()) {
            send(action, then);
            return;
        }
        GroupEffects.warn(body, colony, side, action,
            Component.translatable(KEY + "delete.title", group().map(GroupList.Group::name).orElse("")),
            Component.translatable(KEY + "delete.tip"), Component.translatable(KEY + "delete"),
            () -> ClientGroups.send(colony, side, false, action, then));
    }

    private void told(GroupReply reply, String otherwise) {
        refused.setText(Component.translatable(KEY + otherwise));
        refused.setDisplay(!reply.ok());
        ask();
    }

    private void send(CompoundTag action, Consumer<GroupReply> then) {
        if (draft.isPresent()) {
            ClientGroups.send(colony, side, true, action, then);
        } else {
            GroupEffects.confirm(body, colony, side, action,
                () -> ClientGroups.send(colony, side, false, action, then));
        }
    }

    private void ask() {
        waited = 0;
        asked = draft.map(BookDraft::version).orElse(0L);
        CompoundTag asking = NameEditor.action("inspect");
        asking.putUUID("scope", scope);
        ClientGroups.send(colony, side, draft.isPresent(), asking, reply -> {
            if (Minecraft.getInstance().level == null || !window.isOpen()) {
                return;
            }
            // Deleted since, here or by somebody else.
            if (!reply.ok()) {
                window.close();
                return;
            }
            show(reply);
        });
    }

    private void show(GroupReply reply) {
        var registries = Minecraft.getInstance().level.registryAccess();
        CompoundTag told = reply.detail();
        groups = GroupList.parse(side, reply.groups());
        access.show(told, registries);
        if (side == GroupScope.RESIDENT) {
            settings.show(told.getCompound(LevelTag.SETTINGS));
        }
        if (scope.equals(GroupTree.COLONY)) {
            path.show(Component.translatable("folkways.level.colony"));
            return;
        }
        group().ifPresent(group -> {
            path.show(Objects.requireNonNull(Pages.readText(registries, told.get(LevelTag.COLONY))),
                side == GroupScope.RESIDENT, groups, group.parent(), Component.literal(group.name()));
            face.clearAllChildren();
            face.addChildren(Rows.actIcon(GroupList.stack(group.shownIcon())));
            plain.setDisplay(group.icon().isPresent());
            place.setText(group.parent().<Component>map(id -> Component.literal(groups.path(id)))
                .orElseGet(() -> Component.translatable(KEY + "top")));
            if (!group.name().equals(filled)) {
                filled = group.name();
                name.setText(filled);
            }
        });
    }

    /** Pages of a window behind buttons in a row. */
    static final class Tabs {
        private final String token;
        private final UIElement strip = Rows.strip();
        private final UIElement content = Rows.fills(Rows.page());
        private final List<Button> buttons = new ArrayList<>();
        private final List<UIElement> pages = new ArrayList<>();

        Tabs(String token) {
            this.token = token;
            strip.layout(layout -> layout.gapAll(2));
        }

        UIElement strip() {
            return strip;
        }

        UIElement content() {
            return content;
        }

        void add(String key, Component title, UIElement page) {
            int index = buttons.size();
            Button tab = new Button().setText(title);
            tab.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
            tab.setOnClick(event -> select(index));
            Tokens.name(tab, token + key);
            ScrollerView scroll = Rows.fills(Rows.box());
            scroll.addScrollViewChild(page);
            buttons.add(tab);
            pages.add(scroll);
            strip.addChildren(tab);
            content.addChildren(scroll);
        }

        void select(int chosen) {
            for (int index = 0; index < buttons.size(); index++) {
                pages.get(index).setDisplay(index == chosen);
                if (index == chosen) {
                    buttons.get(index).addClass("folkways_chosen");
                } else {
                    buttons.get(index).removeClass("folkways_chosen");
                }
            }
        }
    }
}
