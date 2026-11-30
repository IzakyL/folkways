package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.GuiTextureGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.HierarchicalStyleMatcher;
import com.lowdragmc.lowdraglib2.gui.ui.style.PropertyRegistry;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleRule;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleValue;
import com.lowdragmc.lowdraglib2.gui.ui.style.Stylesheet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DeskTextures {

    private DeskTextures() {
    }

    public static boolean isDesk(ModularUI ui) {
        return ui != null && (Desk.on(ui) || ui.ui.getRootElement().hasClass("folkways_desk"));
    }

    public static void installPopups(UIElement root) {
        // Local rules reach dialogs added later too; LSS sprite() cannot repeat the paper at its own texel size.
        StyleValue<IGuiTexture> background = new StyleValue<>("folkways_core:desk_popup") {
            @Override
            protected IGuiTexture doCompute(String value) {
                return new GuiTextureGroup(paper(false),
                    SpriteTexture.of("folkways_core:textures/gui/desk/popup.png")
                        .setSprite(0, 0, 24, 24).setBorder(4));
            }
        };
        // Over the view from above they stand on the plate the world's cards stand on.
        StyleValue<IGuiTexture> plate = new StyleValue<>("folkways_core:plate_popup") {
            @Override
            protected IGuiTexture doCompute(String value) {
                return new ColorRectTexture(PLATE_POPUP);
            }
        };
        List<StyleRule> rules = new ArrayList<>();
        for (String selector : POPUPS) {
            rules.add(new StyleRule(HierarchicalStyleMatcher.parse(".folkways_desk " + selector),
                Map.of(PropertyRegistry.BACKGROUND, background)));
        }
        // A popup's title bar stands on the plate too; a window's lies on its frame's and stays bare.
        for (String selector : PLATE_POPUPS) {
            rules.add(new StyleRule(HierarchicalStyleMatcher.parse(".folkways_desk." + OVERHEAD + " " + selector),
                Map.of(PropertyRegistry.BACKGROUND, plate)));
        }
        root.addLocalStylesheet(new Stylesheet(rules));
    }

    private static final List<String> POPUPS = List.of(".__selector_dialog__", ".__search-component_dialog__", "menu",
        ".__dialog_content-container__", ".__dialog_button-container__");
    private static final List<String> PLATE_POPUPS = java.util.stream.Stream.concat(POPUPS.stream(),
        java.util.stream.Stream.of("dialog .__dialog_title__")).toList();
    /** A popup's plate: darker than a card's, as it stands over cards and the world both. */
    private static final int PLATE_POPUP = 0xF0141414;

    /**
     * Style class of the root of a layer over the view from above, beside the desk's: everything laid in it, its
     * windows and every picker or menu they open, is inked light on the dark glass the world's cards stand on.
     */
    public static final String OVERHEAD = "folkways_overhead";

    /** Makes a desk root one over the view from above, every part of it on the plate. */
    public static void overhead(UIElement root) {
        root.addClass(OVERHEAD);
    }

    static GuiTextureGroup panel() {
        // Paper repeats at its own texel size; only the oak rails stretch between the brass corners.
        return new GuiTextureGroup(paper(false),
            SpriteTexture.of("folkways_core:textures/gui/desk/panel.png").setSprite(0, 0, 48, 48).setBorder(10));
    }

    public static GuiTextureGroup combatPanel() {
        return new GuiTextureGroup(paper(false),
            SpriteTexture.of("folkways_core:textures/gui/desk/combat_panel.png").setSprite(0, 0, 48, 48).setBorder(10));
    }

    static SpriteTexture paper(boolean dark) {
        String name = dark ? "paper_dark" : "paper";
        return SpriteTexture.of("folkways_core:textures/gui/desk/" + name + ".png")
            .setSprite(0, 0, 64, 64).setWrapMode(SpriteTexture.WrapMode.REPEAT);
    }
}
