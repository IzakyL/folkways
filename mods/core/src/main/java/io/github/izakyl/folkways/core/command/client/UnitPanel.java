package io.github.izakyl.folkways.core.command.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.KeyMapping;
import io.github.izakyl.folkways.core.card.api.Card;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.card.client.CommandButton;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.combat.api.VehicleProfile;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The selection manages residents, squad orders and vehicle crews. A hull that comes with a facility shows that
 * facility's card above its crew; several hulls show the commands their cards share.
 */
final class UnitPanel implements UnitWindow.Panel {
    static final String KEY = "folkways.rts.unit.";
    private static final int GOOD = Inks.GOOD;
    private static final int BAD = Inks.BAD;
    private static final int RED = Inks.BAD & 0xFFFFFF;
    private static final int RANGE_STEP = 16;
    private static final int RANGE_MAX = 256;
    private static final float TITLE_AND_FRAME = 22 + 22;
    private static final int FACES = 8;
    private static final float FACE = 18;
    private static final float MIN_WIDTH = 120;
    private static final float CREW_WIDTH = 130;
    // The window's frame and the scroll view's padding around the card's rows.
    private static final float FRAME_WIDTH = 16;
    private static final String EDIT_PROFILES = "edit_profiles";

    private final UnitWindow owner;
    private final Optional<UnitSnapshot.Unit> focus;
    private final UnitSnapshot.Unit unit;
    private final List<UnitSnapshot.Unit> vehicles;
    private final Set<UUID> people;
    private final List<UnitSnapshot.Resident> residents;
    private ScrollerView scroller;
    private float height;
    private float chrome = TITLE_AND_FRAME;
    private float widest;
    private final Map<String, Runnable> actions = new java.util.HashMap<>();

    UnitPanel(UnitWindow owner, Optional<UnitSnapshot.Unit> focus, List<UnitSnapshot.Unit> vehicles,
              Set<UUID> people) {
        this.owner = owner;
        this.focus = focus;
        this.unit = focus.orElse(null);
        this.vehicles = vehicles;
        this.people = people;
        this.residents = ClientUnits.snapshot().map(UnitSnapshot::residents).orElse(List.of());
    }

    @Override
    public Component title() {
        if (unit != null && unit.kind() == UnitSnapshot.Kind.SQUAD) {
            return Component.translatable(KEY + "squad_title", unit.members().size());
        }
        if (unit != null) {
            return unit.name();
        }
        return Component.translatable(KEY + "selected", people.size() + vehicles.size());
    }

    @Override
    public float preferredHeight() {
        return height + chrome;
    }

    public float scroll() {
        return scroller == null ? 0 : scroller.verticalScroller.getValue();
    }

    public void scroll(float value) {
        if (scroller != null && value > 0) {
            scroller.verticalScroller.setValue(value);
        }
    }

    // ---------------------------------------------------------------- command card

    @Override
    public UIElement commands() {
        chrome = Window.COMPACT_CHROME;
        UIElement page = Rows.page();
        page.addChildren(faces());
        UnitWindow.Host host = owner.host();
        boolean anyVehicle = !vehicles.isEmpty();

        UIElement movement = Rows.table();
        Tokens.name(movement, KEY + "movement");
        if (!people.isEmpty() && !anyVehicle) {
            movement.addChildren(
                movement("move", Items.LEATHER_BOOTS, CombatController.Command.MOVE, false, host),
                movement("attack", Items.IRON_SWORD, CombatController.Command.ATTACK, true, host),
                stopButton(host),
                followButton(host));
            CommandButton loot = icon("loot", Items.CHEST, Component.translatable(KEY + "loot"),
                Component.translatable(KEY + "loot.tip", UnitGroups.MAX_LOOT_SIDE));
            if (host.armed() == CombatController.Command.LOOT) {
                loot.addClass("folkways_chosen");
            }
            act(loot, "loot", () -> host.arm(CombatController.Command.LOOT));
            movement.addChildren(loot);
        }
        if (unit != null && unit.kind() == UnitSnapshot.Kind.SQUAD) {
            CommandButton more = icon("details", Items.BOOK, Component.translatable(KEY + "details"),
                Component.translatable(KEY + "details.tip"));
            if (owner.detailsOpen()) {
                more.addClass("folkways_chosen");
            }
            act(more, "details", owner::toggleDetails);
            movement.addChildren(more);
        }
        operations(movement);
        if (!movement.getChildren().isEmpty()) {
            page.addChildren(movement);
            grow(groupHeight(movement));
        }

        UIElement seats = Rows.table();
        Tokens.name(seats, KEY + "crew");
        CommandButton board = icon("board", Items.MINECART, Component.translatable(KEY + "board"),
            Component.translatable(people.isEmpty() ? KEY + "board.tip" : KEY + "board.pick.tip"));
        if (host.armed() == CombatController.Command.BOARD) {
            board.addClass("folkways_chosen");
        }
        act(board, "board", () -> {
            if (people.isEmpty()) {
                vehicles.forEach(vehicle -> owner.track(ClientUnits.board(vehicle.id(), List.of()), vehicle.id()));
            } else {
                host.arm(CombatController.Command.BOARD);
            }
        });
        seats.addChildren(board);
        if (unit != null && unit.kind() == UnitSnapshot.Kind.SQUAD && people.equals(Set.copyOf(unit.members()))) {
            CommandButton disband = icon("disband", Items.SHEARS, Component.translatable(KEY + "disband"),
                Component.translatable(KEY + "disband.tip"));
            act(disband, "disband", () -> owner.track(ClientUnits.disband(unit.id(), unit.members()), unit.id()));
            seats.addChildren(disband);
        }
        if (anyVehicle) {
            CommandButton leave = icon("disembark", Items.OAK_DOOR, Component.translatable(KEY + "disembark"),
                Component.translatable(KEY + "disembark.tip"));
            leave.setActive(vehicles.stream().anyMatch(vehicle -> vehicle.seats().stream()
                .anyMatch(seat -> seat.occupant().isPresent())));
            act(leave, "disembark", () -> vehicles.forEach(vehicle ->
                owner.track(ClientUnits.leave(vehicle.id(), -1), vehicle.id())));
            seats.addChildren(leave);
            // Squads that embarked as passengers get down as squads; crew stay at their posts.
            if (vehicles.stream().anyMatch(UnitSnapshot.Unit::passengers)) {
                CommandButton unload = icon("unload", Items.LADDER, Component.translatable(KEY + "unload"),
                    Component.translatable(KEY + "unload.tip"));
                act(unload, "unload", () -> vehicles.stream().filter(UnitSnapshot.Unit::passengers).forEach(vehicle ->
                    owner.track(ClientUnits.unload(vehicle.id()), vehicle.id())));
                seats.addChildren(unload);
            }
            CommandButton giveUp = icon("release_ownership", Items.WHITE_BANNER,
                Component.translatable(KEY + "release_ownership"),
                Component.translatable(KEY + "release_ownership.tip"));
            giveUp.setActive(vehicles.stream().allMatch(vehicle -> vehicle.owner().isPresent()));
            act(giveUp, "release_ownership", () -> vehicles.forEach(vehicle ->
                owner.track(ClientUnits.releaseOwnership(vehicle.id()), vehicle.id())));
            seats.addChildren(giveUp);
        }
        if (vehicles.size() == 1) {
            seats.addChildren(profileButton(vehicles.getFirst()));
        }
        grow(groupHeight(seats));
        if (anyVehicle) {
            seats.addChildren(CrewGroup.releaseIdle(KEY + "release_idle", Component.translatable(KEY + "release_idle"),
                Component.translatable(KEY + "release_idle.tip"),
                vehicles.stream().allMatch(UnitSnapshot.Unit::releaseWhenIdle), on -> vehicles.forEach(vehicle ->
                    owner.track(ClientUnits.releaseWhenIdle(vehicle.id(), on), vehicle.id()))));
            grow(CrewGroup.TOGGLE);
        }
        page.addChildren(seats);
        scroller = UnitWindow.scroller();
        scroller.addScrollViewChild(page);
        Tokens.name(scroller, KEY + "body");
        return scroller;
    }

    /** The commands every selected hull's facility card has, each sent to all of them. */
    private void operations(UIElement table) {
        if (vehicles.isEmpty()) {
            return;
        }
        List<Card.Element> shared = new ArrayList<>(card(vehicles.getFirst()));
        vehicles.stream().skip(1).forEach(vehicle -> shared.retainAll(card(vehicle)));
        int slot = 0;
        for (Card.Element element : shared) {
            String routine;
            Optional<Card.Label> label;
            Optional<ResourceLocation> icon;
            Component tip;
            switch (element) {
                case Card.Element.Button button -> {
                    routine = button.routine();
                    label = button.label();
                    icon = button.icon();
                    tip = Component.translatable("folkways.rts.facility.button.tip");
                }
                case Card.Element.Target target -> {
                    routine = target.routine();
                    label = target.label();
                    icon = target.icon();
                    tip = Component.translatable("folkways.rts.facility."
                        + (target.defaultCommand() ? "target.default" : "target.tip"));
                }
                case Card.Element.Choice choice when choice.run().isPresent() -> {
                    routine = choice.run().orElseThrow();
                    label = choice.label();
                    icon = choice.icon();
                    tip = Component.translatable("folkways.card.choice.open");
                }
                default -> {
                    continue;
                }
            }
            // Move, attack and stop keep the keys residents answer to; the rest take the card's slots in order.
            KeyMapping key = CombatKeys.CARD.get(routine);
            String token = key != null ? routine : CombatKeys.facility(slot);
            if (key == null) {
                key = CombatKeys.facilityKey(slot++);
            }
            Component title = label.map(Card.Label::component).orElse(Component.literal(routine));
            CommandButton press = new CommandButton(new ItemStack(icon.flatMap(BuiltInRegistries.ITEM::getOptional)
                .orElse(Items.LEVER))).key(key).press().menuRow(title);
            widest = Math.max(widest, press.width());
            Tokens.name(press, KEY + "operation." + routine);
            press.byDefault(element instanceof Card.Element.Target target && target.defaultCommand());
            if (owner.host().picking(element) || vehicles.stream().allMatch(vehicle ->
                    routine.equals("altitude_" + lower(vehicle.altitude())))) {
                press.addClass("folkways_chosen");
            }
            List<UnitSnapshot.Unit> ready = vehicles.stream().filter(vehicle -> refusal(vehicle, element).isEmpty())
                .toList();
            press.setActive(!ready.isEmpty());
            Component name = key == null ? title : title.copy().append(Component.literal(" [")
                .append(key.getTranslatedKeyMessage()).append("]").withStyle(ChatFormatting.GRAY));
            press.style(style -> style.tooltips(name, ready.isEmpty() ? Component.translatable(
                "folkways.rts.facility.disabled." + refusal(vehicles.getFirst(), element).orElseThrow())
                .withStyle(ChatFormatting.RED) : tip));
            act(press, token, () -> {
                if (element instanceof Card.Element.Target target) {
                    UnitSnapshot.Unit first = ready.getFirst();
                    owner.pickFacilityTarget(first.id(), card(first).indexOf(target), target);
                } else if (element instanceof Card.Element.Choice choice) {
                    choose(press, title, choice, ready);
                } else {
                    ready.forEach(vehicle -> owner.track(ClientUnits.runFacility(vehicle.id(), routine), vehicle.id()));
                }
            });
            table.addChildren(press);
        }
    }

    /** Opens a choice's options; the one picked is ordered of every hull that can take it. */
    private void choose(UIElement anchor, Component title, Card.Element.Choice choice,
            List<UnitSnapshot.Unit> ready) {
        List<Picker.Row> rows = new ArrayList<>();
        for (int option = 0; option < choice.options().size(); option++) {
            Component name = choice.label(option).isEmpty()
                ? Component.translatable(KEY + "option." + choice.options().get(option))
                : Component.literal(choice.label(option));
            rows.add(new Picker.Row(Integer.toString(option), name, ItemStack.EMPTY));
        }
        owner.popup(Picker.open(anchor, title, rows, null, picked -> ready.forEach(vehicle -> owner.track(
            ClientUnits.chooseFacility(vehicle.id(), card(vehicle).indexOf(choice), choice.param(),
                Integer.parseInt(picked)), vehicle.id()))));
    }

    static List<Card.Element> card(UnitSnapshot.Unit vehicle) {
        return vehicle.facility().map(facility -> facility.card().elements()).orElse(List.of());
    }

    /** Why the hull's card cannot take this command now, once the server has said. */
    private static Optional<String> refusal(UnitSnapshot.Unit vehicle, Card.Element element) {
        return ClientUnits.facilityStatus(vehicle.id()).map(status -> status.disabled().get(
            switch (element) {
                case Card.Element.Button button -> button.routine();
                case Card.Element.Choice choice -> Card.Element.Choice.statusKey(card(vehicle).indexOf(choice));
                default -> Card.Element.Target.statusKey(card(vehicle).indexOf(element));
            }));
    }

    // Rows.table spaces rows one pixel apart. The page leaves five between groups.
    private static float groupHeight(UIElement group) {
        return group.getChildren().size() * (CommandButton.ROW_HEIGHT + 1) - 1 + 5;
    }

    /** Fit the longest command and keep the selection portraits on a single line. */
    @Override
    public float preferredWidth() {
        int count = people.size() + vehicles.size();
        float faces = Math.min(FACES, count) * (FACE + 2) + (count > FACES ? 24 : 0);
        float commands = vehicles.isEmpty() ? widest : Math.max(widest, CREW_WIDTH);
        float caption = Math.min(Window.compactTitleWidth(title()), UnitWindow.WIDTH - FRAME_WIDTH);
        float content = Math.max(caption, Math.max(commands, faces));
        return Math.max(MIN_WIDTH, content + FRAME_WIDTH);
    }

    @Override
    public boolean press(String token) {
        Runnable action = actions.get(token);
        if (action == null) {
            return false;
        }
        action.run();
        return true;
    }

    private CommandButton icon(String name, net.minecraft.world.item.Item item, Component title, Component tip) {
        CommandButton press = new CommandButton(new ItemStack(item)).key(CombatKeys.CARD.get(name)).press()
            .menuRow(title);
        widest = Math.max(widest, press.width());
        Tokens.name(press, KEY + name);
        press.style(style -> style.tooltips(named(name, title), tip));
        return press;
    }

    /** The button's name with its hotkey, as the title line of its tooltip. */
    private static Component named(String name, Component title) {
        var key = CombatKeys.CARD.get(name);
        return key == null ? title : title.copy().append(Component.literal(" [").append(key.getTranslatedKeyMessage())
            .append("]").withStyle(ChatFormatting.GRAY));
    }

    /** What a left click on the button does, also run by its hotkey. */
    private void act(CommandButton press, String name, Runnable action) {
        if (press.isActive()) {
            actions.put(name, action);
        }
        press.setOnClick(event -> {
            if (event.button == 0) {
                action.run();
            }
        });
    }

    /**
     * Move or Attack: a left click arms it for the next world click; a right click makes it what a plain
     * right-click on the ground does, marked by a gold frame. M and G arm Move and Attack from the keyboard.
     */
    private CommandButton movement(String name, net.minecraft.world.item.Item item, CombatController.Command command,
                                   boolean attack, UnitWindow.Host host) {
        boolean byDefault = host.attackMoveDefault() == attack;
        CommandButton press = icon(name, item, Component.translatable(KEY + name),
            Component.translatable(KEY + name + ".tip"));
        press.byDefault(byDefault);
        press.style(style -> style.tooltips(named(name, Component.translatable(KEY + name)),
            Component.translatable(KEY + name + ".tip"),
            Component.translatable(byDefault ? KEY + "default.on" : KEY + "default.set")
                .withStyle(ChatFormatting.GOLD)));
        if (host.armed() == command) {
            press.addClass("folkways_chosen");
        }
        act(press, name, () -> host.arm(command));
        press.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 1) {
                host.attackMoveDefault(attack);
            }
        });
        return press;
    }

    /** The selection at a glance: one face per resident or vehicle, a click narrows the selection to it. */
    private UIElement faces() {
        UIElement strip = Rows.strip();
        strip.layout(layout -> layout.gapAll(2).minHeight(FACE));
        List<UUID> shown = new ArrayList<>();
        vehicles.forEach(vehicle -> shown.add(vehicle.id()));
        shown.addAll(people);
        for (UUID id : shown.subList(0, Math.min(FACES, shown.size()))) {
            boolean vehicle = vehicles.stream().anyMatch(entry -> entry.id().equals(id));
            Button face = new Button().noText();
            face.addClass("folkways_nav");
            face.layout(layout -> layout.width(FACE).height(FACE).paddingAll(0).flexShrink(0));
            Tokens.name(face, KEY + "face." + id);
            face.addChildren(new UnitFace(id, (int) FACE, false));
            Component name = vehicle ? vehicles.stream().filter(entry -> entry.id().equals(id)).findFirst()
                .map(UnitSnapshot.Unit::name).orElse(Component.empty()) : occupantName(id);
            face.style(style -> style.tooltips(name, Component.translatable(KEY + "member.select")));
            face.setOnClick(event -> {
                if (vehicle) {
                    owner.host().selectVehicle(id);
                } else {
                    owner.host().selectResidents(Set.of(id));
                }
            });
            strip.addChildren(face);
        }
        if (shown.size() > FACES) {
            Label more = Rows.value(Component.literal("+" + (shown.size() - FACES)));
            more.textStyle(style -> style.textColor(Rows.QUIET));
            strip.addChildren(more);
        }
        if (unit != null && unit.kind() == UnitSnapshot.Kind.SQUAD || vehicles.isEmpty()) {
            Component orders = owner.host().orders();
            strip.style(style -> style.tooltips(orders));
        }
        grow(FACE + 5);
        return strip;
    }

    /** A click follows this player; a right click picks somebody else to follow. */
    private CommandButton followButton(UnitWindow.Host host) {
        CommandButton follow = icon("follow", Items.LEAD, Component.translatable(KEY + "follow"),
            Component.translatable(KEY + "follow.tip"));
        if (host.armed() == CombatController.Command.FOLLOW) {
            follow.addClass("folkways_chosen");
        }
        act(follow, "follow", host::follow);
        follow.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 1) {
                host.arm(CombatController.Command.FOLLOW);
            }
        });
        return follow;
    }

    private CommandButton stopButton(UnitWindow.Host host) {
        CommandButton stop = icon("stop", Items.BARRIER, Component.translatable(KEY + "stop"),
            Component.translatable(KEY + "stop.tip"));
        act(stop, "stop", host::stop);
        return stop;
    }

    private CommandButton profileButton(UnitSnapshot.Unit vehicle) {
        Optional<VehicleProfile> bound = ClientUnits.vehicleProfile(vehicle.id());
        CommandButton change = icon("profile.change", Items.NAME_TAG, Component.translatable(KEY + "profile.button"),
            Component.empty());
        List<VehicleProfile> offered = vehicle.vehicle().map(readiness -> ClientUnits.vehicleProfiles().stream()
            .filter(profile -> profile.type().equals(readiness.type())).toList()).orElse(List.of());
        List<Integer> missing = vehicle.vehicle().map(Vehicles.Readiness::missingSeats).orElse(List.of());
        Component current = Component.translatable(KEY + "profile_fold", bound
            .<Component>map(VehicleProfile::displayName).orElse(Component.translatable(KEY + "profile.none")));
        if (missing.isEmpty()) {
            change.style(style -> style.tooltips(Component.translatable(KEY + "profile.button"), current,
                Component.translatable(KEY + "profile.change.tip")));
        } else {
            change.style(style -> style.tooltips(Component.translatable(KEY + "profile.button"), current,
                Component.translatable(KEY + "crew.short", missing.size()).withColor(RED),
                Component.translatable(KEY + "profile.change.tip")));
        }
        change.setOnClick(event -> {
            List<Picker.Row> rows = new ArrayList<>(offered.stream().map(profile -> new Picker.Row(
                profile.id().toString(), profile.displayName(), ItemStack.EMPTY)).toList());
            rows.add(new Picker.Row(EDIT_PROFILES, Component.translatable(KEY + "profile.edit")
                .withStyle(ChatFormatting.ITALIC), ItemStack.EMPTY));
            owner.popup(Picker.open(change, Component.translatable(KEY + "profile.change"), rows,
                bound.map(profile -> profile.id().toString()).orElse(null), picked -> {
                    if (EDIT_PROFILES.equals(picked)) {
                        ClientUnits.editVehicleProfiles();
                    } else {
                        owner.track(ClientUnits.bindVehicleProfile(vehicle.id(), UUID.fromString(picked)),
                            vehicle.id());
                    }
                }));
        });
        return change;
    }

    // ---------------------------------------------------------------- details

    public UIElement details() {
        UIElement page = Rows.page();
        page.addChildren(heading(Component.translatable(KEY + "members", unit.members().size())));
        UIElement table = Rows.table();
        for (UUID member : unit.members()) {
            table.addChildren(member(member));
        }
        page.addChildren(table);
        grow(unit.members().size() * (Rows.ROW_HEIGHT + 1) + 5);
        if (!unit.weapons().isEmpty()) {
            page.addChildren(heading(Component.translatable(KEY + "rules")));
            for (Map.Entry<String, Component> weapon : unit.weapons().entrySet()) {
                UIElement rules = card();
                Label name = Rows.name(weapon.getValue());
                rules.addChildren(line(name));
                rule(rules, weapon.getKey(), unit.weaponRules().getOrDefault(weapon.getKey(), WeaponRules.DEFAULT));
                page.addChildren(rules);
                grow(20);
            }
        }
        scroller = UnitWindow.scroller();
        scroller.addScrollViewChild(page);
        Tokens.name(scroller, KEY + "details.body");
        return scroller;
    }

    // ---------------------------------------------------------------- squad

    private UIElement member(UUID member) {
        Button row = new Button().noText();
        row.addClass("folkways_nav");
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).height(Rows.ROW_HEIGHT)
            .alignItems(AlignItems.CENTER).gapAll(Rows.GAP).paddingAll(2).flexShrink(0));
        Tokens.name(row, KEY + "member." + member);
        Entity body = CombatController.seen(member);
        Component name = residents.stream().filter(resident -> resident.id().equals(member)).findFirst()
            .map(UnitSnapshot.Resident::name)
            .orElse(body == null ? Component.translatable(KEY + "unknown") : body.getDisplayName());
        Label who = Rows.name(name);
        row.addChildren(new UnitFace(member, 18, false), who);
        if (body instanceof LivingEntity living) {
            Label health = Rows.value(Component.translatable(KEY + "hp", Mth.ceil(living.getHealth()),
                Mth.ceil(living.getMaxHealth())));
            health.textStyle(style -> style.textColor(living.getHealth() / Math.max(1, living.getMaxHealth()) > .5F
                ? Rows.QUIET : BAD));
            row.addChildren(health);
        }
        row.style(style -> style.tooltips(Component.translatable(KEY + "member.select")));
        row.setOnClick(event -> owner.host().selectResidents(Set.of(member)));
        return row;
    }

    // ---------------------------------------------------------------- shared

    /** Mode, range limit and indirect fire for one weapon key, sent as one whole rule on every change. */
    private void rule(UIElement card, String key, WeaponRules.Rule rule) {
        String token = KEY + "rule." + key.replace(':', '.').replace('/', '.');
        UIElement modes = Rows.strip();
        modes.layout(layout -> layout.gapAll(2));
        for (WeaponRules.Mode mode : WeaponRules.Mode.values()) {
            Button press = button(Component.translatable(KEY + "rule." + lower(mode)), token + "." + lower(mode));
            press.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
            press.style(style -> style.tooltips(Component.translatable(KEY + "rule." + lower(mode) + ".tip")));
            if (mode == rule.mode()) {
                press.addClass("folkways_chosen");
            }
            press.setOnClick(event -> send(key, new WeaponRules.Rule(mode, rule.range(), rule.indirect())));
            modes.addChildren(press);
        }
        card.addChildren(modes);
        Button less = Rows.act();
        less.setText(Component.literal("-"));
        less.enableText();
        Tokens.name(less, token + ".closer");
        less.setActive(rule.range() > 0);
        less.setOnClick(event -> send(key, new WeaponRules.Rule(rule.mode(),
            Math.max(0, rule.range() - RANGE_STEP), rule.indirect())));
        Label range = Rows.value(rule.range() == 0 ? Component.translatable(KEY + "range.any")
            : Component.translatable(KEY + "range.blocks", (int) rule.range()));
        range.layout(layout -> layout.width(40).flexShrink(0));
        range.textStyle(style -> style.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER));
        Tokens.name(range, token + ".range");
        Button more = Rows.act();
        more.setText(Component.literal("+"));
        more.enableText();
        Tokens.name(more, token + ".farther");
        more.setActive(rule.range() < RANGE_MAX);
        more.setOnClick(event -> send(key, new WeaponRules.Rule(rule.mode(),
            rule.range() == 0 ? RANGE_STEP : Math.min(RANGE_MAX, rule.range() + RANGE_STEP), rule.indirect())));
        Button indirect = button(Component.translatable(rule.indirect() ? KEY + "indirect.on" : KEY + "indirect.off"),
            token + ".indirect");
        if (rule.indirect()) {
            indirect.addClass("folkways_chosen");
        }
        indirect.style(style -> style.tooltips(Component.translatable(KEY + "indirect.tip")));
        indirect.setOnClick(event -> send(key, new WeaponRules.Rule(rule.mode(), rule.range(), !rule.indirect())));
        // The range stepper explains itself on hover instead of spending a label's width.
        for (UIElement part : List.of(less, range, more)) {
            part.style(style -> style.tooltips(Component.translatable(KEY + "range")));
        }
        card.addChildren(line(less, range, more, Rows.spacer(), indirect));
        grow(20 + 22 + 22 + 8 + 5);
    }

    private void send(String key, WeaponRules.Rule rule) {
        owner.track(ClientUnits.weaponRule(unit.id(), key, rule), unit.id());
    }

    private Component occupantName(UUID id) {
        Entity body = CombatController.seen(id);
        Component name = residents.stream().filter(resident -> resident.id().equals(id)).findFirst()
            .map(UnitSnapshot.Resident::name)
            .orElse(body == null ? Component.translatable(KEY + "unknown") : body.getDisplayName());
        return name;
    }

    static Component action(String action) {
        return Component.translatable(action);
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static UIElement line(UIElement... children) {
        UIElement line = Rows.strip();
        line.layout(layout -> layout.minHeight(16).gapAll(Rows.GAP));
        return line.addChildren(children);
    }

    private static UIElement card() {
        UIElement card = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .widthPercent(100).paddingAll(4).gapAll(3).flexShrink(0));
        card.addClass("folkways_card");
        return card;
    }

    private UIElement heading(Component text) {
        grow(18 + 5);
        return Rows.heading(text);
    }

    private static Button button(Component text, String token) {
        Button press = new Button().setText(text);
        press.layout(layout -> layout.flexShrink(0));
        Tokens.name(press, token);
        return press;
    }

    private void grow(float by) {
        height += by;
    }
}
