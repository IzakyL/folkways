package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.BoxOffers;
import io.github.izakyl.folkways.core.front.api.ui.Confirms;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Inspector;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Segments;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.net.ZoneImpactPacket;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The inspector of a shape about to become a holding of a kind: how big it is drawn, the kind's settings (those its
 * card shows), what it would pull down or take over, and Confirm, which hands it to the colony; what else the shape can be
 * handed to from here alone (an offer in {@link Category#INSPECTOR}, such as the assistant) stands as an icon in the
 * title bar, beside the close button. Enter
 * hands it over. A kind with nothing worth setting is handed over by Enter at once, as fast as handing it over at its
 * defaults ever was. What it affects comes back from the server on the first press: it is listed in red, marked in
 * the world, and handed over only by a second.
 */
final class KindInspector {
    static final String ID = "folkways_inspector";
    static final String TOKEN = "folkways.inspector";
    private static final float WIDTH = 240f;
    private static final float HEIGHT = 230f;
    private static final int NUMBER_WIDTH = 34;
    private static final float SEGMENTS_ROOM = 120;
    /** How long a shape handed over waits for its card, or for what it affects, before the inspector gives up. */
    private static final long AWAIT_MS = 5000L;
    /** How big an offer's button in the title bar is, the size of the close button beside it. */
    private static final float OFFER_SIZE = 18;
    /** How tall a setting's line is docked over the view from above. */
    private static final int DOCKED_ROW = 20;

    /** The inspector open now, if any, which hears what the shape it handed over would affect. */
    private static KindInspector open;

    private final BookTools.Kind kind;
    private final Pane pane;
    private ColonySettings settings;
    private final Label size = Rows.note(Component.empty());
    private final Label refusal = Rows.text(Component.empty());
    private final UIElement impact = Rows.page();
    private Button confirm;
    private UIElement page;
    private Optional<ZoneImpactPacket> affected = Optional.empty();
    private long sentAt;

    private KindInspector(BookTools.Kind kind, Pane pane) {
        this.kind = kind;
        this.pane = pane;
        this.settings = ColonySettings.byDefault(kind.delegation().schema());
    }

    /** Opens the inspector of the shape drawn now, about to become a holding of this kind. */
    static void open(BookTools.Kind kind) {
        Inspector.open(ID, kind.name(), WIDTH, HEIGHT, pane -> {
            KindInspector inspector = new KindInspector(kind, pane);
            open = inspector;
            return inspector.build();
        });
    }

    /**
     * What a shape handed over would affect, which the server asks to be confirmed: the inspector that handed it says
     * so, and one opens to say it if none is open.
     */
    static void impact(ZoneImpactPacket packet) {
        if (open == null || !open.shown()) {
            Optional<BookTools.Kind> kind = Enrollments.delegation(packet.request().delegation())
                .map(BookTools.Kind::new);
            if (kind.isEmpty()) {
                return;
            }
            Inspector.open(ID, kind.get().name(), WIDTH, HEIGHT, pane -> {
                KindInspector inspector = new KindInspector(kind.get(), pane);
                open = inspector;
                pane.onClose(() -> {
                    if (open == inspector) {
                        open = null;
                    }
                    ColonyHighlightState.conflicts(List.of());
                });
                UIElement built = inspector.build();
                inspector.affect(packet);
                return built;
            });
            return;
        }
        open.affect(packet);
    }

    /** Whether the inspector is in sight: docked now, or the panel on screen. */
    private boolean shown() {
        if (pane instanceof Inspectors.Docked docked) {
            return Dock.shown().orElse(null) == docked;
        }
        ModularUI ui = ModularUI.of(Minecraft.getInstance().screen);
        UIElement root = page;
        while (root != null && root.getParent() != null) {
            root = root.getParent();
        }
        return pane.isOpen() && ui != null && root == ui.ui.getRootElement();
    }

    private UIElement build() {
        UIElement stack = Rows.page();
        stack.addChildren(size);
        List<UIElement> rows = settings();
        if (!rows.isEmpty()) {
            stack.addChildren(Rows.heading(Component.translatable(TOKEN + ".settings")));
            rows.forEach(stack::addChildren);
        }
        refusal.textStyle(style -> style.textColor(Inks.BAD));
        refusal.setDisplay(false);
        impact.setDisplay(false);
        Tokens.name(impact, TOKEN + ".impact");
        stack.addChildren(refusal, impact);
        ScrollerView scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(stack);

        confirm = new Button().setText(Component.translatable(TOKEN + ".confirm"));
        Confirms.mark(confirm, this::confirm);
        // What it confirms, beside the title bar's offers that take the shape elsewhere; then that Enter presses it.
        confirm.style(style -> style.tooltips(Component.translatable(TOKEN + ".confirm.tip", kind.name()),
            Component.translatable("folkways.inspector.enter").withStyle(ChatFormatting.GRAY)));
        confirm.setOnClick(event -> confirm());
        Tokens.name(confirm, TOKEN + ".confirm");
        UIElement actions = Rows.actions();
        offers().forEach(pane::titleAction);
        actions.addChildren(confirm);
        actions.layout(layout -> layout.flexShrink(0));

        page = Rows.page().addChildren(scroller, actions);
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        page.addEventListener(UIEvents.TICK, event -> tick());
        tick();
        return page;
    }

    /**
     * An icon button for each offer made from inspectors alone that takes this shape: it closes the inspector and
     * hands the shape over to the offer.
     */
    private List<UIElement> offers() {
        return BookTools.entries().stream()
            .filter(entry -> entry instanceof BookTools.Offer && entry.category().equals(Category.INSPECTOR)
                && entry.draws(kind.gesture()) && entry.unavailable().isEmpty())
            .map(entry -> (UIElement) offer((BookTools.Offer) entry)).toList();
    }

    private Button offer(BookTools.Offer offer) {
        Button press = new Button().noText();
        press.layout(layout -> layout.width(OFFER_SIZE).height(OFFER_SIZE).flexShrink(0).paddingAll(0)
            .alignItems(AlignItems.CENTER).justifyContent(AlignContent.CENTER));
        Optional<ResourceLocation> mark = BoxOffers.of(offer.idFor(kind.gesture())).flatMap(BoxOffers.Offer::mark);
        press.addChildren(mark.<UIElement>map(texture -> new UIElement()
                .layout(layout -> layout.width(16).height(16).flexShrink(0))
                .style(style -> style.background(SpriteTexture.of(texture.toString()))))
            .orElseGet(() -> Rows.icon(offer.icon())));
        // Beside the colony's confirm button it must not read as a second one: its tooltip says where the shape goes.
        press.style(style -> style.tooltips(offer.name(),
            Component.translatable(TOKEN + ".offer.tip").withStyle(ChatFormatting.GRAY)));
        Tokens.name(press, TOKEN + ".offer." + offer.id());
        press.setOnClick(event -> {
            pane.close();
            BookTools.handTo(offer.key());
        });
        return press;
    }

    private void tick() {
        if (!pane.isOpen()) {
            if (open == this) {
                open = null;
                ColonyHighlightState.conflicts(List.of());
            }
            return;
        }
        boolean waiting = sentAt != 0L;
        // A shape let go of elsewhere leaves nothing to inspect; one handed over waits a moment for its card.
        if (waiting ? Util.getMillis() - sentAt > AWAIT_MS : !BookTools.ready()) {
            pane.close();
            return;
        }
        if (!waiting) {
            BookTools.measure().ifPresent(measured -> size.setText(measured));
        }
        Optional<Component> refused = waiting ? Optional.empty() : BookTools.refusal(kind);
        refusal.setText(refused.orElse(Component.empty()));
        refusal.setDisplay(refused.isPresent());
        confirm.setActive(!waiting && refused.isEmpty());
        confirm.setText(Component.translatable(TOKEN + (waiting ? ".confirming"
            : affected.isPresent() ? ".confirm_anyway" : ".confirm")));
    }

    private void confirm() {
        if (sentAt != 0L) {
            return;
        }
        if (affected.isPresent()) {
            Packets.sendToServer(affected.get().request());
            sentAt = Util.getMillis();
            ColonyHighlightState.conflicts(List.of());
            return;
        }
        if (BookTools.give(kind, settings.save())) {
            sentAt = Util.getMillis();
        }
    }

    private void affect(ZoneImpactPacket packet) {
        affected = Optional.of(packet);
        sentAt = 0L;
        impact.clearAllChildren();
        Label said = Rows.text(packet.affected().copy().withStyle(ChatFormatting.RED));
        impact.addChildren(Rows.heading(Component.translatable(TOKEN + ".affected")), said);
        impact.setDisplay(true);
        ColonyHighlightState.conflicts(packet.anchors());
        tick();
    }

    // ------------------------------------------------------------------------------------------------ settings

    /** A row for each setting the kind declares that can be set here; a list of items is set on its card. */
    private List<UIElement> settings() {
        return kind.delegation().schema().settings().stream().map(this::row).toList();
    }

    private UIElement row(Schema.Setting setting) {
        UIElement row = Rows.row();
        // Docked over the view from above, where the room is the dock's, a setting keeps to a tight line.
        if (pane instanceof Inspectors.Docked) {
            row.layout(layout -> layout.height(DOCKED_ROW).paddingHorizontal(2));
        }
        ItemStack icon = BuiltInRegistries.ITEM.getOptional(setting.icon()).map(ItemStack::new)
            .orElse(ItemStack.EMPTY);
        if (!icon.isEmpty()) {
            row.addChildren(Rows.icon(icon));
        }
        row.addChildren(Rows.name(setting.name()));
        UIElement control;
        if (setting instanceof Schema.Setting.Flag flag) {
            control = flag(flag);
        } else if (setting instanceof Schema.Setting.Count count) {
            control = count(count);
        } else if (setting instanceof Schema.Setting.Hours ignored) {
            throw new IllegalArgumentException("Colony-only setting");
        } else if (setting instanceof Schema.Setting.Choice choice) {
            control = choice(choice);
        } else if (setting instanceof Schema.Setting.Items ignored) {
            Label later = Rows.value(Component.translatable(TOKEN + ".on_card"));
            later.textStyle(style -> style.textColor(Rows.QUIET));
            control = later;
        } else {
            throw new IllegalStateException("Unexpected setting: " + setting);
        }
        Tokens.name(control, TOKEN + ".setting." + setting.key());
        return row.addChildren(control);
    }

    private UIElement flag(Schema.Setting.Flag flag) {
        Toggle box = Tick.bare();
        box.setOn(settings.flag(flag.key()), false);
        box.setOnToggleChanged(on -> settings = settings.with(flag.key(), new ColonySettings.Value.Flag(on)));
        return box;
    }

    private UIElement count(Schema.Setting.Count count) {
        TextField field = new TextField();
        field.setNumbersOnlyInt(count.min(), count.max());
        field.textFieldStyle(style -> style.placeholder(Component.empty()));
        field.setValue(Integer.toString(settings.count(count.key())), false);
        field.setTextResponder(typed -> {
            try {
                int value = Math.max(count.min(), Math.min(count.max(), Integer.parseInt(typed.trim())));
                settings = settings.with(count.key(), new ColonySettings.Value.Count(value));
            } catch (NumberFormatException unfinished) {
                // Half-typed: the last whole number stands.
            }
        });
        field.layout(layout -> layout.width(NUMBER_WIDTH).flexShrink(0));
        return field;
    }

    private UIElement choice(Schema.Setting.Choice choice) {
        List<Picker.Row> rows = choice.options().stream()
            .map(option -> new Picker.Row(option.toString(), Picker.labelOf(option), Picker.iconOf(option))).toList();
        if (Segments.fits(rows, SEGMENTS_ROOM)) {
            return new Segments(TOKEN + ".setting." + choice.key(), rows, settings.choice(choice.key()).toString(),
                picked -> settings = settings.with(choice.key(),
                    new ColonySettings.Value.Choice(PlatformIds.parse(picked))));
        }
        Button press = Rows.wearing();
        press.layout(layout -> layout.widthAuto().minWidth(28).flexShrink(1));
        Runnable show = () -> {
            ResourceLocation held = settings.choice(choice.key());
            press.clearAllChildren();
            ItemStack worn = Picker.iconOf(held);
            if (!worn.isEmpty()) {
                press.addChildren(Rows.icon(worn));
            }
            press.addChildren(Rows.worn(Picker.labelOf(held)));
        };
        press.setOnClick(event -> Picker.open(press, choice.name(), rows, settings.choice(choice.key()).toString(),
            picked -> {
                settings = settings.with(choice.key(), new ColonySettings.Value.Choice(PlatformIds.parse(picked)));
                show.run();
            }));
        show.run();
        return press;
    }
}
