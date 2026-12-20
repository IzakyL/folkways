package io.github.izakyl.folkways.vanilla.person.living;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class LivingInlay implements Inlay {

    private static final ResourceLocation INHERIT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "inherit");

    private static final int GOOD = Inks.GOOD;
    private static final int BAD = Inks.BAD;
    private static final int NEUTRAL = Inks.BUSY;
    private static final int CAPTION_WIDTH = 56;
    private static final int METER_WIDTH = 90;

    @Override
    public UIElement build(Nook nook) {
        UIElement page = Rows.page();
        Tokens.name(page, "folkways.resident.living");
        page.setDisplay(false);
        // Resolve the authorised selection again, in case it changed while the picker was open.
        Picker.Asking shifts = new Picker.Asking(page, (resident, choice) -> nook.subject()
            .filter(body -> body.id().toString().equals(resident))
            .ifPresent(body -> LivingContent.setShift(body, choice.equals(INHERIT) ? Optional.empty() : Optional.of(choice))));
        page.addSyncValue(DataBindingBuilder.tagS2C(() -> nook.subject()
                .map(LivingContent::reading).orElseGet(CompoundTag::new))
            .onSyncReceived(tag -> {
                CompoundTag read = tag instanceof CompoundTag compound ? compound : new CompoundTag();
                page.setDisplay(read.contains("mood"));
                page.clearAllChildren();
                if (read.contains("mood")) {
                    page.addChildren(shiftRow(read, shifts));
                    show(page, read);
                }
            }).build().getSyncValue());
        return page;
    }

    private static UIElement shiftRow(CompoundTag read, Picker.Asking shifts) {
        Component inherited = Component.translatable(read.getBoolean("profileShift")
            ? "folkways.resident.shift.profile" : "folkways.resident.shift.inherit",
            Picker.labelOf(ResourceLocation.parse(read.getString("defaultShift"))));
        String selected = read.getString("shift");
        ResourceLocation current = selected.isEmpty() ? INHERIT : ResourceLocation.parse(selected);
        Button button = new Button().setText(current.equals(INHERIT) ? inherited : Picker.labelOf(current));
        Tokens.name(button, "folkways.resident.shift");
        button.setOnClick(event -> {
            List<Picker.Row> rows = new ArrayList<>();
            rows.add(new Picker.Row(INHERIT.toString(), inherited, ItemStack.EMPTY));
            for (ResourceLocation option : LivingContent.SHIFT.options()) {
                rows.add(new Picker.Row(option.toString(), Picker.labelOf(option), ItemStack.EMPTY));
            }
            Picker.open(button, "folkways.resident.shift", rows, current.toString(),
                key -> shifts.ask(read.getString("resident"), ResourceLocation.parse(key)));
        });
        return Rows.strip().addChildren(caption("folkways.resident.shift"), button);
    }

    private static void show(UIElement page, CompoundTag read) {
        var registry = Minecraft.getInstance().level.registryAccess();
        double mood = read.getDouble("mood");
        UIElement meter = Rows.meter();
        Rows.meterFill(meter, (float) mood, mood < 40 ? BAD : mood >= 70 ? GOOD : NEUTRAL);
        Tokens.name(meter, "folkways.resident.mood");
        meter.layout(layout -> layout.width(METER_WIDTH).flexGrow(0).flexShrink(0));
        page.addChildren(Rows.heading(Component.translatable("folkways.mood.title")),
            Rows.strip().addChildren(caption("folkways.mood.title"), meter,
                Rows.value(Component.literal(Long.toString(Math.round(mood)))),
                Rows.value(Component.translatable("folkways.mood.work_speed", String.format(Locale.ROOT, "%.2f", read.getDouble("speed"))))));
        int fatigue = read.getInt("fatigue");
        UIElement tired = Rows.meter();
        Rows.meterFill(tired, 100f * fatigue / Rest.SPENT, fatigue > Rest.SLEEPY ? BAD : NEUTRAL);
        Tokens.name(tired, "folkways.resident.fatigue");
        tired.layout(layout -> layout.width(METER_WIDTH).flexGrow(0).flexShrink(0));
        tired.style(style -> style.tooltips(Component.translatable("folkways.mood.fatigue.tip")));
        page.addChildren(Rows.strip().addChildren(caption("folkways.mood.fatigue"), tired,
            Rows.value(Component.literal(fatigue + "/" + Rest.SPENT))));

        UIElement reasons = Rows.strip();
        reasons.layout(layout -> layout.flexWrap(FlexWrap.WRAP));
        CompoundTag parts = read.getCompound("reasons");
        for (String reason : List.of("food", "dining", "drink", "housing", "rest", "leisure", "social", "safety", "environment", "traits")) {
            int amount = parts.getInt(reason);
            if (amount == 0) { continue; }
            Label label = Rows.value(Component.translatable("folkways.mood.reason." + reason, signed(amount)));
            label.textStyle(style -> style.textColor(amount > 0 ? GOOD : BAD));
            // Each reason keeps its width, so a long list wraps instead of squeezing them all.
            label.layout(layout -> layout.flexShrink(0));
            Tokens.name(label, "folkways.resident.reason." + reason);
            if (reason.equals("housing")) {
                var registries = Minecraft.getInstance().level.registryAccess();
                label.style(style -> style.tooltips(
                    read.contains("room") ? Pages.readText(registries, read.get("room"))
                        : Component.translatable("folkways.housing.no_bed"),
                    read.contains("advice") ? Pages.readText(registries, read.get("advice"))
                        : Component.translatable("folkways.housing.reason.no_bed")));
            }
            reasons.addChildren(label);
        }
        page.addChildren(reasons);
        ListTag traits = read.getList("traits", Tag.TAG_COMPOUND);
        if (!traits.isEmpty()) {
            page.addChildren(Rows.heading(Component.translatable("folkways.trait.title")));
            UIElement row = Rows.strip();
            row.layout(layout -> layout.flexWrap(FlexWrap.WRAP));
            for (Tag entry : traits) {
                Component name = Pages.readText(registry, entry);
                Label label = Rows.value(name);
                if (name.getStyle().getHoverEvent() != null) {
                    Component tooltip = name.getStyle().getHoverEvent().getValue(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT);
                    if (tooltip != null) {
                        label.style(style -> style.tooltips(tooltip));
                    }
                }
                row.addChildren(label);
            }
            page.addChildren(row);
        }
        page.addChildren(Rows.heading(Component.translatable("folkways.resident.effects")));
        page.addChildren(Rows.note(Component.translatable("folkways.effect.baseline")));
        var registries = Minecraft.getInstance().level.registryAccess();
        for (Tag entry : read.getList("explanation", Tag.TAG_COMPOUND)) {
            page.addChildren(Rows.note(Pages.readText(registries, entry)));
        }
        page.addChildren(Rows.heading(Component.translatable("folkways.relationship.title")));
        ListTag relationships = read.getList("relationships", Tag.TAG_COMPOUND);
        if (relationships.isEmpty()) {
            page.addChildren(Rows.note(Component.translatable("folkways.relationship.empty")));
        }
        for (Tag entry : relationships) {
            page.addChildren(Rows.note(Pages.readText(registries, entry)));
        }
        page.addChildren(Rows.heading(Component.translatable("folkways.mood.recent")));
        ListTag events = read.getList("events", Tag.TAG_COMPOUND);
        if (events.isEmpty()) {
            page.addChildren(Rows.note(Component.translatable("folkways.mood.recent.empty")));
        }
        for (int index = 0; index < events.size(); index++) {
            CompoundTag event = events.getCompound(index);
            int amount = event.getInt("amount");
            String reason = event.getString("reason");
            Component text = reason.equals("attacked") ? Component.translatable("folkways.mood.event.attacked")
                : Component.translatable("folkways.mood.reason." + reason, signed(amount));
            if (reason.equals("attacked")) { text = text.copy().append(" " + signed(amount)); }
            Label label = Rows.name(Component.literal(amount > 0 ? "▲ " : "▼ ").append(text));
            label.textStyle(style -> style.textColor(amount > 0 ? GOOD : BAD));
            Label age = Rows.value(age(event.getLong("age")));
            age.textStyle(style -> style.textColor(Rows.QUIET));
            Tokens.name(label, "folkways.resident.event." + index);
            page.addChildren(Rows.strip().addChildren(label, age));
        }
    }

    // The mood and fatigue rows start their meters at the same edge.
    private static Label caption(String key) {
        Label label = Rows.value(Component.translatable(key));
        label.layout(layout -> layout.width(CAPTION_WIDTH).flexShrink(0));
        return label;
    }

    private static Component age(long ticks) {
        if (ticks < Mood.DAY / 24) { return Component.translatable("folkways.mood.ago.now"); }
        return ticks < Mood.DAY ? Component.translatable("folkways.mood.ago.hours", ticks / (Mood.DAY / 24))
            : Component.translatable("folkways.mood.ago.days", ticks / Mood.DAY);
    }

    private static String signed(int amount) {
        return amount > 0 ? "+" + amount : "−" + -(long) amount;
    }
}
