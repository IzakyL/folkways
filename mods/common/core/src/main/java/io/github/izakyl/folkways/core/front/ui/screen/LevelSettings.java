package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Inherited;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.front.api.ui.EitherSwitch;
import io.github.izakyl.folkways.core.front.api.ui.Follow;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Segments;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.api.ui.WorkingHoursEditor;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What one level sets for the residents under it: equipment, the answer to threats and working hours. Each either has a
 * value of its own or follows the level above, named under its {@link Follow} button.
 */
final class LevelSettings {
    static final String KEY = "folkways.level.";
    private static final String FOLLOW = "follow";
    private static final String NONE = "none";

    private final String token;
    private final Consumer<CompoundTag> send;
    private final UIElement page = Rows.page();
    private final Button equipment = new Button();
    private final EitherSwitch engage;
    private final WorkingHoursEditor hours;
    private final Follow equipmentFollow;
    private final Follow engageFollow;
    private final Label unarmed = Rows.note(Component.translatable(KEY + "engage.unarmed"));
    private CompoundTag drawn = new CompoundTag();

    /**
     * {@code token} begins the ids of its elements, {@code jump} opens the level a value is taken from and
     * {@code send} makes a change.
     */
    LevelSettings(String token, Consumer<UUID> jump, Consumer<CompoundTag> send) {
        this.token = token;
        this.send = send;
        equipment.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).height(Segments.HEIGHT));
        Tokens.name(equipment, token + "equipment");
        equipment.setOnClick(event -> pickEquipment(equipment, drawn, false, send));
        equipmentFollow = new Follow(token + "equipment.", following -> sendEquipment(drawn,
            following ? FOLLOW : equipmentKey(drawn), send), () -> jump.accept(above(drawn, "equipment")), equipment);
        engage = new EitherSwitch(token + "engage", Component.translatable(KEY + "engage.flee"),
            Component.translatable(KEY + "engage.engage"), this::pickEngage);
        engageFollow = new Follow(token + "engage.", following -> sendEngage(drawn,
            following ? FOLLOW : engageKey(drawn), send), () -> jump.accept(above(drawn, "engage")), engage, Rows.spacer());
        hours = new WorkingHoursEditor(token + "hours", () -> jump.accept(above(drawn, "hours")),
            chosen -> sendHours(drawn, chosen, send));
        page.addChildren(Rows.heading(Component.translatable(KEY + "equipment")), equipmentFollow,
            Rows.heading(Component.translatable(KEY + "engage")), engageFollow, unarmed,
            Rows.heading(Component.translatable(KEY + "hours")), hours);
    }

    private void pickEngage(boolean fight) {
        // Marked again by what the server answers; a refused or cancelled change leaves the old one standing.
        markEngage();
        sendEngage(drawn, fight ? "engage" : "flee", send);
    }

    private void markEngage() {
        engage.mark(drawn.getBoolean("engage"), false);
        Follow.still(engage, follows(drawn, "engage"));
    }

    /** Where a value is set, in the words of a tooltip. */
    static Component sourceWords(boolean colony, boolean own, UUID from, String fromName) {
        return own ? Component.translatable(KEY + (colony ? "own.colony" : "own"))
            : colony ? Component.translatable(KEY + "default")
            : Component.translatable(KEY + "from", levelName(from, fromName));
    }

    private static Component levelName(UUID level, String name) {
        return level.equals(GroupTree.COLONY) ? Component.translatable(KEY + "colony") : Component.literal(name);
    }

    UIElement page() {
        return page;
    }

    /** The server side: what the level sets, and what holds there from which level. */
    static CompoundTag tag(Colony colony, UUID scope) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", colony.id());
        tag.putUUID("scope", scope);
        ResidentSettings settings = ResidentSettings.read(colony);
        ResidentSettings.Level own = settings.own(scope);
        UUID above = ResidentGroups.read(colony).above(scope);
        settings.equipment(scope).value().flatMap(EquipmentProfiles.of(colony)::get).ifPresent(profile -> {
            tag.putUUID("equipment", profile.id());
            tag.putString("equipment_name", profile.name());
        });
        told(tag, colony, "equipment", own.equipment().isPresent(), settings.equipment(above));
        tag.putBoolean("engage", settings.engage(scope).value());
        told(tag, colony, "engage", own.engage().isPresent(), settings.engage(above));
        Inherited<WorkingHours> followed = settings.hours(above);
        tag.put("hours", settings.hours(scope).value().save());
        tag.put("hours_followed", followed.value().save());
        told(tag, colony, "hours", own.hours().isPresent(), followed);
        return tag;
    }

    /** The profiles to choose from, sent once beside all the levels. */
    static ListTag profiles(Colony colony) {
        ListTag list = new ListTag();
        for (EquipmentProfile profile : EquipmentProfiles.of(colony).all()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("id", profile.id());
            row.putString("name", profile.name());
            list.add(row);
        }
        return list;
    }

    // Whether the level sets this itself, and which level above it does or would follow.
    private static void told(CompoundTag tag, Colony colony, String key, boolean own, Inherited<?> followed) {
        tag.putBoolean(key + "_own", own);
        tag.putUUID(key + "_above", followed.from());
        tag.putString(key + "_above_name", ResidentGroups.read(colony).path(followed.from()));
    }

    void show(CompoundTag tag) {
        if (tag.equals(drawn) || !tag.hasUUID("scope")) {
            return;
        }
        drawn = tag;
        equipment.setText(equipmentWords(tag));
        Follow.still(equipment, follows(tag, "equipment"));
        follow(equipmentFollow, tag, "equipment");
        markEngage();
        follow(engageFollow, tag, "engage");
        unarmed.setDisplay(unarmed(tag));
        showHours(hours, tag, WorkingHours.read(tag.getCompound("hours")), follows(tag, "hours"));
    }

    private static void follow(Follow follow, CompoundTag tag, String key) {
        if (colony(tag)) {
            follow.hide();
        } else {
            follow.show(follows(tag, key), aboveName(tag, key));
        }
    }

    private static void showHours(WorkingHoursEditor editor, CompoundTag tag, WorkingHours held, boolean following) {
        editor.sync(following ? WorkingHours.INHERIT : held, WorkingHours.read(tag.getCompound("hours_followed")),
            colony(tag) ? null : aboveName(tag, "hours"));
    }

    private static boolean follows(CompoundTag tag, String key) {
        return !colony(tag) && !tag.getBoolean(key + "_own");
    }

    private static UUID above(CompoundTag tag, String key) {
        return tag.getUUID(key + "_above");
    }

    private static Component aboveName(CompoundTag tag, String key) {
        return levelName(above(tag, key), tag.getString(key + "_above_name"));
    }

    static Component equipmentWords(CompoundTag tag) {
        return tag.hasUUID("equipment") ? Component.literal(tag.getString("equipment_name"))
            : Component.translatable(KEY + "equipment.none");
    }

    static Component engageWords(CompoundTag tag) {
        return Component.translatable(KEY + (tag.getBoolean("engage") ? "engage.engage" : "engage.flee"));
    }

    /** Which level the value in effect is taken from, unless it is the level's own or nobody's. */
    static Optional<UUID> followed(CompoundTag tag, String key) {
        return !tag.contains(key + "_own") || !follows(tag, key) ? Optional.empty() : Optional.of(above(tag, key));
    }

    /** What a table cell says when pointed at: the value, where it is set and how to change it. */
    static Component[] tips(CompoundTag tag, String key, Component value) {
        List<Component> tips = new ArrayList<>();
        tips.add(Component.translatable(KEY + key).append(": ").append(value));
        tips.add(source(tag, key));
        if (key.equals("engage") && unarmed(tag)) {
            tips.add(Component.translatable(KEY + "engage.unarmed"));
        }
        tips.add(Component.translatable(KEY + (colony(tag) ? "cell.tip.colony" : "cell.tip"))
            .withStyle(ChatFormatting.GRAY));
        return tips.toArray(Component[]::new);
    }

    // Without a profile there is nothing to fight with, whatever is chosen.
    private static boolean unarmed(CompoundTag tag) {
        return tag.getBoolean("engage") && !tag.hasUUID("equipment");
    }

    /** Where the value in effect is set. */
    private static Component source(CompoundTag tag, String key) {
        return sourceWords(colony(tag), tag.getBoolean(key + "_own"), above(tag, key), tag.getString(key + "_above_name"));
    }

    static boolean colony(CompoundTag tag) {
        return tag.getUUID("scope").equals(GroupTree.COLONY);
    }

    private static String engageKey(CompoundTag tag) {
        return tag.getBoolean("engage") ? "engage" : "flee";
    }

    // Following, as one choice among others in a table with no room for the button.
    private static Picker.Row followRow(CompoundTag level, String key) {
        return new Picker.Row(FOLLOW, Component.translatable(KEY + "from", aboveName(level, key)), ItemStack.EMPTY);
    }

    static void pickEngage(UIElement host, CompoundTag level, Consumer<CompoundTag> send) {
        List<Picker.Row> rows = new ArrayList<>();
        if (!colony(level)) {
            rows.add(followRow(level, "engage"));
        }
        for (String key : List.of("engage", "flee")) {
            rows.add(new Picker.Row(key, Component.translatable(KEY + "engage." + key), ItemStack.EMPTY));
        }
        Picker.open(host, Component.translatable(KEY + "engage"), rows,
            follows(level, "engage") ? FOLLOW : engageKey(level), choice -> sendEngage(level, choice, send));
    }

    private static void sendEngage(CompoundTag level, String choice, Consumer<CompoundTag> send) {
        CompoundTag value = new CompoundTag();
        value.putBoolean("engage", choice.equals("engage"));
        send.accept(action(level, "engage", choice.equals(FOLLOW) ? Optional.empty() : Optional.of(value)));
    }

    static void pickEquipment(UIElement host, CompoundTag level, Consumer<CompoundTag> send) {
        pickEquipment(host, level, !colony(level), send);
    }

    private static void pickEquipment(UIElement host, CompoundTag level, boolean follows,
            Consumer<CompoundTag> send) {
        List<Picker.Row> rows = new ArrayList<>();
        if (follows) {
            rows.add(followRow(level, "equipment"));
        }
        rows.add(new Picker.Row(NONE, Component.translatable(KEY + "equipment.none.pick"), new ItemStack(Items.BARRIER)));
        for (Tag each : level.getList("profiles", Tag.TAG_COMPOUND)) {
            CompoundTag profile = (CompoundTag) each;
            rows.add(new Picker.Row(profile.getUUID("id").toString(), Component.literal(profile.getString("name")),
                new ItemStack(Items.IRON_CHESTPLATE)));
        }
        Picker.open(host, Component.translatable(KEY + "equipment"), rows,
            follows && follows(level, "equipment") ? FOLLOW : equipmentKey(level),
            choice -> sendEquipment(level, choice, send));
    }

    private static String equipmentKey(CompoundTag level) {
        return level.hasUUID("equipment") ? level.getUUID("equipment").toString() : NONE;
    }

    private static void sendEquipment(CompoundTag level, String choice, Consumer<CompoundTag> send) {
        CompoundTag value = new CompoundTag();
        if (!choice.equals(NONE) && !choice.equals(FOLLOW)) {
            value.putUUID("profile", UUID.fromString(choice));
        }
        send.accept(action(level, "equipment", choice.equals(FOLLOW) ? Optional.empty() : Optional.of(value)));
    }

    /** The hours in a small window of their own, for a table with no room to drag them in. */
    static void pickHours(UIElement host, CompoundTag level, Consumer<CompoundTag> send) {
        String token = "folkways.resident.settings.hours.window";
        Dialog dialog = new Dialog();
        WorkingHoursEditor[] editor = new WorkingHoursEditor[1];
        // Nothing tells this window what the server made of a change, so it shows what was sent.
        editor[0] = new WorkingHoursEditor(token, null, chosen -> {
            sendHours(level, chosen, send);
            showHours(editor[0], level, chosen, chosen.equals(WorkingHours.INHERIT));
        });
        showHours(editor[0], level, WorkingHours.read(level.getCompound("hours")), follows(level, "hours"));
        dialog.titleBar.addChildren(new Label().setText(Component.translatable(KEY + "hours"))
            .textStyle(style -> style.textAlignVertical(Vertical.CENTER)
                .textAlignHorizontal(Horizontal.CENTER).adaptiveWidth(true)));
        UIElement page = Rows.page().addChildren(editor[0]);
        page.addClass(DeskTextures.FORM);
        dialog.addContent(page);
        Button close = new Button().setText(Component.translatable("folkways.action.close"))
            .setOnClick(event -> dialog.close());
        Tokens.name(close, token + ".close");
        dialog.addButton(close);
        Tokens.name(dialog, token);
        Picker.show(dialog, host, 230, 136);
    }

    private static void sendHours(CompoundTag level, WorkingHours chosen, Consumer<CompoundTag> send) {
        send.accept(action(level, "hours",
            chosen.equals(WorkingHours.INHERIT) ? Optional.empty() : Optional.of(chosen.save())));
    }

    /** Has the level follow the one above it in this setting again. */
    static void follow(CompoundTag level, String key, Consumer<CompoundTag> send) {
        if (level.getBoolean(key + "_own")) {
            send.accept(action(level, key, Optional.empty()));
        }
    }

    private static CompoundTag action(CompoundTag level, String key, Optional<CompoundTag> value) {
        CompoundTag tag = NameEditor.action("setting");
        tag.putUUID("scope", level.getUUID("scope"));
        tag.putString("key", key);
        value.ifPresent(chosen -> tag.put("value", chosen));
        return tag;
    }
}
