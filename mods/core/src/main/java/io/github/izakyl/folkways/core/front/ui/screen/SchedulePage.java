package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.IDataSource;
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.ScheduleBar;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.SchedulePlan;
import io.github.izakyl.folkways.core.schedule.api.ScheduleState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The colony's schedules: the shared plans and who follows them, each resident's own slots, and the day as ten
 * slots. The server keeps the rules and checks every edit; the page only reads them and sends what the player
 * pressed, and draws again when the server's answer comes back.
 */
final class SchedulePage implements Draw {

    private static final int PERIOD = 20;
    private static final int SENT = 256;

    private static final String PLANS = "plans";
    private static final String RESIDENTS = "residents";
    private static final String ID = "id";
    private static final String TITLE = "title";
    private static final String NAME = "name";
    private static final String SLOTS = "slots";
    private static final String USED = "used";
    private static final String OWN = "own";
    private static final String PLAN = "plan";
    private static final String MORE = "more";
    private static final String SLOT = "slot";
    private static final String REFUSAL = "refusal";
    private static final String OP = "op";
    private static final String KIND = "kind";
    private static final String RESIDENT = "resident";
    private static final String SEQUENCE = "sequence";
    private static final String FROM = "from";
    private static final String CHANGES = "changes";
    private static final String ACK = "ack";

    private Drilldown nav;
    private ScheduleBar bar;
    private CompoundTag read = new CompoundTag();
    private CompoundTag sent = new CompoundTag();
    private CompoundTag outgoing = new CompoundTag();
    private final List<CompoundTag> queued = new ArrayList<>();
    private int sequence;
    private int acked;
    private String barFor = "";
    private long readAt = -PERIOD;
    private String drawn = "";
    private String refusal = "";
    private String typed = "";
    private Opened opened;

    /** The sub-screen the player is on: a plan, a resident, or neither for the page's own list. */
    private record Opened(String plan, String resident) {
    }

    @Override
    public UIElement build(Player player) {
        nav = new Drilldown();
        UIElement frame = nav.frame();
        nav.showRoot(Rows.page());
        var edits = DataBindingBuilder.tagC2S(tag -> {
            if (tag instanceof CompoundTag change) {
                apply(player, change);
            }
        }).build();
        edits.setRemoteDataSource(IDataSource.of(ignored -> {
        }, () -> {
            if (!queued.isEmpty()) {
                outgoing = batch();
                queued.clear();
            }
            return outgoing;
        }));
        frame.addSyncValue(edits.getSyncValue());
        frame.addSyncValue(DataBindingBuilder.tagS2C(() -> tag(player))
            .onSyncReceived(tag -> {
                read = tag instanceof CompoundTag data ? data : new CompoundTag();
                refusal = read.getString(REFUSAL);
                acked = read.getInt(ACK);
                render(player);
            })
            .build()
            .getSyncValue());
        return frame;
    }

    /** Draws whichever screen the player is on, once the server's answer differs from what is shown. */
    private void render(Player player) {
        if (bar != null && bar.dragging()) {
            return;
        }
        String signature = read.hashCode() + "@" + opened + "@" + refusal;
        if (signature.equals(drawn)) {
            return;
        }
        drawn = signature;
        typed = "";
        ScheduleBar previous = bar;
        bar = null;
        if (opened != null && opened.plan() != null) {
            CompoundTag plan = plan(opened.plan());
            if (plan != null) {
                String key = "plan:" + opened.plan();
                String slots = shown(previous, key, plan.getString(SLOTS));
                barFor = key;
                nav.show(List.of(rootStep(player),
                    new Drilldown.Step(title(player, plan), "folkways.schedule.plan", null)),
                    planScreen(player, plan, slots));
                return;
            }
        } else if (opened != null && opened.resident() != null) {
            CompoundTag row = resident(opened.resident());
            if (row != null) {
                String key = "resident:" + opened.resident();
                String slots = shown(previous, key, row.getString(SLOTS));
                barFor = key;
                nav.show(List.of(rootStep(player),
                    new Drilldown.Step(name(player, row), "folkways.schedule.resident", null)),
                    residentScreen(player, row, slots));
                return;
            }
        }
        opened = null;
        barFor = "";
        nav.showRoot(root(player));
    }

    /**
     * The slots a screen draws: the ones the server last sent, or the ones its bar already shows while the server
     * has not answered the last edit yet, so a cell just dragged does not jump back for a tick or two.
     */
    private String shown(ScheduleBar previous, String key, String fromServer) {
        if (previous != null && sequence > acked && key.equals(barFor)) {
            return previous.slots();
        }
        return fromServer;
    }

    private Drilldown.Step rootStep(Player player) {
        return new Drilldown.Step(Component.translatable("folkways.tab.schedule"), "folkways.tab.schedule", () -> {
            opened = null;
            render(player);
        });
    }

    private UIElement root(Player player) {
        UIElement page = Rows.page();
        Tokens.name(page, "folkways.schedule");
        int slot = read.getInt(SLOT);
        page.addChildren(Rows.note(Component.translatable("folkways.schedule.now", slot + 1, ScheduleClock.range(slot))));
        refusalLine().ifPresent(page::addChildren);
        page.addChildren(Rows.heading(Component.translatable("folkways.schedule.plans")));
        Button create = new Button().setText(Component.translatable("folkways.schedule.new"));
        create.layout(layout -> layout.flexShrink(0));
        create.setOnClick(event -> send(change -> {
            change.putString(OP, "create");
            change.putString(NAME, typed);
        }));
        Tokens.name(create, "folkways.schedule.new");
        page.addChildren(Rows.strip().addChildren(
            field("folkways.schedule.new.name", "folkways.schedule.new.hint"), create));
        UIElement plans = Rows.table();
        for (Tag each : read.getList(PLANS, Tag.TAG_COMPOUND)) {
            CompoundTag plan = (CompoundTag) each;
            String id = plan.getString(ID);
            Button row = Drilldown.openRow("folkways.schedule.plan." + id, title(player, plan), Optional.empty(),
                Component.translatable("folkways.schedule.plan.used", plan.getInt(USED)));
            row.setOnClick(event -> {
                opened = new Opened(id, null);
                render(player);
            });
            plans.addChildren(row);
        }
        page.addChildren(plans);
        page.addChildren(Rows.heading(Component.translatable("folkways.schedule.residents")));
        UIElement residents = Rows.table();
        for (Tag each : read.getList(RESIDENTS, Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) each;
            String id = row.getString(ID);
            Component trailing = row.getString(OWN).isEmpty()
                ? Component.translatable("folkways.schedule.resident.follows.plan",
                    planTitle(player, row.getString(PLAN)))
                : Component.translatable("folkways.schedule.resident.own");
            Button entry = Drilldown.openRow("folkways.schedule.resident." + id, name(player, row),
                Optional.empty(), trailing);
            entry.setOnClick(event -> {
                opened = new Opened(null, id);
                render(player);
            });
            residents.addChildren(entry);
        }
        page.addChildren(residents);
        int more = read.getInt(MORE);
        if (more > 0) {
            page.addChildren(Rows.note(Component.translatable("folkways.schedule.residents.more", more)));
        }
        return page;
    }

    private UIElement planScreen(Player player, CompoundTag plan, String slots) {
        String id = plan.getString(ID);
        UIElement page = Rows.page();
        Tokens.name(page, "folkways.schedule.plan.screen");
        page.addChildren(Rows.heading(title(player, plan)));
        refusalLine().ifPresent(page::addChildren);
        int used = plan.getInt(USED);
        if (used > 0) {
            page.addChildren(Rows.text(Component.translatable("folkways.schedule.plan.used.warning", used)));
        }
        bar = new ScheduleBar("folkways.schedule.bar", true, (slot, kind) -> send(change -> {
            change.putString(OP, "slot");
            change.putString(PLAN, id);
            change.putInt(SLOT, slot);
            change.putString(KIND, kind.key());
        }), () -> render(player));
        bar.sync(slots, read.getInt(SLOT));
        page.addChildren(bar, Rows.note(stats(slots)), Rows.note(Component.translatable("folkways.schedule.sleep_rule")));
        pending().ifPresent(page::addChildren);

        Button rename = new Button().setText(Component.translatable("folkways.schedule.plan.rename"));
        rename.layout(layout -> layout.flexShrink(0));
        rename.setOnClick(event -> send(change -> {
            change.putString(OP, "rename");
            change.putString(PLAN, id);
            change.putString(NAME, typed);
        }));
        Tokens.name(rename, "folkways.schedule.plan.rename");
        page.addChildren(Rows.strip().addChildren(
            field("folkways.schedule.plan.rename.field", "folkways.schedule.plan.rename.hint"), rename));

        Button copy = new Button().setText(Component.translatable("folkways.schedule.plan.copy"));
        copy.setOnClick(event -> send(change -> {
            change.putString(OP, "copy");
            change.putString(PLAN, id);
            change.putString(NAME, title(player, plan).getString() + " "
                + Component.translatable("folkways.schedule.plan.copied").getString());
        }));
        Tokens.name(copy, "folkways.schedule.plan.copy");
        Button delete = new Button().setText(Component.translatable("folkways.schedule.plan.delete"));
        delete.setOnClick(event -> send(change -> {
            change.putString(OP, "delete");
            change.putString(PLAN, id);
        }));
        Tokens.name(delete, "folkways.schedule.plan.delete");
        page.addChildren(Rows.actions(copy, delete));
        return page;
    }

    private UIElement residentScreen(Player player, CompoundTag row, String slots) {
        String id = row.getString(ID);
        String own = row.getString(OWN);
        UIElement page = Rows.page();
        Tokens.name(page, "folkways.schedule.resident.screen");
        page.addChildren(Rows.heading(name(player, row)));
        refusalLine().ifPresent(page::addChildren);
        page.addChildren(Rows.text(ScheduleLine.of(planTitle(player, row.getString(PLAN)), !own.isEmpty(),
            slots, read.getInt(SLOT))));
        bar = new ScheduleBar("folkways.schedule.resident.bar", true, (slot, kind) -> send(change -> {
            change.putString(OP, "override");
            change.putString(RESIDENT, id);
            change.putInt(SLOT, slot);
            change.putString(KIND, kind.key());
        }), () -> render(player));
        bar.sync(slots, read.getInt(SLOT));
        page.addChildren(bar, Rows.note(stats(slots)), Rows.note(Component.translatable("folkways.schedule.sleep_rule")));
        pending().ifPresent(page::addChildren);

        page.addChildren(Rows.heading(Component.translatable("folkways.schedule.resident.plan")));
        UIElement choices = Rows.strip();
        choices.layout(layout -> layout.flexWrap(FlexWrap.WRAP));
        for (Tag each : read.getList(PLANS, Tag.TAG_COMPOUND)) {
            CompoundTag plan = (CompoundTag) each;
            String planId = plan.getString(ID);
            Button choose = new Button().setText(title(player, plan));
            if (planId.equals(row.getString(PLAN))) {
                choose.addClass("folkways_chosen");
            }
            choose.setOnClick(event -> send(change -> {
                change.putString(OP, "assign");
                change.putString(RESIDENT, id);
                change.putString(PLAN, planId);
            }));
            Tokens.name(choose, "folkways.schedule.assign." + planId);
            choices.addChildren(choose);
        }
        page.addChildren(choices);
        if (!own.isEmpty()) {
            Button restore = new Button().setText(Component.translatable("folkways.schedule.resident.restore"));
            restore.setOnClick(event -> send(change -> {
                change.putString(OP, "restore");
                change.putString(RESIDENT, id);
            }));
            Tokens.name(restore, "folkways.schedule.resident.restore");
            page.addChildren(Rows.actions(restore));
        }
        return page;
    }

    private TextField field(String token, String hint) {
        TextField field = new TextField();
        field.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        field.textFieldStyle(style -> style.placeholder(Rows.placeholder(Component.translatable(hint))));
        field.setTextResponder(text -> typed = text);
        Tokens.name(field, token);
        return field;
    }

    /** The reason the server refused the last edit, as a line; nothing when the last edit went through. */
    private Optional<UIElement> refusalLine() {
        return refusal.isEmpty() ? Optional.empty()
            : Optional.of(Rows.text(Component.translatable(refusal)));
    }

    /** The line that says the slots shown here are an edit still waiting for its slot; nothing when none waits. */
    private Optional<UIElement> pending() {
        if (!read.contains(FROM)) {
            return Optional.empty();
        }
        int slot = read.getInt(FROM);
        return Optional.of(Rows.note(Component.translatable("folkways.schedule.pending",
            slot + 1, ScheduleClock.range(slot))));
    }

    private static Component stats(String slots) {
        SchedulePlan plan = SchedulePlan.repaired("stats", "", "", slots);
        return Component.translatable("folkways.schedule.stats",
            plan.count(ScheduleKind.WORK), plan.count(ScheduleKind.LEISURE), plan.count(ScheduleKind.SLEEP));
    }

    private Component title(Player player, CompoundTag plan) {
        return Pages.readText(player.registryAccess(), plan.get(TITLE));
    }

    private Component name(Player player, CompoundTag row) {
        return Pages.readText(player.registryAccess(), row.get(NAME));
    }

    private Component planTitle(Player player, String id) {
        CompoundTag plan = plan(id);
        return plan == null ? Component.literal(id) : title(player, plan);
    }

    private CompoundTag plan(String id) {
        for (Tag each : read.getList(PLANS, Tag.TAG_COMPOUND)) {
            CompoundTag plan = (CompoundTag) each;
            if (plan.getString(ID).equals(id)) {
                return plan;
            }
        }
        return null;
    }

    private CompoundTag resident(String id) {
        for (Tag each : read.getList(RESIDENTS, Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) each;
            if (row.getString(ID).equals(id)) {
                return row;
            }
        }
        return null;
    }

    /**
     * Queues an edit for the server; the channel carries what is queued when it next looks, in the order made, so
     * a drag across several slots in one go loses none of them.
     */
    private void send(Consumer<CompoundTag> fill) {
        CompoundTag change = new CompoundTag();
        change.putInt(SEQUENCE, ++sequence);
        fill.accept(change);
        queued.add(change);
        outgoing = batch();
    }

    private CompoundTag batch() {
        ListTag list = new ListTag();
        queued.forEach(list::add);
        CompoundTag tag = new CompoundTag();
        tag.put(CHANGES, list);
        return tag;
    }

    /** What the server holds, as the page draws it: the plans, the residents and the slot in hand. */
    private Tag tag(Player player) {
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            CompoundTag empty = new CompoundTag();
            empty.putInt(ACK, acked);
            return empty;
        }
        long now = level.get().getServer().getTickCount();
        if (now - readAt < PERIOD && now >= readAt) {
            return sent;
        }
        readAt = now;
        long dayTime = level.get().getDayTime();
        ScheduleState state = ResidentSchedules.latest(colony.get());
        List<UUID> residents = ResidentSchedules.residentsOf(colony.get());
        Map<UUID, Body> bodies = new LinkedHashMap<>();
        for (Body body : Residents.of(colony.get(), level.get().getServer())) {
            bodies.put(body.id(), body);
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt(SLOT, ScheduleClock.slotOf(dayTime));
        tag.putInt(ACK, acked);
        ResidentSchedules.waitingFrom(colony.get(), dayTime)
            .ifPresent(from -> tag.putInt(FROM, (int) Math.floorMod(from, ScheduleClock.SLOTS)));
        tag.putInt(MORE, Math.max(0, residents.size() - SENT));
        ListTag plans = new ListTag();
        for (SchedulePlan plan : state.plans()) {
            CompoundTag entry = new CompoundTag();
            entry.putString(ID, plan.id());
            entry.put(TITLE, Pages.text(player.registryAccess(), plan.title()));
            entry.putString(SLOTS, plan.slots());
            entry.putInt(USED, state.usedBy(plan.id(), residents));
            plans.add(entry);
        }
        tag.put(PLANS, plans);
        ListTag rows = new ListTag();
        int listed = 0;
        for (UUID resident : residents) {
            if (listed >= SENT) {
                break;
            }
            listed++;
            CompoundTag row = new CompoundTag();
            row.putString(ID, resident.toString());
            Body body = bodies.get(resident);
            row.put(NAME, Pages.text(player.registryAccess(), body != null ? body.mob().getDisplayName()
                : Component.translatable("folkways.schedule.resident.unloaded",
                    resident.toString().substring(0, 8))));
            row.putString(PLAN, state.planIdOf(resident));
            row.putString(OWN, state.overrideSlots(resident).orElse(""));
            row.putString(SLOTS, state.slotsOf(resident));
            rows.add(row);
        }
        tag.put(RESIDENTS, rows);
        if (!refusal.isEmpty()) {
            tag.putString(REFUSAL, refusal);
        }
        sent = tag;
        return tag;
    }

    /** The edits the client asked for, checked here and nowhere else. */
    private void apply(Player player, CompoundTag batch) {
        if (!(player instanceof ServerPlayer)) {
            return;
        }
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            return;
        }
        long dayTime = level.get().getDayTime();
        for (Tag each : batch.getList(CHANGES, Tag.TAG_COMPOUND)) {
            CompoundTag change = (CompoundTag) each;
            acked = Math.max(acked, change.getInt(SEQUENCE));
            refusal = edit(colony.get(), dayTime, change).orElse("");
        }
        readAt = -PERIOD;
    }

    private static Optional<String> edit(Colony colony, long dayTime, CompoundTag change) {
        String plan = change.getString(PLAN);
        UUID resident = residentId(change.getString(RESIDENT));
        ScheduleKind kind = ScheduleKind.ofKey(change.getString(KIND)).orElse(null);
        return switch (change.getString(OP)) {
            case "create" -> ResidentSchedules.create(colony, dayTime, change.getString(NAME));
            case "copy" -> ResidentSchedules.copy(colony, dayTime, plan, change.getString(NAME));
            case "rename" -> ResidentSchedules.rename(colony, dayTime, plan, change.getString(NAME));
            case "delete" -> ResidentSchedules.delete(colony, dayTime, plan);
            case "slot" -> ResidentSchedules.setSlot(colony, dayTime, plan, change.getInt(SLOT), kind);
            case "assign" -> ResidentSchedules.assign(colony, dayTime, resident, plan);
            case "override" -> ResidentSchedules.override(colony, dayTime, resident, change.getInt(SLOT), kind);
            case "restore" -> ResidentSchedules.restore(colony, dayTime, resident);
            default -> Optional.of(ScheduleState.REFUSED_UNKNOWN);
        };
    }

    private static UUID residentId(String id) {
        try {
            return id.isEmpty() ? null : UUID.fromString(id);
        } catch (IllegalArgumentException notOne) {
            return null;
        }
    }
}
