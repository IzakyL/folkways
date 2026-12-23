package io.github.izakyl.folkways.vanilla.person.living;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.IDataSource;
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.api.ui.WorkingHoursEditor;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

public final class LivingInlay implements Inlay {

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
        UIElement details = Rows.page();
        ShiftRequest request = new ShiftRequest();
        WorkingHoursEditor hours = new WorkingHoursEditor("folkways.resident.shift", true, request::send);
        page.addChildren(Rows.heading(Component.translatable("folkways.resident.shift")), hours, details);
        var binding = DataBindingBuilder.tagC2S(tag -> {
            if (tag instanceof CompoundTag change) {
                request.apply(nook, change);
            }
        }).build();
        binding.setRemoteDataSource(IDataSource.of(ignored -> { }, () -> request.outgoing));
        page.addSyncValue(binding.getSyncValue());
        page.addSyncValue(DataBindingBuilder.tagS2C(() -> nook.subject()
                .map(LivingContent::reading).orElseGet(CompoundTag::new))
            .onSyncReceived(tag -> {
                CompoundTag read = tag instanceof CompoundTag compound ? compound : new CompoundTag();
                page.setDisplay(read.contains("mood"));
                details.clearAllChildren();
                if (read.contains("mood")) {
                    request.resident = read.getString("resident");
                    hours.sync(WorkingHours.read(read.getCompound("shift")), WorkingHours.read(read.getCompound("defaultShift")));
                    show(details, read);
                }
            }).build().getSyncValue());
        return page;
    }

    private static final class ShiftRequest {
        private String resident = "";
        private CompoundTag outgoing = new CompoundTag();
        private int sequence;

        void send(WorkingHours hours) {
            outgoing = new CompoundTag();
            outgoing.putInt("sequence", ++sequence);
            outgoing.putString("resident", resident);
            outgoing.put("shift", hours.save());
        }

        void apply(Nook nook, CompoundTag change) {
            WorkingHours hours;
            try {
                hours = WorkingHours.read(change.getCompound("shift"));
            } catch (IllegalArgumentException invalid) {
                return;
            }
            // Resolve the authorised selection again in case the player changed residents.
            nook.subject().filter(body -> body.id().toString().equals(change.getString("resident")))
                .ifPresent(body -> LivingContent.setShift(body,
                    hours.equals(WorkingHours.INHERIT) ? Optional.empty() : Optional.of(hours)));
        }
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
        int fatigueMax = read.contains("fatigue_max") ? read.getInt("fatigue_max") : ScheduleClock.MAX_SLEEP_SLOTS;
        int sleepSlots = read.contains("sleep_slots") ? read.getInt("sleep_slots") : ScheduleClock.MAX_SLEEP_SLOTS;
        UIElement tired = Rows.meter();
        Rows.meterFill(tired, 100f * fatigue / Math.max(1, fatigueMax), fatigue > 0 ? BAD : NEUTRAL);
        Tokens.name(tired, "folkways.resident.fatigue");
        tired.layout(layout -> layout.width(METER_WIDTH).flexGrow(0).flexShrink(0));
        tired.style(style -> style.tooltips(Component.translatable("folkways.mood.fatigue.tip",
            Math.min(sleepSlots, fatigueMax), fatigueMax)));
        page.addChildren(Rows.strip().addChildren(caption("folkways.mood.fatigue"), tired,
            Rows.value(Component.literal(fatigue + "/" + fatigueMax))));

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
