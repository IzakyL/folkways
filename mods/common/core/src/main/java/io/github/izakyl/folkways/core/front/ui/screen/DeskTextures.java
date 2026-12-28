package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.HierarchicalStyleMatcher;
import com.lowdragmc.lowdraglib2.gui.ui.style.PropertyRegistry;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleRule;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleValue;
import com.lowdragmc.lowdraglib2.gui.ui.style.Stylesheet;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

public final class DeskTextures {

    /** Style class of a page in a popup that holds a form, whose buttons keep their beds unlike a picker's lines. */
    public static final String FORM = "folkways_form";

    private DeskTextures() {
    }

    public static boolean isDesk(ModularUI ui) {
        return ui != null && (Desk.on(ui) || ui.ui.getRootElement().hasClass("folkways_desk"));
    }

    /** Installs flat popup plates and selection marks on the desk and its embedded overhead windows. */
    public static void installPopups(UIElement root) {
        // Local rules reach dialogs added later too.
        StyleValue<IGuiTexture> plate = new StyleValue<>("folkways_core:plate_popup") {
            @Override
            protected IGuiTexture doCompute(String value) {
                return new ColorRectTexture(Inks.POPUP);
            }
        };
        List<StyleRule> rules = new ArrayList<>();
        for (String selector : POPUPS) {
            rules.add(new StyleRule(HierarchicalStyleMatcher.parse(".folkways_desk " + selector),
                Map.of(PropertyRegistry.BACKGROUND, plate)));
        }
        // Use explicit button rules (including subclasses) rather than relying on the inherited MC host rules.
        for (String selector : List.of("button", ".folkways_press")) {
            rules.add(button(selector, 0x14FFFFFF, 0x28FFFFFF, 0x0CFFFFFF));
            rules.add(button(selector + ".__disabled__", 0x08FFFFFF, 0x08FFFFFF, 0x08FFFFFF));
        }
        rules.add(button("button.folkways_nav", 0, 0x18FFFFFF, 0x0CFFFFFF));
        rules.add(button("button.folkways_nav.folkways_selected", 0x306BA88A, 0x406BA88A, 0x206BA88A));
        rules.add(button("button.folkways_chrome", 0, 0x18FFFFFF, 0x0CFFFFFF));
        rules.add(button("dialog button", 0, 0x20FFFFFF, 0x0CFFFFFF));
        rules.add(button("dialog ." + FORM + " button", 0x14FFFFFF, 0x28FFFFFF, 0x0CFFFFFF));
        rules.add(button("dialog ." + FORM + " button.folkways_chrome", 0, 0x18FFFFFF, 0x0CFFFFFF));
        rules.add(button(".__dialog_button-container__ button", 0x14FFFFFF, 0x28FFFFFF, 0x0CFFFFFF));
        for (String selector : List.of("button.folkways_chosen", ".folkways_press.folkways_chosen",
                "dialog ." + FORM + " button.folkways_chosen")) {
            rules.add(selection(selector, Inks.SELECTED));
            rules.add(selection(selector + ".__disabled__", 0xFF62766B));
        }
        root.addLocalStylesheet(new Stylesheet(rules));
    }

    private static StyleRule button(String selector, int bed, int hover, int pressed) {
        return new StyleRule(HierarchicalStyleMatcher.parse(".folkways_desk " + selector), Map.of(
            PropertyRegistry.BASE_BACKGROUND, color(bed),
            PropertyRegistry.HOVER_BACKGROUND, color(hover),
            PropertyRegistry.PRESSED_BACKGROUND, color(pressed)));
    }

    private static StyleValue<IGuiTexture> color(int color) {
        return new StyleValue<>("folkways_core:button/" + color) {
            @Override
            protected IGuiTexture doCompute(String value) {
                return new ColorRectTexture(color);
            }
        };
    }

    private static StyleRule selection(String selector, int line) {
        return new StyleRule(HierarchicalStyleMatcher.parse(".folkways_desk " + selector), Map.of(
            PropertyRegistry.BASE_BACKGROUND, selected(0x306BA88A, line),
            PropertyRegistry.HOVER_BACKGROUND, selected(0x406BA88A, line),
            PropertyRegistry.PRESSED_BACKGROUND, selected(0x206BA88A, line)));
    }

    private static StyleValue<IGuiTexture> selected(int bed, int line) {
        return new StyleValue<>("folkways_core:selection/" + bed + "/" + line) {
            @Override
            protected IGuiTexture doCompute(String value) {
                return new Selection(bed, line);
            }
        };
    }

    private static final class Selection extends TransformTexture {

        private final int bed;
        private final int line;

        private Selection(int bed, int line) {
            this.bed = bed;
            this.line = line;
        }

        @Override
        protected void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y,
                float width, float height, float partialTicks) {
            int left = Math.round(x);
            int top = Math.round(y);
            int right = Math.round(x + width);
            int bottom = Math.round(y + height);
            graphics.fill(left, top, right, bottom, bed);
            graphics.fill(left, bottom - 1, right, bottom, line);
        }

        @Override
        public IGuiTexture copy() {
            return new Selection(bed, line);
        }
    }

    // A popup's title bar stands on the plate too; a window's lies on its frame's and stays bare.
    private static final List<String> POPUPS = List.of(".__selector_dialog__", ".__search-component_dialog__", "menu",
        ".__dialog_content-container__", ".__dialog_button-container__", "dialog .__dialog_title__");
}
