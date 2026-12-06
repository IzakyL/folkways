package io.github.izakyl.folkways.core.build.draft.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Confirms;
import io.github.izakyl.folkways.core.front.api.ui.FilterStacks;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.MissingBlocks;
import io.github.izakyl.folkways.core.build.StructureNbt;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Segments;
import io.github.izakyl.folkways.core.front.api.ui.Taking;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.build.SiteNameField;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.DraftTemplate;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.World;
import io.github.izakyl.folkways.core.build.Hull;
import io.github.izakyl.folkways.core.build.HullToggle;
import io.github.izakyl.folkways.core.build.draft.HullSocket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class DraftPanel {

    public static final String TOKEN = "folkways.draft";

    private static final float PICKER_WIDTH = 180f;
    private static final float PICKER_HEIGHT = 220f;
    private static final int CONTROL_MIN = 28;
    private static final float SEGMENTS_ROOM = 170;
    private static final int NUMBER_WIDTH = 34;
    private static final int MOST_ICONS = 6;
    private static final int PREVIEW_SETTLE_TICKS = 8;

    /**
     * Where a locally drawn site goes: its file, the corner it stands from, the name it was given, and whether a
     * creative player raises it at once rather than handing it to the colony.
     */
    @FunctionalInterface
    interface HandOff {
        void send(CompoundTag file, BlockPos corner, String siteName, boolean raise, boolean autoDamageControl,
            Hull hull);
    }

    /**
     * What the page held when its last preview went out: the pattern, its knobs and the name, and the way it
     * faced, so the page opens on them again and builds what was looked at.
     */
    private record Kept(Hint hint, ResourceLocation pattern, CompoundTag values, String name, Direction front) {
    }

    private static Kept kept;

    /**
     * A drawing under way off the client's thread, the button that asked for it, and what is done with it once it
     * has come back ready.
     */
    private record Asked(CompletableFuture<Drawn> drawn, Button by, Consumer<Drawn.Ready> then) {
    }

    private final Hint hint;
    /** Where a module docks when the mark lies aboard a ship; null on the ground. */
    private Hint.Socket socket;
    /** Whether the docking has been fitted to the sockets the chosen module turned out to have. */
    private boolean snapped;
    private final Label docking = Rows.text(Component.empty());
    private final HandOff handOff;
    private final Taking taking;
    private final List<Pattern> patterns;
    private final Optional<Kept> resumed;
    private final Direction front;

    private final Button patternPress = new Button();
    private final UIElement patternRow = Rows.row();
    private final UIElement knobTable = Rows.table();
    private final Label refusal = Rows.text(Component.empty());
    private final Label missing = Rows.text(Component.empty());
    private final Label empty = Rows.text(Component.empty());
    private final SiteNameField name = new SiteNameField();
    private Button confirm;
    private Button raiseNow;
    private boolean autoDamageControl = true;
    private Hull hull = Hull.GROUND;
    /** The knobs the last preview was drawn with, and how long until changed ones are drawn again. */
    private CompoundTag previewedWith;
    private int previewIn = -1;
    /** Whether the blocks this game lacks have been told, so the next press files the order anyway. */
    private boolean missingTold;

    private Pattern chosen;
    private KnobValues values;
    private Asked asked;

    private DraftPanel(Hint hint, HandOff handOff, Taking taking) {
        this.hint = hint;
        this.handOff = handOff;
        this.taking = taking;
        this.resumed = Optional.ofNullable(kept).filter(held -> held.hint().equals(hint) && taking.previewed());
        // The way the player faced when the page first opened stands until it is built, wherever they have
        // walked off to look at the preview.
        Minecraft minecraft = Minecraft.getInstance();
        this.front = resumed.map(Kept::front).orElseGet(() -> minecraft.player == null
            ? Direction.NORTH : minecraft.player.getDirection().getOpposite());
        // A mark aboard a ship also offers the modules that dock at its sockets.
        if (hint instanceof Hint.Zone zone && minecraft.level != null) {
            this.socket = ShipSnap.snap(minecraft.level, zone.min(), zone.max(), front.getOpposite(), Set.of())
                .orElse(null);
        }
        this.patterns = LocalPatterns.available().stream()
            .filter(pattern -> pattern.accepts(hint) || socket != null && pattern.accepts(socket)
                && Patterns.socketOffered(pattern.id()))
            .sorted(Comparator.comparing(LocalPatterns::local).thenComparing(pattern -> pattern.id().toString()))
            .toList();
    }

    /**
     * A button for the pattern, which opens the ones that fit what was drawn, and the chosen one's knobs under it.
     * What it would build stands in the world beside the inspector and follows the knobs as they are turned, a
     * moment after each turn; the order is filed from what was last drawn.
     */
    static UIElement body(Hint hint, HandOff handOff, Taking taking) {
        return new DraftPanel(hint, handOff, taking).build();
    }

    private UIElement build() {
        // The pattern is picked in a window of its own, opened from the first row; its knobs stand under it.
        patternPress.layout(layout -> layout.widthAuto().minWidth(CONTROL_MIN).flexShrink(1));
        patternPress.setOnClick(event -> pickPattern());
        Tokens.name(patternPress, TOKEN + ".choose");
        patternRow.addChildren(Rows.name(Component.translatable(TOKEN)), patternPress);
        patternRow.setDisplay(!patterns.isEmpty());
        empty.setText(Component.translatable(TOKEN + ".none"));
        empty.setDisplay(patterns.isEmpty());
        docking.setDisplay(false);

        refusal.setDisplay(false);
        missing.textStyle(style -> style.textColor(Inks.BAD));

        confirm = Confirms.mark(new Button().setText(Component.translatable(TOKEN + ".confirm")),
            () -> raise(confirm, false));
        confirm.setOnClick(event -> raise(confirm, false));
        confirm.setDisplay(false);
        Tokens.name(confirm, TOKEN + ".confirm");
        raiseNow = new Button()
            .setText(Component.translatable(TOKEN + ".raise"))
            .setOnClick(event -> raise(raiseNow, true));
        raiseNow.setDisplay(false);
        Tokens.name(raiseNow, TOKEN + ".raise");

        UIElement stack = new UIElement()
            .layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
                .widthPercent(100).gapAll(5))
            .addChildren(empty, patternRow, docking, knobTable, refusal, missing);

        ScrollerView scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(stack);

        Button maintain = new Button().setText(Component.translatable("folkways.build.auto_damage_control.on"));
        maintain.setOnClick(event -> {
            autoDamageControl = !autoDamageControl;
            maintain.setText(Component.translatable("folkways.build.auto_damage_control."
                + (autoDamageControl ? "on" : "off")));
        });
        Tokens.name(maintain, "folkways.build.auto_damage_control");
        Button ship = HullToggle.button(chosen -> hull = chosen);
        // A mark already aboard a ship is built into it; only one on the ground can become a new ship.
        ship.setDisplay(net.neoforged.fml.ModList.get().isLoaded("sable") && DraftOffer.onShip(hint.anchor(), Hull.GROUND) == Hull.GROUND);
        UIElement page = Rows.page().addChildren(scroller, name.row(), maintain, ship, Rows.actions(confirm, raiseNow));
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).minHeight(0));
        // A drawing is taken up only while the page is open; one that comes back after it has closed is let go.
        page.addEventListener(UIEvents.TICK, event -> tick());
        Optional<Pattern> previewed = resumed.flatMap(held -> patterns.stream()
            .filter(pattern -> pattern.id().equals(held.pattern())).findFirst());
        if (previewed.isPresent()) {
            // The preview can stay open across a pattern-library reload.
            choose(previewed.get(), KnobValues.restore(previewed.get().knobs(), resumed.get().values()));
            name.retype(resumed.get().name());
        } else {
            // Nothing is chosen to begin with: the knobs come once a pattern has been picked.
            refresh();
        }
        return page;
    }

    // The patterns stand in folders with a search over them; a click on one takes it and comes back to the page.
    private void pickPattern() {
        Picker picker = new Picker(TOKEN, false).openRoots().immediate(true).outsideClose(true)
            .size(PICKER_WIDTH, PICKER_HEIGHT);
        picker.fill(patterns.stream().map(pattern -> new Picker.Leaf(pattern.id().toString(),
            filedOf(pattern), nameOf(pattern), TOKEN + ".pattern." + Tokens.of(pattern.id()))).toList());
        Set<String> held = chosen == null ? Set.of() : Set.of(chosen.id().toString());
        picker.open(patternPress, Component.translatable(TOKEN + ".choose"), held, picked ->
            patterns.stream().filter(pattern -> picked.contains(pattern.id().toString()))
                .filter(pattern -> pattern != chosen).findFirst().ifPresent(this::choose));
        held.forEach(picker::reveal);
    }

    // Kept under the server's or the player's own; a pack's patterns stand in a folder of their namespace.
    private static String filedOf(Pattern pattern) {
        ResourceLocation id = pattern.id();
        boolean ours = id.getNamespace().equals("folkways_vanilla") || id.getNamespace().equals(Shelves.NAMESPACE);
        return (LocalPatterns.local(pattern) ? "own:" : "shared:") + (ours ? "" : id.getNamespace() + "/")
            + FileNames.decodePath(id.getPath());
    }

    // A pattern's own words come first; the game's language files name the ones that bring none.
    private static Component nameOf(Pattern pattern) {
        return pattern.face().word(language(), Face.TITLE).<Component>map(Component::literal)
            .orElseGet(() -> Component.literal(FileNames.decodePath(pattern.id().getPath())));
    }

    private static String language() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }

    private Component worded(String key, Component otherwise) {
        return chosen.face().word(language(), key).<Component>map(Component::literal).orElse(otherwise);
    }

    private void choose(Pattern pattern) {
        KnobValues restored = KnobValues.of(pattern.knobs());
        try {
            restored = RememberedPatternSettings.load("pattern/" + pattern.id())
                .map(saved -> KnobValues.restore(pattern.knobs(), saved)).orElse(restored);
        } catch (RuntimeException ignored) { }
        choose(pattern, restored);
    }

    private void choose(Pattern pattern, KnobValues held) {
        // What was being drawn for the pattern chosen before is let go.
        asked = null;
        chosen = pattern;
        values = held;
        knobTable.clearAllChildren();
        for (Schema.Setting setting : pattern.knobs().settings()) {
            knobTable.addChildren(new Knob(setting).row);
        }
        refusal.setDisplay(false);
        missing.setText(Component.empty());
        missingTold = false;
        previewedWith = null;
        previewIn = 0;
        snapped = false;
        sayDocking();
        refresh();
    }

    private void refresh() {
        patternPress.setText(chosen == null ? Component.translatable(TOKEN + ".choose") : nameOf(chosen));
        confirm.setDisplay(chosen != null);
        // A creative player may also raise it at once instead of handing it to the colony.
        raiseNow.setDisplay(chosen != null && creative());
        // While a drawing is under way nothing more is asked of it, and the button that asked says it is drawing.
        confirm.setActive(asked == null);
        raiseNow.setActive(asked == null);
        confirm.setText(Component.translatable(asked != null && asked.by() == confirm ? TOKEN + ".drawing"
            : missingTold ? TOKEN + ".confirm_anyway" : TOKEN + ".confirm"));
        raiseNow.setText(Component.translatable(asked != null && asked.by() == raiseNow ? TOKEN + ".drawing"
            : TOKEN + ".raise"));
        name.row().setDisplay(chosen != null);
    }

    // The mark the chosen pattern is drawn over: the socket a module docks at, or what the player marked.
    private Hint marked() {
        return chosen != null && !chosen.accepts(hint) && socket != null ? socket : hint;
    }

    /**
     * Once a module has been drawn, its docking is fitted to the sockets it turned out to have: it moves to the
     * nearest socket aboard it can join, and is drawn again there. Said under the pattern either way.
     */
    private boolean resnap(Drawn.Ready ready) {
        if (socket == null || snapped || !(hint instanceof Hint.Zone zone) || marked() != socket) {
            return false;
        }
        snapped = true;
        Set<String> types = ShipSnap.marked(ready.draft());
        Level level = Minecraft.getInstance().level;
        if (types.isEmpty() || level == null || types.stream()
                .anyMatch(type -> HullSocket.compatible(type, socket.type()))) {
            return false;
        }
        Hint.Socket fitted = ShipSnap.snap(level, zone.min(), zone.max(), front.getOpposite(), types)
            .orElse(socket);
        if (fitted.equals(socket)) {
            return false;
        }
        socket = fitted;
        return true;
    }

    private void sayDocking() {
        boolean docks = socket != null && chosen != null && marked() == socket;
        docking.setDisplay(docks);
        if (docks) {
            docking.setText(socket.type().isEmpty() ? Component.translatable("folkways.ship.dock.free")
                : Component.translatable("folkways.ship.dock", Component.translatable("folkways.ship.socket."
                    + socket.type())));
        }
    }

    private void preview() {
        previewedWith = values.save(chosen.knobs());
        draw(null, ready -> {
            if (resnap(ready)) {
                sayDocking();
                previewIn = 0;
                previewedWith = null;
                return;
            }
            kept = new Kept(hint, chosen.id(), values.save(chosen.knobs()), name.typed(), front);
            taking.preview(ghostsOf(ready));
        });
    }

    private static boolean creative() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.isCreative();
    }

    private void raise(Button by, boolean now) {
        if (chosen == null) {
            return;
        }
        Chosen settings = Chosen.of(chosen.knobs(), values);
        String typed = name.typed();
        draw(by, ready -> {
            Runnable file = () -> {
                if (LocalPatterns.local(chosen)) {
                    handOff.send(fileOf(ready), ready.corner(), typed, now, autoDamageControl, hull);
                } else {
                    DraftOffer.commission(chosen, marked(), settings, front, typed, now, autoDamageControl, hull);
                }
                RememberedPatternSettings.save("pattern/" + chosen.id(), values.save(chosen.knobs()));
                kept = null;
                taking.done();
            };
            // Blocks this game lacks are told in red under the knobs; a second press files the order anyway.
            if (ready.missing().isEmpty() || missingTold) {
                file.run();
            } else {
                missingTold = true;
                refresh();
            }
        });
    }

    /**
     * Draws the chosen pattern here as it is set, over the chunks it reaches as they stand now, on a drafting
     * thread; once it is back, it is handed on, or the page says why it cannot be built.
     */
    private void draw(Button by, Consumer<Drawn.Ready> then) {
        if (chosen == null || asked != null) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        Hint drawn = marked();
        World world = level == null ? World.NONE : chosen.capture(level, drawn);
        // The knobs are copied as they stand, as they may be turned while it is drawn.
        Commission commission = new Commission(drawn, Chosen.of(chosen.knobs(), values), world, front,
            Patterns.seedOf(chosen, drawn));
        asked = new Asked(Drafting.draw(chosen, commission), by, then);
        refusal.setDisplay(false);
        missing.setText(Component.empty());
        refresh();
    }

    private void tick() {
        followKnobs();
        if (asked == null || !asked.drawn().isDone()) {
            return;
        }
        Asked done = asked;
        asked = null;
        refresh();
        checked(done.drawn().join()).ifPresent(done.then());
    }

    /** Knobs turned are drawn again in the world a moment after they stop turning, as long as nothing is drawing. */
    private void followKnobs() {
        if (chosen == null || values == null) {
            return;
        }
        CompoundTag now = values.save(chosen.knobs());
        if (!now.equals(previewedWith) && previewIn < 0) {
            previewIn = PREVIEW_SETTLE_TICKS;
        }
        if (previewIn >= 0 && asked == null && --previewIn < 0) {
            preview();
        }
    }

    /** What came back, if it can be built from here; otherwise the page says why not. */
    private Optional<Drawn.Ready> checked(Drawn drawn) {
        if (drawn instanceof Drawn.Refused refused) {
            return refuse(refused.component());
        }
        Drawn.Ready ready = (Drawn.Ready) drawn;
        missing.setText(MissingBlocks.warning(ready.missing()));
        if (LocalPatterns.local(chosen)) {
            if (!DraftOffer.fits(fileOf(ready))) {
                return refuse(Component.translatable(TOKEN + ".too_big_to_send"));
            }
        }
        refusal.setDisplay(false);
        return Optional.of(ready);
    }

    private Optional<Drawn.Ready> refuse(Component why) {
        refusal.setText(why);
        refusal.setDisplay(true);
        return Optional.empty();
    }

    private static CompoundTag fileOf(Drawn.Ready ready) {
        return DraftTemplate.of(ready, SharedConstants.getCurrentVersion().getDataVersion().getVersion());
    }

    // A cell the world already holds as drawn is left as it stands, and has nothing to show.
    private static List<Ghost> ghostsOf(Drawn.Ready ready) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of();
        }
        // A drawing comes back only when the pattern or knobs change: resolve its target once, not per frame.
        List<Ghost> ghosts = StructureNbt.toBlueprint(fileOf(ready), level.registryAccess(), UUID.randomUUID(),
                "preview", level.getGameTime(), StructureNbt.AirMeaning.EXCAVATE, FolkwaysConfig.maxBuildCells())
            .map(blueprint -> blueprint.confirm(level).blocks().stream()
                .map(cell -> new Ghost(ready.corner().offset(cell.offset()), cell.state(),
                    cell.data().payload(cell.state())))
                .filter(ghost -> !level.getBlockState(ghost.pos()).equals(ghost.state()))
                .toList())
            .orElse(List.of());
        if (ghosts.stream().noneMatch(ghost -> ghost.payload().present())) {
            return ghosts;
        }
        var player = Minecraft.getInstance().player;
        return Ghost.limited(ghosts, 2048, player == null ? ready.corner() : player.blockPosition());
    }

    private static ItemStack stackOf(ResourceLocation item) {
        return BuiltInRegistries.ITEM.getOptional(item).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static ItemFilter filterOf(Face.Option option) {
        String key = option.key();
        return key.startsWith("#")
            ? ItemFilter.tag(ResourceLocation.parse(key.substring(1))) : ItemFilter.item(ResourceLocation.parse(key));
    }

    private static Component naming(ItemFilter filter) {
        if (filter.tag()) {
            return Component.literal("#" + filter.id().getPath());
        }
        ItemStack stack = FilterStacks.of(filter);
        return stack.isEmpty() ? Component.literal(filter.describe()) : stack.getHoverName();
    }

    private final class Knob {

        private final UIElement row = Rows.row();

        private Knob(Schema.Setting setting) {
            UIElement control = switch (setting) {
                case Schema.Setting.Flag flag -> box(flag);
                case Schema.Setting.Count count -> number(count);
                case Schema.Setting.Choice choice -> one(choice);
                case Schema.Setting.Items items -> any(items);
            };
            Tokens.name(control, TOKEN + ".knob." + setting.key());
            ItemStack icon = stackOf(setting.icon());
            if (!icon.isEmpty()) {
                row.addChildren(Rows.icon(icon));
            }
            row.addChildren(Rows.name(worded(setting.key(), setting.name())));
            if (setting instanceof Schema.Setting.Count count) {
                Label range = Rows.value(Component.translatable(TOKEN + ".range", count.min(), count.max()));
                range.textStyle(style -> style.textColor(Rows.QUIET));
                row.addChildren(range);
            }
            row.addChildren(control);
        }

        private UIElement box(Schema.Setting.Flag flag) {
            Toggle box = new Toggle().noText();
            box.setOn(values.flag(flag.key()), false);
            box.setOnToggleChanged(on -> values.set(flag.key(), on));
            box.layout(layout -> layout.flexShrink(0));
            return box;
        }

        // What is typed is held as it is typed, so nothing waits on the field losing focus before Build.
        private UIElement number(Schema.Setting.Count count) {
            TextField field = new TextField();
            field.setNumbersOnlyInt(count.min(), count.max());
            field.textFieldStyle(style -> style.placeholder(Component.empty()));
            field.setValue(Integer.toString(values.count(count.key())), false);
            field.setTextResponder(typed -> {
                try {
                    values.set(count, Integer.parseInt(typed.trim()));
                } catch (NumberFormatException unfinished) {
                    // Half-typed: the last whole number stands.
                }
            });
            field.layout(layout -> layout.width(NUMBER_WIDTH).flexShrink(0));
            return field;
        }

        private UIElement one(Schema.Setting.Choice choice) {
            List<Picker.Row> rows = new ArrayList<>();
            List<Face.Option> offered = chosen.face().offered(choice.key());
            for (int at = 0; at < choice.options().size(); at++) {
                ResourceLocation id = choice.options().get(at);
                Face.Option option = at < offered.size() ? offered.get(at) : null;
                ItemStack icon = option == null ? ItemStack.EMPTY : option.icon().map(DraftPanel::stackOf)
                    .orElse(ItemStack.EMPTY);
                Component label = option == null ? Picker.labelOf(id)
                    : worded(Face.wordOf(choice.key(), option), Picker.labelOf(id));
                rows.add(new Picker.Row(id.toString(), label, icon.isEmpty() ? Picker.iconOf(id) : icon));
            }
            // A few short options stand side by side; a longer choice is picked from a list.
            if (Segments.fits(rows, SEGMENTS_ROOM)) {
                return new Segments(TOKEN + ".knob." + choice.key(), rows, values.choice(choice.key()).toString(),
                    picked -> values.choose(choice, ResourceLocation.parse(picked)));
            }
            Button press = Rows.wearing();
            press.layout(layout -> layout.widthAuto().minWidth(CONTROL_MIN).flexShrink(1));
            Runnable show = () -> {
                String held = values.choice(choice.key()).toString();
                wear(press, rows.stream().filter(each -> each.key().equals(held)).toList());
            };
            press.setOnClick(event -> Picker.open(press, worded(choice.key(), choice.name()), rows,
                values.choice(choice.key()).toString(), picked -> {
                    values.choose(choice, ResourceLocation.parse(picked));
                    show.run();
                }));
            show.run();
            return press;
        }

        // Options this game has not loaded the block of are left out, as a pack may offer another mod's.
        private UIElement any(Schema.Setting.Items items) {
            List<Picker.Row> rows = new ArrayList<>();
            Map<String, ItemFilter> filters = new LinkedHashMap<>();
            for (Face.Option option : chosen.face().offered(items.key())) {
                ItemFilter filter = filterOf(option);
                if (!filter.tag() && !BuiltInRegistries.ITEM.containsKey(filter.id())) {
                    continue;
                }
                ItemStack icon = option.icon().map(DraftPanel::stackOf).orElse(ItemStack.EMPTY);
                Component label = worded(Face.wordOf(items.key(), option), naming(filter));
                ItemStack worn = icon.isEmpty() ? FilterStacks.of(filter) : icon;
                rows.add(new Picker.Row(option.key(), label, worn, filter.id().getNamespace(), filter.tag()
                    ? List.of(filter.id().toString()) : BuiltInRegistries.ITEM.get(filter.id())
                        .builtInRegistryHolder().tags().map(tag -> tag.location().toString()).toList()));
                filters.put(option.key(), filter);
            }
            Button press = Rows.wearing();
            press.layout(layout -> layout.widthAuto().minWidth(CONTROL_MIN).flexShrink(1));
            Runnable show = () -> {
                List<ItemFilter> held = values.filtersOf(items.key());
                wear(press, rows.stream().filter(each -> held.contains(filters.get(each.key()))).toList());
            };
            press.setOnClick(event -> Picker.openMany(press, worded(items.key(), items.name()), rows,
                filters.entrySet().stream().filter(entry -> values.filtersOf(items.key()).contains(entry.getValue()))
                    .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()),
                "folkways.selector", picked -> {
                    values.hold(items.key(), picked.stream().map(filters::get).toList());
                    show.run();
                }));
            show.run();
            return press;
        }

        // One thing held reads as its icon and name; several as their icons in a row; none as "empty".
        private void wear(Button press, List<Picker.Row> held) {
            press.clearAllChildren();
            if (held.isEmpty()) {
                press.addChildren(Rows.worn(Component.translatable(TOKEN + ".empty")));
                return;
            }
            for (Picker.Row each : held.subList(0, Math.min(held.size(), MOST_ICONS))) {
                if (!each.icon().isEmpty()) {
                    press.addChildren(Rows.icon(each.icon()));
                }
            }
            if (held.size() == 1) {
                press.addChildren(Rows.worn(held.get(0).label()));
            } else if (held.size() > MOST_ICONS) {
                press.addChildren(Rows.worn(Component.literal("+" + (held.size() - MOST_ICONS))));
            }
        }
    }
}
