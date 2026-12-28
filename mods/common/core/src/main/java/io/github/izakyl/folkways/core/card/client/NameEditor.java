package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.ItemPicker;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * The small window a facility or a new group is named in: its icon, its name and the group it is in. A facility
 * left without a name goes by its own again; a group must have one. Nothing changes until it is saved, and a refused
 * change keeps the window open and says so.
 */
public final class NameEditor {
    public static final String TOKEN = "folkways.groups.editor";
    private static final String KEY = "folkways.groups.";
    private static final float WIDTH = 230;

    private final UUID colony;
    private final boolean draft;
    private final @Nullable UUID facility;
    private final ResourceLocation plainIcon;
    private final Optional<UUID> startedIn;
    private Optional<ResourceLocation> icon;
    private Optional<UUID> in;
    private GroupList groups;
    private boolean sending;

    private final Dialog dialog = new Dialog();
    private final TextField name = new TextField();
    private final Button face = Rows.act();
    private final Button plain = new Button().setText("↺");
    private final Button place = new Button();
    private final Label refused = Rows.note(Component.translatable(KEY + "refused"));

    private NameEditor(UUID colony, boolean draft, @Nullable UUID facility, ResourceLocation plainIcon,
            Optional<ResourceLocation> icon, Optional<UUID> in, GroupList groups) {
        this.colony = colony;
        this.draft = draft;
        this.facility = facility;
        this.plainIcon = plainIcon;
        this.icon = icon;
        this.in = in;
        this.startedIn = in;
        this.groups = groups;
    }

    /** Opens the window on a facility, from its card. */
    public static Dialog facility(UIElement host, UUID colony, UUID facility, CardStatus.Identity identity) {
        NameEditor editor = new NameEditor(colony, false, facility,
            identity.icon().isPresent() ? GroupList.ICON : identity.shownIcon(), identity.icon(), identity.group(),
            GroupList.NONE);
        // The groups to pick from come by themselves; until they do, the one it is in is told by its path alone.
        editor.place.setActive(false);
        editor.place.setText(identity.group().isPresent() ? Component.literal(identity.groupPath())
            : Component.translatable(KEY + "none"));
        CompoundTag asked = action("list");
        ClientGroups.send(colony, asked, reply -> {
            editor.groups = GroupList.parse(reply.scope(), reply.groups());
            editor.place.setActive(true);
            editor.wearPlace();
        });
        return editor.open(host, Component.translatable(KEY + "edit.facility"), identity.name().orElse(""),
            identity.defaultTitle());
    }

    /**
     * Opens the window on a new group, inside {@code parent} unless the player picks another; {@code draft} has it wait
     * with the player's other changes.
     */
    public static Dialog group(UIElement host, boolean draft, UUID colony, GroupList groups, Optional<UUID> parent) {
        NameEditor editor = new NameEditor(colony, draft, null, GroupList.ICON, Optional.empty(), parent, groups);
        editor.wearPlace();
        return editor.open(host, Component.translatable(KEY + "new"), "", Component.translatable(KEY + "name.hint"));
    }

    /** An action on the colony's groups, for {@link ClientGroups#send}. */
    public static CompoundTag action(String op) {
        CompoundTag tag = new CompoundTag();
        tag.putString("op", op);
        return tag;
    }

    /** Puts these facilities in a group, or in none. */
    public static CompoundTag assign(Iterable<UUID> facilities, Optional<UUID> group) {
        return assign(GroupScope.FACILITY, facilities, group);
    }

    public static CompoundTag assign(GroupScope scope, Iterable<UUID> members, Optional<UUID> group) {
        CompoundTag tag = action("assign");
        ListTag list = new ListTag();
        for (UUID member : members) {
            CompoundTag one = new CompoundTag();
            one.putUUID("id", member);
            list.add(one);
        }
        tag.put(scope.members(), list);
        group.ifPresent(id -> tag.putUUID("group", id));
        return tag;
    }

    /** Puts a group inside another, or at the top level. */
    public static CompoundTag moved(GroupList.Group group, Optional<UUID> parent) {
        return edited(group.id(), group.name(), group.icon(), parent);
    }

    public static CompoundTag edited(UUID group, String name, Optional<ResourceLocation> icon, Optional<UUID> parent) {
        CompoundTag tag = action("edit");
        tag.putUUID("group", group);
        tag.putString("name", name);
        icon.ifPresent(id -> tag.putString("icon", id.toString()));
        parent.ifPresent(id -> tag.putUUID("parent", id));
        return tag;
    }

    private Dialog open(UIElement host, Component title, String typed, Component hint) {
        name.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        name.setTextRegexValidator(".{0," + GroupTree.MAX_NAME + "}");
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(hint)));
        name.setText(typed);
        name.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                event.stopPropagation();
                save();
            }
        });
        Tokens.name(name, TOKEN + ".name");
        face.style(style -> style.tooltips(Component.translatable(KEY + "icon")));
        face.setOnClick(event -> ItemPicker.one(face, Component.translatable(KEY + "icon"), icon.orElse(null), false,
            picked -> {
                icon = Optional.of(picked);
                wearIcon();
            }));
        Tokens.name(face, TOKEN + ".icon");
        plain.layout(layout -> layout.width(Rows.ACT_SIZE).height(Rows.ACT_SIZE).flexShrink(0).paddingAll(0));
        plain.style(style -> style.tooltips(Component.translatable(KEY + "icon.reset")));
        plain.setOnClick(event -> {
            icon = Optional.empty();
            wearIcon();
        });
        Tokens.name(plain, TOKEN + ".icon.reset");
        wearIcon();
        place.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).height(Rows.ACT_SIZE));
        place.setOnClick(event -> Picker.open(place, Component.translatable(KEY + inKey()),
            groups.choices(noneWords()),
            in.map(UUID::toString).orElse(GroupList.TOP), key -> {
                in = GroupList.picked(key);
                wearPlace();
            }));
        Tokens.name(place, TOKEN + ".in");
        refused.textStyle(style -> style.textColor(Inks.BAD));
        refused.setDisplay(false);
        Tokens.name(refused, TOKEN + ".refused");

        Label caption = Rows.value(Component.translatable(KEY + inKey()));
        caption.layout(layout -> layout.flexShrink(0));
        UIElement page = Rows.page().addChildren(
            Rows.strip().addChildren(face, plain, name),
            Rows.strip().addChildren(caption, place),
            refused);
        float height = 100;
        if (facility != null) {
            page.addChildren(Rows.note(Component.translatable(KEY + "name.default", hint)));
            height += 14;
        }
        dialog.titleBar.addChildren(new Label().setText(title)
            .textStyle(style -> style.textAlignVertical(Vertical.CENTER)
                .textAlignHorizontal(Horizontal.CENTER).adaptiveWidth(true)));
        page.addClass(DeskTextures.FORM);
        dialog.addContent(page);
        Button cancel = new Button().setText(Component.translatable("folkways.action.cancel"))
            .setOnClick(event -> dialog.close());
        cancel.addClass("__cancel-button__");
        Tokens.name(cancel, TOKEN + ".cancel");
        Button save = new Button().setText(Component.translatable(facility == null ? KEY + "create" : KEY + "save")).setOnClick(event -> save());
        Tokens.name(save, TOKEN + ".save");
        dialog.addButton(cancel);
        dialog.addButton(save);
        dialog.setClickOutsideClose(false);
        Tokens.name(dialog, TOKEN);
        return Picker.show(dialog, host, WIDTH, height);
    }

    private String inKey() {
        return facility == null ? "parent" : "in";
    }

    private Component noneWords() {
        return Component.translatable(KEY + (facility == null ? "top" : "none"));
    }

    private void wearIcon() {
        face.clearAllChildren();
        face.addChildren(Rows.actIcon(GroupList.stack(icon.orElse(plainIcon))));
        plain.setDisplay(icon.isPresent());
    }

    private void wearPlace() {
        place.setText(in.<Component>map(id -> Component.literal(groups.path(id))).orElseGet(this::noneWords));
    }

    private void save() {
        if (sending) {
            return;
        }
        CompoundTag tag = action(facility != null ? "label" : "create");
        String typed = name.getValue().trim();
        if (facility != null) {
            tag.putUUID("facility", facility);
            if (!typed.isEmpty()) {
                tag.putString("name", typed);
            }
        } else {
            tag.putString("name", typed);
            in.ifPresent(id -> tag.putUUID("parent", id));
        }
        icon.ifPresent(id -> tag.putString("icon", id.toString()));
        // In another group, or none, other settings hold for it.
        if (facility == null || in.equals(startedIn)) {
            save(tag);
        } else {
            GroupEffects.confirm(place, colony, groups.scope(),
                assign(List.of(facility), in), () -> save(tag));
        }
    }

    private void save(CompoundTag tag) {
        send(tag, () -> {
            if (facility != null && !in.equals(startedIn)) {
                send(assign(List.of(facility), in), dialog::close);
            } else {
                dialog.close();
            }
        });
    }

    private void send(CompoundTag tag, Runnable done) {
        sending = true;
        refused.setDisplay(false);
        ClientGroups.send(colony, groups.scope(), draft, tag, reply -> {
            sending = false;
            if (reply.ok()) {
                done.run();
            } else {
                refused.setDisplay(true);
            }
        });
    }
}
