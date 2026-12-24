package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.front.api.ResidentLines;
import io.github.izakyl.folkways.core.front.api.ui.Bay;
import io.github.izakyl.folkways.core.front.api.ui.Children;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.LevelCell;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.PriorityCells;
import io.github.izakyl.folkways.core.front.api.ui.PriorityTable;
import io.github.izakyl.folkways.core.front.api.ui.Proposal;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.SignLine;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.front.engine.authority.OwnedResident;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.front.engine.operation.ResidentChanges;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.engine.operation.WorkLevel;
import io.github.izakyl.folkways.core.front.ui.panel.Inlays;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleState;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.appliedenergistics.yoga.YogaJustify;
import org.lwjgl.glfw.GLFW;

/**
 * Who lives in the colony and how each of them lives and works, as a tree of the groups the player made with those in
 * no group last. The colony, its groups and its residents are lines of one table with the same cells: a value stands
 * where it is set, and from a group its block of colour runs down over all who follow it. What only follows the colony is
 * left empty. The table is the client's own; it asks for a change by naming the level it is for, and shows the colony as
 * the player's draft would have it.
 */
public final class ResidentsPage implements Draw {

    // Every line is as high, so where one stands follows from its number alone.
    private static final int PITCH = Rows.ROW_HEIGHT + 1;
    // Only the lines near those in sight are laid out: this many past each edge, and at least this many in all.
    private static final int AHEAD = 12;
    private static final int LAID = 40;
    // A roster larger than this is read less often, in proportion.
    private static final int EVERY_TICK = 128;
    private static final int UUID_HEAD = 8;

    private static final int NAME_WIDTH = 78;
    private static final int DOING_WIDTH = 84;
    private static final int EQUIPMENT_WIDTH = 60;
    private static final int ENGAGE_WIDTH = 30;
    private static final int HOURS_WIDTH = 64;
    // The dots, name and current work, with the names at their narrowest; a group's head takes their place.
    private static final int LEAD = Grip.WIDTH + NAME_WIDTH + DOING_WIDTH + Rows.GAP * 2;
    // All that stands before the first vocation.
    private static final int LEADING = LEAD + EQUIPMENT_WIDTH + ENGAGE_WIDTH + HOURS_WIDTH + Rows.GAP * 4;
    private static final String TOKEN = "folkways.resident.";
    private static final ResourceLocation FACE = ResourceLocation.withDefaultNamespace("player_head");

    private static final String ROSTER = "roster";
    private static final String SELECT = "select";
    private static final String RENAME = "rename";
    private static final String SETTINGS = "settings";
    private static final String OWN = "own";
    private static final String NAME = "name";
    private static final String DOING = "doing";
    private static final String UNASSIGNED = "folkways.resident.unassigned";
    private static final String PRIORITIES = "priorities";

    private static final int BARRED = 0;

    private static final String OPEN = "open";
    private static final String TRACKS = "tracks";
    private static final String TRADE = "trade";
    private static final String LEVEL = "level";
    private static final String MAX = "max";
    private static final String ID = "id";
    private static final String NAMED = "named";
    private static final String SCHEDULE = "schedule";

    private final State state = new State();
    private ListTag roster = new ListTag();
    private String query = "";
    private CompoundTag levels = new CompoundTag();
    private GroupList groups = new GroupList(GroupScope.RESIDENT, List.of());
    private UUID colony = new UUID(0, 0);
    private GroupTones tones = new GroupTones(GroupList.NONE);
    // The draft the marks in the table were drawn from, and the cell outlined as the source of the one pointed at.
    private long drafted;
    private LevelCell outlined;
    // Every line the roster has now, and the elements of those laid out, by what the line stands for.
    private List<Line> lines = List.of();
    private List<List<Integer>> around = List.of();
    private final Map<Object, UIElement> laid = new HashMap<>();
    private final Map<UUID, Person> people = new HashMap<>();
    private final List<Person> spare = new ArrayList<>();
    private int from;
    private int to;
    // The heads around the topmost lines in sight, by number, kept in sight under the headings while they are scrolled
    // past; and how far down the table the headings stand to stay in sight themselves.
    private List<Integer> pinned = List.of();
    private float stuck;
    private Scroller followed;
    private float held;
    // The lines of the colony and its groups, by the level each stands for.
    private final Map<UUID, Row> heads = new HashMap<>();
    private UIElement page;
    private UIElement table;
    private UIElement list;
    private UIElement crown;
    private UIElement top;
    private UIElement pins;
    private UIElement target;
    private UIElement bandLead;
    private Label nameHeading;
    private PriorityTable columns;
    private Label empty;
    private Label unmatched;
    // The heads, kept while what they say stays the same.
    private final Map<Between, UIElement> between = new HashMap<>();
    // Groups folded while a search holds them all open.
    private final Set<String> shut = new HashSet<>();
    private final GroupDrag drag = new GroupDrag(TOKEN, GroupScope.RESIDENT, "folkways.groups.residents.",
        new GroupDrag.Page() {
            @Override
            public UUID colony() {
                return colony;
            }

            @Override
            public GroupList groups() {
                return groups;
            }

            @Override
            public Map<UUID, Optional<UUID>> members() {
                Map<UUID, Optional<UUID>> members = new HashMap<>();
                for (int index = 0; index < roster.size(); index++) {
                    CompoundTag entry = roster.getCompound(index);
                    members.put(UUID.fromString(entry.getString(ID)), in(entry));
                }
                return members;
            }

            @Override
            public ScrollerView scroller() {
                return around().orElseThrow(() -> new IllegalStateException("the roster lies in no scroll view"));
            }

            @Override
            public void show() {
                showRoster();
            }
        });
    private HolderLookup.Provider registries;
    private CompoundTag told = new CompoundTag();
    private Tag packed = new CompoundTag();
    private int untilRead;
    private Button place;
    private LevelPath path;
    private UIElement body;
    private Pane detail;
    private boolean detailShown;
    private UIElement tracks;
    private final AccessPanel facilities = new AccessPanel(GroupScope.RESIDENT, "folkways.resident.facilities.",
        "folkways.resident.facility.", this::jump, this::send);
    private final LevelSettings settings = new LevelSettings("folkways.resident.settings.", this::jump, this::send);
    private UIElement tracksHeading;
    private UIElement sharedHeading;
    private Perks sharedPerks;
    private final Map<ResourceLocation, Track> tradeTracks = new LinkedHashMap<>();
    private final Map<VocationGroup, UIElement> groupHeadings = new LinkedHashMap<>();
    private UIElement doing;
    private UIElement marks;
    private Label schedule;
    private TextField nameField;
    private Button renameButton;
    private final List<Inlay> inlays = new ArrayList<>();

    @Override
    public void windows(Player player, io.github.izakyl.folkways.core.front.api.ui.Windows desk) {
        detail = desk.add("resident", Component.translatable("folkways.tab.residents"), detail(player));
        if (detail instanceof Window window) {
            window.preferSize(Rows.CONTENT_WIDTH + 20, 440);
            window.lead(new UIElement().addChildren(path, place).layout(layout -> layout
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(Rows.GAP).flexShrink(1).minWidth(0)));
        }
        detail.onDismiss(() -> state.selected = null);
    }

    @Override
    public UIElement build(Player player) {
        ColonyShell.requestedFocus(player).filter(id -> owned(player, id).isPresent())
            .ifPresent(id -> state.selected = id);
        registries = player.registryAccess();
        columns = new PriorityTable("folkways.resident", player.level().isClientSide());
        table = new UIElement()
            .layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthAuto().gapAll(0))
            .addClass("folkways_list");
        columns.onResize(this::widen);
        // Behind the lines of the group a drag would go into.
        target = new UIElement();
        target.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).widthPercent(100));
        target.setDisplay(false);
        bandLead = new UIElement();
        UIElement band = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW).flexShrink(0))
            .addChildren(bandLead, columns.band());
        nameHeading = fixed(NAME_WIDTH);
        nameHeading.setText(Component.translatable("folkways.ui.residents.name"));
        list = new UIElement();
        list.layout(layout -> layout.widthPercent(100).flexShrink(0));
        list.addChildren(target);
        pins = new UIElement();
        pins.layout(layout -> layout.widthPercent(100).height(0).flexShrink(0));
        top = new UIElement().addChildren(band, header(), pins);
        top.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).positionType(TaffyPosition.ABSOLUTE)
            .left(0).top(0).widthPercent(100));
        // The headings float over the lines, so they need their room kept, and come last to be drawn above them.
        crown = new UIElement();
        crown.layout(layout -> layout.widthPercent(100).flexShrink(0));
        table.addChildren(crown, list, top);
        widen();
        // The roster takes its full height and scrolls only sideways: the page scrolls it up and down with what
        // stands over it.
        ScrollerView matrix = Rows.wideBox();
        matrix.layout(layout -> layout.flexShrink(0));
        matrix.addScrollViewChild(table);

        empty = Rows.text(Component.translatable("folkways.ui.residents.empty"));
        empty.setDisplay(false);
        unmatched = Rows.text(Component.translatable("folkways.ui.residents.unmatched"));
        unmatched.setDisplay(false);

        TextField search = new TextField();
        search.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        search.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.setTextResponder(text -> {
            query = text;
            shut.clear();
            showRoster();
        });
        Tokens.name(search, "folkways.resident.search");

        page = Rows.page().addChildren(
            Rows.strip().addChildren(search, drag.chosen(), drag.unpick(), drag.make()),
            drag.refused(), empty, unmatched, matrix);
        page.addEventListener(UIEvents.TICK, event -> {
            drag.tick();
            if (draft().map(BookDraft::version).orElse(0L) != drafted) {
                showRoster();
            }
            hold(matrix);
            follow();
            lay(false);
        });

        page.addSyncValue(DataBindingBuilder.tagS2C(() -> packedRoster(player))
            .onSyncReceived(tag -> {
                CompoundTag data = unpacked(tag);
                roster = data.getList(ROSTER, Tag.TAG_COMPOUND);
                groups = GroupList.parse(GroupScope.RESIDENT, data.getList("groups", Tag.TAG_COMPOUND));
                levels = data.getCompound("levels");
                if (data.hasUUID("colony")) {
                    colony = data.getUUID("colony");
                }
                showRoster();
            })
            .build()
            .getSyncValue());
        page.onMessage(SELECT, told -> {
            UUID chosen = told.getUUID(ID);
            state.selected = told.getBoolean("toggle") && chosen.equals(state.selected) ? null : chosen;
        });
        page.addSyncValue(DataBindingBuilder.tagS2C(() -> detailTag(player))
            .onSyncReceived(tag -> showDetail(tag, player.registryAccess()))
            .build()
            .getSyncValue());
        page.layout(layout -> layout.flexGrow(0).flexShrink(0));
        ScrollerView whole = Rows.fills(Rows.box());
        whole.addScrollViewChild(page);
        return whole;
    }

    private UIElement detail(Player player) {
        TextField nameField = new TextField();
        nameField.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        nameField.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                event.stopPropagation();
                rename();
            }
        });
        nameField.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.resident.rename.hint"))));
        this.nameField = nameField;

        Button rename = new Button()
            .setText(Component.translatable("folkways.action.rename"))
            .setOnClick(event -> rename());
        rename.layout(layout -> layout.flexShrink(0));
        Tokens.name(rename, "folkways.resident.rename");
        renameButton = rename;

        path = new LevelPath("folkways.resident.detail.", this::jump);
        place = new Button().setText(Component.translatable("folkways.groups.residents.move"));
        place.layout(layout -> layout.flexShrink(0).height(Window.TITLE_HEIGHT - 4).paddingHorizontal(4));
        Tokens.name(place, "folkways.resident.detail.group");

        doing = SignLine.of();
        marks = SignLine.of();
        schedule = Rows.text(Component.empty());
        schedule.setDisplay(false);
        Tokens.name(schedule, "folkways.resident.schedule");
        tracks = Rows.page();
        Tokens.name(tracks, "folkways.resident.vocations");
        LevelWindow.Tabs tabs = new LevelWindow.Tabs("folkways.resident.detail.");
        tab(tabs, "profile", bay(player));
        tab(tabs, SETTINGS, settings.page());
        tab(tabs, "skills", tracks);
        tab(tabs, "facilities", Rows.page().addChildren(facilities.summary(), facilities.finding(), facilities.list()));
        tabs.select(0);

        body = Rows.page().addChildren(Rows.strip().addChildren(marks, doing),
            Rows.strip().addChildren(nameField, rename), schedule, tabs.strip(), tabs.content());
        body.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        body.onMessage(RENAME, told -> nook(player, null).propose(named(told.getString(NAME))));
        return body;
    }

    private static void tab(LevelWindow.Tabs tabs, String key, UIElement page) {
        tabs.add(key, Component.translatable("folkways.resident.detail." + key), page);
    }

    private void rename() {
        CompoundTag told = new CompoundTag();
        told.putString(NAME, nameField.getValue());
        body.sendMessage(RENAME, told);
    }

    private static Proposal named(String typed) {
        CompoundTag value = new CompoundTag();
        value.putString(NAME, typed.trim());
        return new Proposal(Proposal.NAME, SettingsDraft.field("name"), value, body -> {
            CompoundTag now = new CompoundTag();
            Component name = body.mob().getCustomName();
            now.putString(NAME, name == null ? "" : name.getString());
            return now;
        }, name -> name.getString(NAME).isEmpty() ? Component.translatable("folkways.draft.name.default")
            : Component.literal(name.getString(NAME)), (body, name) -> ResidentChanges.rename(body, name.getString(NAME)));
    }

    private UIElement header() {
        return Rows.row().addChildren(GroupDrag.blank(), nameHeading,
            fixed(DOING_WIDTH).setText(Component.translatable("folkways.ui.residents.doing")),
            heading("equipment", EQUIPMENT_WIDTH), heading("engage", ENGAGE_WIDTH), heading("hours", HOURS_WIDTH),
            columns.header());
    }

    private static Label heading(String setting, int width) {
        Label heading = fixed(width);
        heading.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER));
        heading.setText(Component.translatable(LevelSettings.KEY + "column." + setting));
        heading.style(style -> style.tooltips(Component.translatable(LevelSettings.KEY + setting),
            Component.translatable(LevelSettings.KEY + "column.band").withStyle(ChatFormatting.GRAY)));
        return heading;
    }

    private static Component vocationName(ResourceLocation trade) {
        return Component.translatable(
            "folkways.vocation." + trade.getNamespace() + "." + trade.getPath());
    }

    private UIElement bay(Player player) {
        UIElement filled = Rows.page().setId(Bay.RESIDENT.id().toString());
        for (Inlays.Entry entry : Inlays.in(Bay.RESIDENT)) {
            Inlay inlay = entry.factory().get();
            inlays.add(inlay);
            filled.addChildren(inlay.build(nook(player, entry.owner())));
        }
        return filled;
    }

    private Nook nook(Player player, ResourceLocation owner) {
        return new Nook() {
            @Override
            public int width() {
                return Rows.CONTENT_WIDTH;
            }

            @Override
            public Optional<Body> subject() {
                return selected(player, state);
            }

            @Override
            public CompoundTag kept() {
                return authority(player)
                    .map(acting -> acting.colony().kept(owner))
                    .orElseGet(CompoundTag::new);
            }

            @Override
            public void keep(CompoundTag kept) {
                authority(player).ifPresent(acting -> acting.colony().keep(owner, kept));
            }

            @Override
            public void propose(Proposal proposal) {
                if (player instanceof ServerPlayer keeper) {
                    authority(player).ifPresent(acting -> subject().ifPresent(body ->
                        SettingsDraft.of(keeper, acting.colony()).propose(body.id(), proposal)));
                }
            }

            @Override
            public Optional<CompoundTag> proposed(String key) {
                return authority(player).flatMap(acting -> subject().flatMap(body ->
                    SettingsDraft.proposed(player, acting.colony(), body.id(), key)));
            }
        };
    }

    private static final class State {
        private UUID selected;
        private String filled = "";
    }

    /** One line of the table, for whichever level it stands for at the time; what comes before its cells is put in. */
    private final class Row {
        private final UIElement element = Rows.row();
        private final UIElement lead = new UIElement();
        private final LevelCell equipment = setting("equipment", EQUIPMENT_WIDTH, LevelSettings::pickEquipment,
            row -> row.equipment);
        private final LevelCell engage = setting("engage", ENGAGE_WIDTH, LevelSettings::pickEngage, row -> row.engage);
        private final LevelCell hours = setting("hours", HOURS_WIDTH, LevelSettings::pickHours, row -> row.hours);
        private final List<LevelCell> priorities = new ArrayList<>();
        private final List<LevelCell> groups = new ArrayList<>();
        // The level it shows and what that level sets.
        private UUID scope;
        private CompoundTag level = new CompoundTag();

        private Row() {
            lead.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .gapAll(Rows.GAP).flexShrink(0));
            element.addChildren(lead, equipment, engage, hours, columns.row(this::priority, this::group)
                .layout(layout -> layout.heightPercent(100)));
        }

        private LevelCell setting(String key, int width, Pick pick, Function<Row, LevelCell> same) {
            LevelCell cell = new LevelCell();
            cell.layout(layout -> layout.width(width));
            cell.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL));
            cell.setOverflowVisible(false);
            points(cell, () -> LevelSettings.followed(level, key), same);
            cell.addEventListener(UIEvents.CLICK, event -> {
                if (!level.contains(key + "_own")) {
                    return;
                }
                if (event.button == 1) {
                    LevelSettings.follow(level, key, ResidentsPage.this::send);
                } else if (event.button == 0) {
                    CompoundTag asked = level.copy();
                    asked.put("profiles", levels.getList("profiles", Tag.TAG_COMPOUND));
                    pick.open(cell, asked, ResidentsPage.this::send);
                }
            });
            return cell;
        }

        // Pointed at, a cell that follows shows which cell its value is set in.
        private void points(LevelCell cell, Supplier<Optional<UUID>> from, Function<Row, LevelCell> same) {
            cell.addEventListener(UIEvents.MOUSE_ENTER, event -> outline(from.get().map(heads::get).map(same)), true);
            cell.addEventListener(UIEvents.MOUSE_LEAVE, event -> outline(Optional.empty()), true);
        }

        private LevelCell priority(int trade) {
            LevelCell cell = PriorityCells.of(Vocations.ids().get(trade), () -> told(trade));
            edits(cell, List.of(Vocations.all().get(trade)));
            points(cell, () -> Optional.of(origin(trade)).filter(from -> !from.equals(scope)),
                row -> row.priorities.get(trade));
            priorities.add(cell);
            return cell;
        }

        // A group cell sets every vocation of its group the level takes up, each by itself.
        private LevelCell group(int run) {
            LevelCell cell = columns.groupCell(run, this::source);
            points(cell, () -> {
                Set<UUID> origins = origins(columns.columns().get(run));
                return origins.size() != 1 ? Optional.empty() : Optional.of(origins.iterator().next())
                    .filter(from -> !from.equals(scope));
            }, row -> row.groups.get(run));
            edits(cell, columns.columns().get(run).members());
            while (groups.size() < run) {
                groups.add(null);
            }
            groups.add(cell);
            return cell;
        }

        // A cell that follows says here what it stands for, and where that is set.
        private List<Component> told(int trade) {
            int[] standings = level.getIntArray(PRIORITIES);
            if (trade >= standings.length || standings[trade] == BARRED) {
                return List.of();
            }
            return List.of(PriorityCells.word(standings[trade]), source(trade));
        }

        private Component source(int trade) {
            UUID from = origin(trade);
            return LevelSettings.sourceWords(scope.equals(GroupTree.COLONY), own(level, trade), from,
                groups().path(from));
        }

        private UUID origin(int trade) {
            if (own(level, trade)) {
                return scope;
            }
            Optional<UUID> up = groups().find(scope).map(GroupList.Group::parent).orElseGet(() -> filed(scope));
            while (up.isPresent()) {
                if (own(levels.getCompound(up.get().toString()), trade)) {
                    return up.get();
                }
                up = groups().find(up.get()).flatMap(GroupList.Group::parent);
            }
            return GroupTree.COLONY;
        }

        // The levels that set the vocations of a run the level takes up.
        private Set<UUID> origins(PriorityTable.Run run) {
            int[] standings = level.getIntArray(PRIORITIES);
            Set<UUID> origins = new HashSet<>();
            for (int trade = run.start(); trade < Math.min(standings.length, run.start() + run.members().size()); trade++) {
                if (standings[trade] != BARRED) {
                    origins.add(origin(trade));
                }
            }
            return origins;
        }

        private GroupList groups() {
            return ResidentsPage.this.groups;
        }

        private PriorityCells.Origin origin(boolean own) {
            return own ? PriorityCells.Origin.OWN : scope.equals(GroupTree.COLONY) ? PriorityCells.Origin.DEFAULT
                : PriorityCells.Origin.ABOVE;
        }

        private void edits(Label cell, List<Vocation> vocations) {
            cell.addEventListener(UIEvents.CLICK, event -> {
                if (event.button <= 1) {
                    work(vocations, event.button == 0 ? "toggle" : "follow", 0);
                }
            });
            cell.addEventListener(UIEvents.MOUSE_WHEEL,
                event -> work(vocations, "rank", (int) Math.signum(event.deltaY)));
        }

        private void work(List<Vocation> vocations, String act, int notches) {
            CompoundTag tag = NameEditor.action("work");
            tag.putUUID("scope", scope);
            tag.putString("act", act);
            tag.putInt("notches", notches);
            ListTag ids = new ListTag();
            vocations.forEach(vocation -> ids.add(StringTag.valueOf(vocation.id().toString())));
            tag.put("vocations", ids);
            send(tag);
        }

        // The block a value set at {@code from} lies in: a group's own, and none for the colony or one resident.
        private int tone(UUID from) {
            return tones.of(from);
        }

        /** Draws what the level sets, over the blocks of the groups it follows; {@code who} ends the ids of its elements. */
        private void show(UUID scope, CompoundTag level, String who) {
            this.scope = scope;
            this.level = level;
            setting(equipment, "equipment", LevelSettings.equipmentWords(level));
            setting(engage, "engage", LevelSettings.engageWords(level));
            setting(hours, "hours", level.contains("hours")
                ? WorkingHours.read(level.getCompound("hours")).brief() : Component.empty());
            int[] standings = level.getIntArray(PRIORITIES);
            int[] own = level.getIntArray(OWN);
            for (int trade = 0; trade < priorities.size(); trade++) {
                int standing = trade < standings.length ? standings[trade] : BARRED;
                PriorityCells.show(priorities.get(trade), standing, origin(own(level, trade)));
                priorities.get(trade).band(standing == BARRED ? 0 : tone(origin(trade)));
                priorities.get(trade).unsaved(changed(scope, Vocations.ids().get(trade).toString()));
            }
            List<PriorityTable.Run> runs = columns.columns();
            for (int run = 0; run < groups.size(); run++) {
                if (groups.get(run) != null) {
                    boolean set = Arrays.stream(PriorityTable.of(runs.get(run), own)).anyMatch(one -> one != 0);
                    Set<UUID> origins = origins(runs.get(run));
                    // Set partly here and partly there it belongs to no one block.
                    boolean several = origins.size() > 1;
                    columns.show(groups.get(run), PriorityTable.of(runs.get(run), standings),
                        several && !set ? PriorityCells.Origin.DEFAULT : origin(set), several);
                    groups.get(run).band(origins.size() == 1 ? tone(origins.iterator().next()) : 0);
                    groups.get(run).unsaved(changed(scope, runs.get(run).members().stream()
                        .map(vocation -> vocation.id().toString()).toArray(String[]::new)));
                }
            }
            Tokens.name(element, "folkways.resident.row." + who);
            Tokens.name(equipment, TOKEN + "equipment." + who);
            Tokens.name(engage, TOKEN + "engage." + who);
            Tokens.name(hours, TOKEN + "hours." + who);
            List<ResourceLocation> trades = Vocations.ids();
            for (int trade = 0; trade < priorities.size(); trade++) {
                Tokens.name(priorities.get(trade),
                    "folkways.resident.vocation." + Tokens.of(trades.get(trade)) + "." + who);
            }
            for (int run = 0; run < groups.size(); run++) {
                if (groups.get(run) != null) {
                    Tokens.name(groups.get(run),
                        "folkways.resident.group." + Tokens.of(runs.get(run).group().id()) + "." + who);
                }
            }
        }

        private void setting(LevelCell cell, String key, Component words) {
            boolean has = level.contains(key + "_own");
            PriorityCells.Origin origin = origin(level.getBoolean(key + "_own"));
            cell.setText(!has || origin == PriorityCells.Origin.ABOVE ? Component.empty() : words);
            cell.textStyle(style -> style.textColor(origin == PriorityCells.Origin.OWN ? Inks.TITLE
                : PriorityCells.faded(Inks.TITLE)));
            cell.band(has ? tone(LevelSettings.followed(level, key).orElse(scope)) : 0);
            cell.unsaved(changed(scope, key));
            cell.style(style -> style.tooltips(has ? LevelSettings.tips(level, key, words)
                : new Component[0]));
        }
    }

    /** Opens a choice for one setting of a level. */
    private interface Pick {
        void open(UIElement host, CompoundTag level, Consumer<CompoundTag> send);
    }

    private void outline(Optional<LevelCell> cell) {
        if (outlined != null) {
            outlined.source(false);
        }
        outlined = cell.orElse(null);
        cell.ifPresent(source -> source.source(true));
    }

    private Optional<BookDraft> draft() {
        return BookDraft.of(page);
    }

    private boolean changed(UUID scope, String... keys) {
        return draft().filter(draft -> draft.changed(scope, keys)).isPresent();
    }

    private void send(CompoundTag action) {
        send(action, reply -> { });
    }

    private void send(CompoundTag action, Consumer<GroupReply> then) {
        ClientGroups.send(colony, GroupScope.RESIDENT, true, action, then);
    }

    /** A resident's line: the dots, the name and what the resident is doing, before the cells. */
    private final class Person {
        private final Row row = new Row();
        private final Grip grip = new Grip();
        private final Label name = fixed(NAME_WIDTH);
        private final UIElement doing = SignLine.of();
        private UUID resident;
        private Component called = Component.empty();
        private final UIElement unsaved = BookDraft.mark();

        private Person() {
            unsaved.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).right(0).top(1));
            name.addChildren(unsaved);
            UIElement work = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).width(DOING_WIDTH).flexShrink(0));
            work.setOverflowVisible(false);
            work.addChildren(doing);
            drag.member(grip, () -> resident, () -> called);
            row.lead.addChildren(grip, name, work);
            name.addEventListener(UIEvents.CLICK, event -> select(resident));
            name.style(style -> style.tooltips(Component.translatable("folkways.ui.residents.open")));
            name.addClass("folkways_link");
        }

        private void show(CompoundTag entry, int depth, int deepest) {
            resident = UUID.fromString(entry.getString(ID));
            boolean picked = drag.picked(resident);
            grip.picked(picked);
            row.element.style(style -> style.background(picked ? GroupDrag.PICKED : IGuiTexture.EMPTY));
            grip.layout(layout -> layout.marginLeft(depth * LessonsPage.INDENT));
            name.layout(layout -> layout.width(NAME_WIDTH + (deepest - depth) * LessonsPage.INDENT));
            called = Pages.readText(registries, entry.get(NAME));
            unsaved.setDisplay(changed(resident, "name", "look", "group", "access"));
            name.setText(called);
            SignLine.show(doing, Sentence.load(entry.getList(DOING, Tag.TAG_COMPOUND)));
            String who = entry.getString(ID).substring(0, UUID_HEAD);
            Tokens.name(grip, TOKEN + "grip." + who);
            Tokens.name(name, "folkways.resident.name." + who);
            row.show(resident, entry.getCompound("level"), who);
        }
    }

    private static boolean own(CompoundTag level, int trade) {
        int[] own = level.getIntArray(OWN);
        return trade < own.length && own[trade] != 0;
    }

    private Optional<UUID> filed(UUID resident) {
        for (int index = 0; index < roster.size(); index++) {
            if (roster.getCompound(index).getString(ID).equals(resident.toString())) {
                return in(roster.getCompound(index));
            }
        }
        return Optional.empty();
    }

    private void select(UUID resident) {
        CompoundTag told = new CompoundTag();
        told.putUUID(ID, resident);
        told.putBoolean("toggle", true);
        page.sendMessage(SELECT, told);
    }

    private void jump(UUID scope) {
        LevelWindow.open(body, colony, GroupScope.RESIDENT, scope);
    }

    private static Label fixed(int width) {
        Label label = new Label();
        label.setText(Component.empty());
        label.layout(layout -> layout.width(width).height(16).flexShrink(0));
        label.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL).textAlignVertical(Vertical.CENTER));
        label.setOverflowVisible(false);
        return label;
    }

    // The whole roster is sent, for the search to find anyone. Packed, it is small, and passes the limit on how much a
    // tag from the network may hold.
    private Tag packedRoster(Player player) {
        if (--untilRead > 0) {
            return packed;
        }
        CompoundTag now = rosterTag(player);
        untilRead = 1 + now.getList(ROSTER, Tag.TAG_COMPOUND).size() / EVERY_TICK;
        if (!now.equals(told)) {
            told = now;
            var bytes = new ByteArrayOutputStream();
            try {
                NbtIo.writeCompressed(now, bytes);
            } catch (IOException impossible) {
                throw new UncheckedIOException(impossible);
            }
            packed = new ByteArrayTag(bytes.toByteArray());
        }
        return packed;
    }

    private static CompoundTag unpacked(Tag tag) {
        if (!(tag instanceof ByteArrayTag bytes)) {
            return new CompoundTag();
        }
        try {
            return NbtIo.readCompressed(new ByteArrayInputStream(bytes.getAsByteArray()), NbtAccounter.unlimitedHeap());
        } catch (IOException malformed) {
            throw new UncheckedIOException(malformed);
        }
    }

    private CompoundTag rosterTag(Player player) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        Optional<Colony> colony = Pages.colonyOf(player).map(kept -> SettingsDraft.view(player, kept));
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            tag.put(ROSTER, list);
            return tag;
        }
        ResidentGroups groups = ResidentGroups.read(colony.get());
        tag.putUUID("colony", colony.get().id());
        tag.put("groups", GroupReply.groups(colony.get(), GroupScope.RESIDENT));
        for (Body body : Residents.of(colony.get(), level.get().getServer())) {
            CompoundTag row = new CompoundTag();
            row.putString(ID, body.id().toString());
            groups.groupOf(body.id()).ifPresent(group -> row.putUUID("group", group.id()));
            row.put(NAME, Pages.text(player.registryAccess(), Residents.name(colony.get(), body)));
            row.put(DOING, told(body).save());
            row.put("level", levelTag(colony.get(), body.id(), WorkLevel.of(colony.get(), body)));
            list.add(row);
        }
        tag.put(ROSTER, list);
        CompoundTag levels = new CompoundTag();
        levels.put("profiles", LevelSettings.profiles(colony.get()));
        levels.put(GroupTree.COLONY.toString(), levelTag(colony.get(), GroupTree.COLONY));
        groups.groups().keySet().forEach(group -> levels.put(group.toString(), levelTag(colony.get(), group)));
        tag.put("levels", levels);
        return tag;
    }

    private static CompoundTag levelTag(Colony colony, UUID shared) {
        return levelTag(colony, shared, new WorkLevel.Shared(colony, shared));
    }

    private static CompoundTag levelTag(Colony colony, UUID scope, WorkLevel work) {
        CompoundTag tag = LevelSettings.tag(colony, scope);
        List<Vocation> trades = Vocations.all();
        int[] priorities = new int[trades.size()];
        int[] own = new int[trades.size()];
        for (int index = 0; index < priorities.length; index++) {
            Vocation trade = trades.get(index);
            if (work.takes(trade)) {
                int number = work.priority(trade).number();
                priorities[index] = work.allowed(trade) ? number : -number;
                own[index] = work.own(trade).follows() ? 0 : 1;
            }
        }
        tag.putIntArray(PRIORITIES, priorities);
        tag.putIntArray(OWN, own);
        return tag;
    }

    /** The resident's schedule as one line; empty for a resident no schedule is kept for. */
    private static Component scheduleLine(Player player, Body body) {
        if (!body.kind().workDefaults()) {
            return Component.empty();
        }
        Optional<Colony> colony = Pages.colonyOf(player);
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isEmpty() || level.isEmpty()) {
            return Component.empty();
        }
        long dayTime = level.get().getDayTime();
        ScheduleState state = ResidentSchedules.read(colony.get(), dayTime);
        return ScheduleLine.of(state.planOf(body.id()).title(), state.overridden(body.id()),
            state.slotsOf(body.id()), ScheduleClock.slotOf(dayTime));
    }

    private static Sentence told(Body body) {
        return body.doing().map(Sentence::of)
            .orElseGet(() -> Sentence.of(Sentence.word(new Notice(UNASSIGNED, List.of()))));
    }

    private Tag detailTag(Player player) {
        CompoundTag tag = new CompoundTag();
        Optional<Body> body = selected(player, state);
        if (body.isEmpty()) {
            return tag;
        }
        tag.putBoolean(OPEN, true);
        tag.putString(ID, state.selected.toString());
        Optional<Colony> colony = Pages.colonyOf(player).map(kept -> SettingsDraft.view(player, kept));
        tag.put(NAME, Pages.text(player.registryAccess(), colony.map(kept -> Residents.name(kept, body.get()))
            .orElseGet(() -> body.get().mob().getDisplayName())));
        tag.putBoolean(NAMED, inlays.stream().anyMatch(inlay -> inlay.names(body.get())));
        tag.put(DOING, told(body.get()).save());
        tag.put(SCHEDULE, Pages.text(player.registryAccess(), scheduleLine(player, body.get())));
        Sentence marks = Sentence.EMPTY;
        Optional<ServerLevel> level = Pages.levelOf(player);
        if (colony.isPresent() && level.isPresent()) {
            for (ResidentLines linesSource : Enrollments.residentLines(colony.get()).values()) {
                marks = marks.then(linesSource.nameMarks(body.get().id(), colony.get().view(level.get())));
            }
        }
        tag.put("marks", marks.save());
        if (colony.isPresent()) {
            tag.putUUID("colony", colony.get().id());
            tag.put("groups", GroupReply.groups(colony.get(), GroupScope.RESIDENT));
            ResidentGroups.read(colony.get()).groupOf(body.get().id())
                .ifPresent(group -> tag.putUUID("group", group.id()));
            tag.put("level", LevelTag.of(player.getServer(), colony.get(), body.get().id(), false));
        }
        ListTag tracks = new ListTag();
        for (ResourceLocation vocation : Vocations.ids()) {
            CompoundTag track = new CompoundTag();
            track.putString(TRADE, vocation.toString());
            track.putInt(LEVEL, body.get().perks().level(vocation));
            track.putInt(MAX, body.get().perks().maxLevel(vocation));
            track.putInt("xp", body.get().perks().xp(vocation));
            track.putInt("next", body.get().perks().nextLevelXp(vocation));
            track.put("perks", perkTag(body.get().perks().ranks(vocation)));
            tracks.add(track);
        }
        tag.put(TRACKS, tracks);
        tag.put("shared_perks", perkTag(body.get().perks().globalRanks()));
        return tag;
    }

    private static ListTag perkTag(Map<String, Integer> ranks) {
        ListTag perks = new ListTag();
        ranks.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            CompoundTag perk = new CompoundTag();
            perk.putString(ID, entry.getKey());
            perk.putInt("rank", entry.getValue());
            perk.putInt(MAX, PerkPool.maxRank(entry.getKey()));
            perks.add(perk);
        });
        return perks;
    }

    @Override
    public boolean titled() {
        return false;
    }

    private static Optional<Body> selected(Player player, State state) {
        if (state.selected == null) {
            return Optional.empty();
        }
        return owned(player, state.selected).map(OwnedResident::entity);
    }

    private static Optional<OwnedResident> owned(Player player, UUID resident) {
        if (resident == null || !(player instanceof ServerPlayer serverPlayer)) {
            return Optional.empty();
        }
        return authority(player)
            .flatMap(acting -> acting.resident(serverPlayer.server, resident));
    }

    private static Optional<ColonyAuthority> authority(Player player) {
        return player instanceof ServerPlayer serverPlayer
            ? ColonyAuthority.of(serverPlayer, Optional.empty())
            : Optional.empty();
    }

    private static Optional<UUID> in(CompoundTag entry) {
        return entry.hasUUID("group") ? Optional.of(entry.getUUID("group")) : Optional.empty();
    }

    /** What scrolls the roster: the whole book page, not the roster itself. */
    private Optional<ScrollerView> around() {
        for (UIElement up = page.getParent(); up != null; up = up.getParent()) {
            if (up instanceof ScrollerView scroller) {
                return Optional.of(scroller);
            }
        }
        return Optional.empty();
    }

    /** A line of the roster, whether or not it is laid out. */
    private sealed interface Line {
        /** What it stands for, which keeps its element through other lines coming and going. */
        Object key();
    }

    /** The colony or a group, with the cells its residents have. */
    private record Shared(Between said, UUID scope, String who) implements Line {
        @Override
        public Object key() {
            return scope;
        }
    }

    /** The head of the ungrouped, who share nothing. */
    private record Loose(Between said) implements Line {
        @Override
        public Object key() {
            return Loose.class;
        }
    }

    private record Member(CompoundTag entry, int depth) implements Line {
        @Override
        public Object key() {
            return UUID.fromString(entry.getString(ID));
        }
    }

    /** The head of a line that is no resident's, told apart by all it says. */
    private sealed interface Between {
    }

    /** The line of the whole colony. */
    private record Everyone(int count, int width, boolean changed) implements Between {
    }

    /** A group's head, or that of the ungrouped. */
    private record Head(Optional<GroupList.Group> group, String path, int depth, int count, boolean open, boolean held,
        int width, boolean changed) implements Between {
    }

    /** The lines of one group, from its head to its last, to let go of a drag over. */
    private final class Stretch implements GroupDrag.Zone {
        private final int first;
        private final int last;
        private final Optional<UUID> group;

        private Stretch(int first, int last, Optional<UUID> group) {
            this.first = first;
            this.last = last;
            this.group = group;
        }

        @Override
        public Optional<UUID> group() {
            return group;
        }

        @Override
        public boolean holds(float x, float y) {
            int line = lineAt(x, y);
            return line >= first && line <= last;
        }

        @Override
        public void mark(IGuiTexture texture) {
            target.setDisplay(texture != IGuiTexture.EMPTY);
            target.style(style -> style.background(texture));
            target.layout(layout -> layout.top(first * PITCH).height((last - first + 1) * PITCH - 1));
        }
    }

    // The number of the line under a point, a head kept in sight counting where it is seen; -1 for none.
    private int lineAt(float x, float y) {
        if (!GroupDrag.holds(table, x, y)) {
            return -1;
        }
        float at = table.getLocalMouse(x, y).y - table.getPositionY();
        float below = at - stuck - headHeight();
        if (stuck > 0 && below < pinned.size() * PITCH) {
            return below < 0 ? -1 : pinned.get((int) (below / PITCH));
        }
        return at < headHeight() ? -1 : (int) ((at - headHeight()) / PITCH);
    }

    private int headHeight() {
        return columns.bandHeight() + Rows.ROW_HEIGHT;
    }

    /** Which lines the roster has, in order. */
    private final class Plan {
        private final List<CompoundTag> wanted;
        private final boolean searching = !query.isBlank();
        private final int width = LEAD + deepest() * LessonsPage.INDENT;
        private final List<Line> lines = new ArrayList<>();
        // The heads around each line, from the outermost, by number; a head is around itself.
        private final List<List<Integer>> around = new ArrayList<>();
        // Those around a group come before it.
        private final List<Stretch> zones = new ArrayList<>();

        private Plan(List<CompoundTag> wanted) {
            this.wanted = wanted;
            lines.add(new Shared(new Everyone(roster.size(), width, changed(GroupTree.COLONY, "access")),
                GroupTree.COLONY, "colony"));
            // What holds for everyone stays in sight over all of them.
            List<Integer> everyone = List.of(0);
            around.add(everyone);
            List<CompoundTag> loose = wanted.stream().filter(entry -> in(entry).flatMap(groups::find).isEmpty()).toList();
            if (groups.groups().isEmpty()) {
                fill(loose, 0, everyone);
                return;
            }
            groups.under(Optional.empty()).forEach(group -> group(group, 0, everyone));
            // The ungrouped stay even when there are none, for residents to be dragged out to.
            if (!loose.isEmpty() || !searching) {
                int first = lines.size();
                if (head(Optional.empty(), 0, loose.size(), everyone)) {
                    fill(loose, 1, around.getLast());
                }
                zone(first, Optional.empty());
            }
        }

        // A group, the groups in it, then its own residents. A search leaves out those holding nobody it found.
        private void group(GroupList.Group group, int depth, List<Integer> outer) {
            int count = (int) wanted.stream()
                .filter(entry -> in(entry).filter(in -> groups.within(in, group.id())).isPresent()).count();
            if (count == 0 && searching) {
                return;
            }
            int first = lines.size();
            int zone = zones.size();
            zones.add(null);
            if (head(Optional.of(group), depth, count, outer)) {
                List<Integer> within = around.getLast();
                groups.under(Optional.of(group.id())).forEach(inner -> group(inner, depth + 1, within));
                fill(wanted.stream().filter(entry -> in(entry).equals(Optional.of(group.id()))).toList(), depth + 1, within);
            }
            zones.set(zone, new Stretch(first, lines.size() - 1, Optional.of(group.id())));
        }

        private void zone(int first, Optional<UUID> group) {
            zones.add(new Stretch(first, lines.size() - 1, group));
        }

        private boolean head(Optional<GroupList.Group> group, int depth, int count, List<Integer> outer) {
            String token = headToken(group);
            boolean open = searching ? !shut.contains(token) : LessonsPage.opened(token, true);
            Head head = new Head(group, group.map(GroupList.Group::id).map(groups::path).orElse(""), depth, count, open,
                searching, width, group.filter(one -> changed(one.id(), "name", "access")).isPresent());
            lines.add(group.<Line>map(one -> new Shared(head, one.id(), "group." + one.id())).orElseGet(() -> new Loose(head)));
            List<Integer> within = new ArrayList<>(outer);
            within.add(lines.size() - 1);
            around.add(within);
            return open;
        }

        private void fill(List<CompoundTag> residents, int depth, List<Integer> within) {
            for (CompoundTag entry : residents) {
                lines.add(new Member(entry, depth));
                around.add(within);
            }
        }
    }

    /**
     * Lays out the lines near those in sight, each at its own height, and takes away the rest. Unless {@code anew}, the
     * lines are the same as before and only what scrolling brought near is drawn.
     */
    private void lay(boolean anew) {
        int first = 0;
        int last = lines.size();
        var scroller = around();
        if (last > LAID && scroller.isPresent()) {
            UIElement port = scroller.get().viewPort;
            float above = above(scroller.get()) - headHeight();
            first = Math.clamp((int) Math.floor(above / PITCH) - AHEAD, 0, last - LAID);
            last = Math.clamp((int) Math.ceil((above + port.getSizeHeight()) / PITCH) + AHEAD, first + LAID, last);
        }
        // The line being dragged must stay until it is let go, so a drag only adds.
        if (drag.dragging() && !laid.isEmpty()) {
            first = Math.min(first, from);
            last = Math.max(last, to);
        }
        List<Integer> heads = stick(scroller, anew);
        if (!anew && first == from && last == to && heads.equals(pinned)) {
            return;
        }
        from = first;
        to = last;
        pinned = heads;
        Set<Integer> near = new TreeSet<>(pinned);
        for (int index = from; index < to; index++) {
            near.add(index);
        }
        Set<Object> keys = new HashSet<>();
        near.forEach(index -> keys.add(lines.get(index).key()));
        people.entrySet().removeIf(person -> {
            boolean gone = !keys.contains(person.getKey());
            if (gone) {
                spare.add(person.getValue());
            }
            return gone;
        });
        Set<Object> drawn = anew ? Set.of() : Set.copyOf(laid.keySet());
        laid.keySet().retainAll(keys);
        List<UIElement> elements = new ArrayList<>(List.of(target));
        int deepest = deepest();
        for (int index : near) {
            Line line = lines.get(index);
            if (!drawn.contains(line.key())) {
                laid.put(line.key(), draw(line, deepest));
            }
            UIElement element = laid.get(line.key());
            int slot = pinned.indexOf(index);
            float top = (slot < 0 ? index : slot) * PITCH;
            element.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).top(top)
                .height(PITCH));
            if (slot < 0) {
                elements.add(element);
            }
        }
        pins.layout(layout -> layout.height(pinned.size() * PITCH));
        Children.reconcile(Map.of(list, elements,
            pins, pinned.stream().map(index -> laid.get(lines.get(index).key())).toList()));
    }

    /**
     * Keeps the headings in sight once the table's top is scrolled past, and tells which heads to keep under them: those
     * around whatever line would otherwise be the first in sight there, unless it is they themselves.
     */
    private List<Integer> stick(Optional<ScrollerView> scroller, boolean anew) {
        int height = headHeight();
        crown.layout(layout -> layout.height(height));
        float above = scroller.map(this::above).orElse(0f);
        stuck = Math.clamp(above, 0, Math.max(0, lines.size() * PITCH));
        top.layout(layout -> layout.top(stuck));
        top.style(style -> style.background(stuck > 0 ? new ColorRectTexture(Inks.POPUP) : IGuiTexture.EMPTY));
        // A head being dragged must stay where it is until it is let go.
        if (drag.draggingGroup() && !anew) {
            return pinned;
        }
        List<Integer> heads = new ArrayList<>();
        while (stuck > 0) {
            float at = stuck + heads.size() * PITCH;
            int line = (int) (at / PITCH);
            if (line >= lines.size() || around.get(line).size() <= heads.size()) {
                break;
            }
            int head = around.get(line).get(heads.size());
            if (head * PITCH >= at) {
                break;
            }
            heads.add(head);
        }
        return heads;
    }

    // How far the table's top is scrolled past. Told from where the scroll bar stands, which moves before the page does.
    private float above(ScrollerView scroller) {
        float hidden = Math.max(0, scroller.getContainerHeight() - scroller.viewPort.getContentHeight());
        float value = scroller.verticalScroller.getNormalizedValue();
        return (Float.isNaN(value) ? 0 : value) * hidden
            - (table.getPositionY() - scroller.viewContainer.getPositionY());
    }

    // Once the columns outgrow a page short enough to need no up-down bar, LDLib2 lays the sideways view's port at no
    // width, and the whole roster goes out of sight, however it is told to fill or share its room. Only a width in
    // pixels holds, and one set while the page is being laid out is lost, so it is kept here.
    private void hold(ScrollerView matrix) {
        float width = matrix.verticalContainer.getContentWidth();
        if (width > 0 && width != held) {
            held = width;
            matrix.viewPort(port -> port.layout(layout -> layout.minWidth(width)));
        }
    }

    // The headings move with the page, not a tick behind it.
    private void follow() {
        around().map(scroller -> scroller.verticalScroller).filter(bar -> bar != followed).ifPresent(bar -> {
            followed = bar;
            bar.registerValueListener(value -> {
                if (followed == bar) {
                    lay(false);
                }
            });
        });
    }

    private UIElement draw(Line line, int deepest) {
        return switch (line) {
            case Loose loose -> between.computeIfAbsent(loose.said(), this::line);
            // A level residents share has the cells they have, after its head.
            case Shared shared -> {
                Row row = heads.computeIfAbsent(shared.scope(), ignored -> new Row());
                Children.reconcile(row.lead, List.of(between.computeIfAbsent(shared.said(), this::line)));
                row.show(shared.scope(), levels.getCompound(shared.scope().toString()), shared.who());
                yield row.element;
            }
            case Member member -> {
                Person person = people.computeIfAbsent((UUID) member.key(),
                    ignored -> spare.isEmpty() ? new Person() : spare.removeLast());
                person.show(member.entry(), member.depth(), deepest);
                yield person.row.element;
            }
        };
    }

    // The deepest level a resident can stand at. Names further out are wider by as much as they stand further left,
    // so the columns after them line up, and folding a group moves nothing sideways.
    private int deepest() {
        return groups.groups().stream().mapToInt(group -> depth(group) + 1).max().orElse(0);
    }

    private int depth(GroupList.Group group) {
        int depth = 0;
        for (Optional<GroupList.Group> up = group.parent().flatMap(groups::find);
                up.isPresent() && depth < groups.groups().size(); up = up.get().parent().flatMap(groups::find)) {
            depth++;
        }
        return depth;
    }

    private void widen() {
        int deeper = deepest() * LessonsPage.INDENT;
        table.layout(layout -> layout.minWidth(LEADING + deeper + columns.width()));
        bandLead.layout(layout -> layout.width(LEADING + deeper).flexShrink(0));
        nameHeading.layout(layout -> layout.width(NAME_WIDTH + deeper));
    }

    private static String headToken(Optional<GroupList.Group> group) {
        return TOKEN + "groups." + group.map(one -> "group." + one.id()).orElse("none");
    }

    // A head takes the width of the names and no more, so it scrolls sideways with those under it.
    private UIElement line(Between said) {
        return switch (said) {
            case Everyone everyone -> {
                UIElement press = GroupDrag.bare(Rows.icon(new ItemStack(Items.BELL)),
                    Component.translatable("folkways.level.colony"), unsaved(everyone.changed()),
                    Component.literal(String.valueOf(everyone.count())),
                    Component.translatable("folkways.level.colony.tip"),
                    Component.translatable("folkways.ui.residents.count", everyone.count()));
                Tokens.name(press, TOKEN + "colony");
                UIElement line = Rows.strip().addChildren(GroupDrag.blank(), press,
                    GroupDrag.gear(TOKEN + "groups.settings.colony", "folkways.level.colony.open",
                        () -> jump(GroupTree.COLONY)));
                line.layout(layout -> layout.width(everyone.width()).flexShrink(0).gapAll(2));
                yield line;
            }
            case Head head -> {
                String token = headToken(head.group());
                Consumer<Boolean> turned = open -> {
                    if (head.held() && !open) {
                        shut.add(token);
                    } else {
                        shut.remove(token);
                    }
                    showRoster();
                };
                Component number = Component.literal(String.valueOf(head.count()));
                Component count = Component.translatable("folkways.ui.residents.count", head.count());
                UIElement press = head.group().map(group -> drag.head(group, token, head.open(), head.held(), turned,
                    number, unsaved(head.changed()), Component.literal(head.path()), count)).orElseGet(() -> {
                        Button loose = LessonsPage.branch(token, Component.translatable("folkways.groups.none"),
                            Optional.of(FACE), 0, head.open(), head.held(), turned);
                        loose.layout(layout -> layout.width(0).flexGrow(1).flexShrink(1).minWidth(0));
                        loose.addChildren(FacilitiesPage.count(number));
                        loose.style(style -> style.tooltips(count));
                        return loose;
                    });
                UIElement line = Rows.strip();
                line.layout(layout -> layout.width(head.width()).flexShrink(0).gapAll(2)
                    .paddingLeft(head.depth() * LessonsPage.INDENT));
                line.addChildren(head.group().<UIElement>map(drag::grip).orElseGet(GroupDrag::blank), press);
                head.group().map(drag::gear).ifPresent(line::addChildren);
                yield line;
            }
        };
    }

    private static List<UIElement> unsaved(boolean changed) {
        return changed ? List.of(BookDraft.mark()) : List.of();
    }

    // Lists the residents the search lets through, group by group, with the groups' heads between them.
    private void showRoster() {
        if (!drag.begin()) {
            return;
        }
        drafted = draft().map(BookDraft::version).orElse(0L);
        outline(Optional.empty());
        tones = new GroupTones(groups);
        Predicate<RosterQuery.Entry> asked = RosterQuery.parse(query);
        List<ResourceLocation> trades = Vocations.ids();
        List<CompoundTag> wanted = new ArrayList<>();
        for (int index = 0; index < roster.size(); index++) {
            CompoundTag entry = roster.getCompound(index);
            if (query.isBlank() || asked.test(entry(entry, trades, registries))) {
                wanted.add(entry);
            }
        }
        Plan plan = new Plan(wanted);
        lines = plan.lines;
        around = plan.around;
        Set<Between> said = new HashSet<>();
        for (Line line : lines) {
            if (line instanceof Shared shared) {
                said.add(shared.said());
            } else if (line instanceof Loose loose) {
                said.add(loose.said());
            }
        }
        between.keySet().retainAll(said);
        heads.keySet().removeIf(scope -> !scope.equals(GroupTree.COLONY) && groups.find(scope).isEmpty());
        plan.zones.forEach(drag::zone);
        widen();
        list.layout(layout -> layout.height(lines.size() * PITCH));
        empty.setDisplay(roster.isEmpty());
        unmatched.setDisplay(!roster.isEmpty() && wanted.isEmpty());
        lay(true);
    }

    private RosterQuery.Entry entry(CompoundTag entry, List<ResourceLocation> trades,
            HolderLookup.Provider registries) {
        int[] priorities = entry.getCompound("level").getIntArray(PRIORITIES);
        List<RosterQuery.Trade> known = new ArrayList<>();
        for (int trade = 0; trade < trades.size(); trade++) {
            ResourceLocation id = trades.get(trade);
            known.add(new RosterQuery.Trade(
                List.of(id.getPath(), id.toString()), vocationName(id).getString(),
                trade < priorities.length ? priorities[trade] : BARRED));
        }
        return new RosterQuery.Entry(Pages.readText(registries, entry.get(NAME)).getString(),
            plain(Sentence.load(entry.getList(DOING, Tag.TAG_COMPOUND))), known, FacilityQuery.around(groups, in(entry)));
    }

    // A sentence as words, for the search: its notices and wares by name, its glyphs by what they stand for.
    private static String plain(Sentence sentence) {
        List<String> words = new ArrayList<>();
        for (Sentence.Token token : sentence.tokens()) {
            switch (token) {
                case Sentence.Token.Word word -> words.add(word.notice().component().getString());
                case Sentence.Token.Ware ware -> words.add(
                    BuiltInRegistries.ITEM.get(ware.item()).getDescription().getString());
                case Sentence.Token.Glyph glyph -> glyph.otherwise()
                    .ifPresent(notice -> words.add(notice.component().getString()));
                default -> {
                }
            }
        }
        return String.join(" ", words);
    }

    private void showDetail(Tag tag, HolderLookup.Provider registries) {
        CompoundTag compound = tag instanceof CompoundTag known ? known : new CompoundTag();
        boolean open = compound.getBoolean(OPEN);
        if (detail != null && open != detailShown) {
            detailShown = open;
            if (open) {
                detail.open();
            } else {
                detail.close();
            }
        }
        if (!open) {
            state.filled = "";
            return;
        }
        String showing = compound.getString(ID);

        CompoundTag held = compound.getCompound("level");
        settings.show(held.getCompound(LevelTag.SETTINGS));
        facilities.show(held, registries);
        Component name = Pages.readText(registries, compound.get(NAME));
        SignLine.show(marks, Sentence.load(compound.getList("marks", Tag.TAG_COMPOUND)));
        boolean ownRename = !compound.getBoolean(NAMED);
        if (nameField != null) {
            nameField.setDisplay(ownRename);
        }
        if (renameButton != null) {
            renameButton.setDisplay(ownRename);
        }
        // A name changed or given up elsewhere shows here too; one being typed stays until then.
        String filled = showing + " " + name.getString();
        if (nameField != null && !filled.equals(state.filled)) {
            nameField.setText(name.getString());
            state.filled = filled;
        }
        if (doing != null) {
            SignLine.show(doing, Sentence.load(compound.getList(DOING, Tag.TAG_COMPOUND)));
        }
        if (schedule != null) {
            Component line = Pages.readText(registries, compound.get(SCHEDULE));
            schedule.setText(line);
            schedule.setDisplay(!line.getString().isEmpty());
        }
        if (place != null && !showing.isEmpty()) {
            showPlace(compound, UUID.fromString(showing), name,
                Pages.readText(registries, held.get(LevelTag.COLONY)));
        }
        if (tracks == null) {
            return;
        }
        if (tracksHeading == null) {
            tracksHeading = Rows.heading(Component.translatable("folkways.resident.vocations"));
            sharedHeading = Rows.group(Component.translatable("folkways.resident.shared"));
            sharedPerks = new Perks();
        }
        List<UIElement> wanted = new ArrayList<>();
        wanted.add(tracksHeading);
        ListTag lines = compound.getList(TRACKS, Tag.TAG_COMPOUND);
        VocationGroup shownGroup = null;
        for (int index = 0; index < lines.size(); index++) {
            CompoundTag line = lines.getCompound(index);
            if (line.getInt(LEVEL) == 0) {
                continue;
            }
            ResourceLocation trade = ResourceLocation.parse(line.getString(TRADE));
            VocationGroup kind = Vocations.of(trade).map(Vocation::group).orElse(VocationGroup.OTHER);
            if (kind != shownGroup && !kind.equals(VocationGroup.OTHER)) {
                wanted.add(groupHeadings.computeIfAbsent(kind,
                    ResidentsPage::vocationHeading));
            }
            shownGroup = kind;
            Track track = tradeTracks.computeIfAbsent(trade, Track::new);
            track.show(line);
            wanted.add(track.group);
        }
        ListTag common = compound.getList("shared_perks", Tag.TAG_COMPOUND);
        if (!common.isEmpty()) {
            wanted.add(sharedHeading);
            sharedPerks.show(common);
            wanted.add(sharedPerks.line);
        }
        Children.reconcile(tracks, wanted);
    }

    // The groups the resident is in, in the title, and the way into another.
    private void showPlace(CompoundTag told, UUID resident, Component name, Component colonyName) {
        GroupList known = GroupList.parse(GroupScope.RESIDENT, told.getList("groups", Tag.TAG_COMPOUND));
        Optional<UUID> group = in(told).filter(id -> known.find(id).isPresent());
        path.show(colonyName, true, known, group, name);
        place.setActive(!known.groups().isEmpty());
        place.style(style -> style.tooltips(Component.translatable(known.groups().isEmpty()
            ? "folkways.groups.residents.empty" : "folkways.groups.residents.change")));
        place.setOnClick(event -> Picker.open(place, Component.translatable("folkways.groups.in"),
            known.choices(Component.translatable("folkways.groups.none")),
            group.map(UUID::toString).orElse(GroupList.TOP),
            key -> send(NameEditor.assign(GroupScope.RESIDENT, List.of(resident), GroupList.picked(key)))));
    }

    private static UIElement vocationHeading(VocationGroup group) {
        UIElement heading = Rows.group(Component.translatable(group.translationKey()));
        Tokens.name(heading, "folkways.resident.vocation_group." + Tokens.of(group.id()));
        return heading;
    }

    private static final class Track {
        private final UIElement group = Rows.page();
        private final Label level = Rows.value(Component.empty());
        private final UIElement meter = Rows.meter();
        private final Label progress = Rows.value(Component.empty());
        private final Perks perks = new Perks();

        private Track(ResourceLocation trade) {
            group.addChildren(Rows.strip().addChildren(Rows.name(vocationName(trade)), level),
                Rows.strip().addChildren(meter, progress), perks.line);
        }

        private void show(CompoundTag line) {
            level.setText(Component.translatable("folkways.resident.level", line.getInt(LEVEL), line.getInt(MAX)));
            int xp = line.getInt("xp"), next = line.getInt("next");
            Rows.meterFill(meter, next > 0 ? 100f * xp / next : 100, 0xFF7F943F);
            progress.setText(next > 0 ? Component.literal(xp + "/" + next)
                : Component.translatable("folkways.resident.max_level"));
            perks.show(line.getList("perks", Tag.TAG_COMPOUND));
        }
    }

    private static final class Perks {
        private final UIElement line = Rows.strip().layout(layout -> layout.flexWrap(FlexWrap.WRAP)
            .alignItems(AlignItems.FLEX_START).gapAll(Rows.GAP));
        private final Map<String, Label> labels = new LinkedHashMap<>();

        private void show(ListTag perks) {
            List<UIElement> wanted = new ArrayList<>();
            for (int index = 0; index < perks.size(); index++) {
                CompoundTag perk = perks.getCompound(index);
                String id = perk.getString(ID);
                Label name = labels.computeIfAbsent(id, key -> {
                    Label label = Rows.text(Component.empty());
                    label.layout(layout -> layout.widthPercent(48));
                    label.style(style -> style.tooltips(Component.translatable("folkways.perk." + key + ".desc")));
                    Tokens.name(label, "folkways.resident.perk." + key);
                    return label;
                });
                int max = Math.max(0, perk.getInt(MAX));
                int rank = Math.clamp(perk.getInt("rank"), 0, max);
                name.setText(Component.translatable("folkways.perk.ranked",
                    Component.translatable("folkways.perk." + id), "●".repeat(rank) + "○".repeat(max - rank)));
                wanted.add(name);
            }
            Children.reconcile(line, wanted);
        }
    }
}
