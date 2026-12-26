package io.github.izakyl.folkways.core.build.district.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The district settings window and its pickers, on an LDLib2 desk whose widget receives input before the brush,
 * and the card of the district picked, docked down the right ({@link DistrictCard}).
 */
final class DistrictWindow {

    static final DistrictWindow WINDOW = new DistrictWindow();

    private Screen screen;
    private ModularUI ui;
    private UIElement desk;
    private DistrictCard docked;
    private final Set<Integer> captured = new HashSet<>();
    private Dialog popup;
    private Dialog picker;

    private DistrictWindow() {
    }

    // -------------------------------------------------------------------------------------------- the widget

    void attach(Screen target, Consumer<GuiEventListener> add) {
        if (!Overhead.activeScreen() || Minecraft.getInstance().screen != target) {
            return;
        }
        if (screen != target) {
            detach();
            screen = target;
            UIElement root = new UIElement().layout(layout -> layout.widthPercent(100).heightPercent(100));
            root.addClass("folkways_desk");
            root.setAllowHitTest(false);
            DeskTextures.installPopups(root);
            desk = root;
            ui = new ModularUI(UI.of(root, List.of(
                StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
                StylesheetManager.INSTANCE.getStylesheetSafe(
                    PlatformIds.of("folkways_core", "lss/desk.lss")))),
                Minecraft.getInstance().player);
        }
        ui.setScreenAndInit(target);
        add.accept(ui.getWidget());
    }

    void detach() {
        if (ui != null) {
            ui.onRemoved();
        }
        ui = null;
        screen = null;
        desk = null;
        captured.clear();
        popup = null;
        picker = null;
    }

    private boolean attachedTo(Screen target) {
        return ui != null && screen == target;
    }

    private boolean active() {
        return OverheadTools.selected().map(tool -> tool.id().equals(DistrictTool.ID)).orElse(false);
    }

    void tick() {
        if (ui == null) {
            return;
        }
        if (Minecraft.getInstance().screen != screen) {
            detach();
            return;
        }
        ui.tick();
        if (!active()) {
            if (Dock.shown().filter(DistrictCard.class::isInstance).isEmpty()) {
                closeAllPopups();
            }
            docked = null;
            return;
        }
        drawCard();
    }

    // ------------------------------------------------------------------------------------------------ the pickers

    void settings(DistrictData.Kind kind, KnobValues initial, Consumer<KnobValues> applied) {
        if (desk == null) {
            return;
        }
        closeAllPopups();
        Dialog dialog = new Dialog();
        Tokens.name(dialog, "folkways.district.settings");
        dialog.titleBar.addChildren(new Label().setText(Component.translatable("folkways.district.knobs")
            .append(" — ").append(kind.title())));
        UIElement page = Rows.page().layout(layout -> layout.gapAll(1).paddingAll(3));
        ScrollerView scroll = Rows.fills(Rows.box());
        scroll.layout(layout -> layout.widthPercent(100).minWidth(0));
        scroll.addScrollViewChild(page);
        UIElement column = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .flexGrow(1).flexShrink(1).minWidth(0).minHeight(0)).addChildren(scroll);
        UIElement body = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
            .widthPercent(100).heightPercent(100).gapAll(Rows.GAP)).addChildren(column);
        dialog.addContent(body);
        class Editor {
            DistrictData.Settings settings = kind.settings(initial);
            KnobValues values = KnobValues.restore(settings.schema(), initial.save(settings.schema()));

            void rebuild() {
                page.clearAllChildren();
                DistrictKnobs.rows(DistrictKnobs.TOKEN, settings, values, this::changed, opened -> picker = opened)
                    .forEach(page::addChildren);
            }

            void changed() {
                DistrictData.Settings next = kind.settings(values);
                if (!next.equals(settings)) {
                    // A different style has its own material defaults.
                    var saved = new net.minecraft.nbt.CompoundTag();
                    saved.putString("style", values.choice("style").toString());
                    values = KnobValues.restore(next.schema(), saved);
                    settings = next;
                    rebuild();
                }
            }
        }
        Editor editor = new Editor();
        editor.rebuild();
        Button cancel = new Button().setText(Component.translatable("folkways.action.cancel"));
        cancel.setOnClick(event -> closeAllPopups());
        dialog.addButton(cancel);
        Button apply = new Button().setText(Component.translatable("folkways.district.settings.apply"));
        Tokens.name(apply, "folkways.district.settings.apply");
        apply.setOnClick(event -> {
            closeAllPopups();
            applied.accept(editor.values);
        });
        dialog.addButton(apply);
        dialog.setClickOutsideClose(false);
        popup = Picker.show(dialog, desk, 300, Math.min(440, 80 + editor.settings.schema().settings().size() * 25));
    }

    private boolean popupOpen() {
        return popup != null && popup.getParent() != null;
    }

    // --------------------------------------------------------------------------------------------------- the card

    /**
     * The card of the district picked with the tool, docked down the right as every card is from above; picking
     * another, or none, puts it away.
     */
    private void drawCard() {
        Optional<UUID> picked = DistrictTool.TOOL.selected().filter(id -> ClientDistricts.district(id).isPresent());
        Optional<Dock.Content> shown = Dock.shown();
        if (picked.isEmpty()) {
            if (docked != null && shown.filter(content -> content == docked).isPresent()) {
                Dock.close(docked);
            }
            docked = null;
            return;
        }
        if (shown.filter(content -> content instanceof DistrictCard card && card.id().equals(picked.get()))
                .isEmpty()) {
            docked = new DistrictCard(picked.get());
            Dock.show(docked);
        }
    }

    static Component lotState(String state) {
        return Component.translatableWithFallback("folkways.district.lot." + state, state.replace('_', ' '));
    }

    static Component role(String role) {
        return Component.translatableWithFallback("folkways.district.role." + role, role.replace('_', ' '));
    }

    /** Whether a field of the pickers is being typed in, which keeps the keys it takes. */
    boolean typing() {
        return ui != null && ui.getFocusedElement() instanceof com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
    }

    /** A key for the field being typed in, handed straight to it before the view's own keys read it. */
    boolean keyed(Screen target, int keyCode, int scanCode, int modifiers) {
        if (!attachedTo(target)) {
            return false;
        }
        if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
            return closePopup();
        }
        if (!typing()) {
            return false;
        }
        ui.getWidget().keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    boolean closePopup() {
        if (picker != null && picker.getParent() != null) {
            picker.close();
            picker = null;
            return true;
        }
        picker = null;
        if (!popupOpen()) {
            popup = null;
            return false;
        }
        popup.close();
        popup = null;
        return true;
    }

    void closeAllPopups() {
        if (picker != null && picker.getParent() != null) {
            picker.close();
        }
        picker = null;
        closePopup();
    }

    // ----------------------------------------------------------------------------------------- pointer routing

    /** Whether the pointer is on an open picker rather than the ground. */
    boolean covers(double x, double y) {
        return popupOpen();
    }

    private boolean over(double x, double y) {
        if (ui == null || (!active() && !popupOpen())) {
            return false;
        }
        ui.refreshHoveredElementAtScreen((float) x, (float) y);
        return ui.getLastHoveredElement() != null;
    }

    boolean pressed(Screen target, double x, double y, int button) {
        if (!attachedTo(target) || !over(x, y)) {
            return false;
        }
        captured.add(button);
        ui.getWidget().mouseClicked(x, y, button);
        return true;
    }

    boolean dragged(Screen target, double x, double y, int button, double dx, double dy) {
        if (!attachedTo(target) || !captured.contains(button)) {
            return false;
        }
        ui.getWidget().mouseDragged(x, y, button, dx, dy);
        return true;
    }

    boolean released(Screen target, double x, double y, int button) {
        if (!attachedTo(target) || !captured.remove(button)) {
            return false;
        }
        if (ui != null) {
            ui.getWidget().mouseReleased(x, y, button);
        }
        return true;
    }

    boolean scrolled(Screen target, double x, double y, double dx, double dy) {
        if (!attachedTo(target) || !over(x, y)) {
            return false;
        }
        ui.getWidget().mouseScrolled(x, y, dx, dy);
        return true;
    }

    void reset() {
        docked = null;
        popup = null;
        picker = null;
    }
}
