package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Windows;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.player.Player;

/**
 * A core page with the modules' sections of it ({@link ColonyPanel}) above its own content, while they have rows,
 * and a button for each editor registered for the page. The page scrolls its own content; the editors and sections
 * keep to a band above it.
 */
final class Sectioned implements Draw {
    // The most of the page the editors and sections take before they scroll.
    private static final float BAND = 0.45f;
    private final Draw page;
    private final ColonyPanel.Page sections;
    private final Editors editors;

    Sectioned(Draw page, ColonyPanel.Page sections) {
        this.page = page;
        this.sections = sections;
        this.editors = new Editors(sections);
    }

    @Override
    public void connect(PanelSession session) {
        page.connect(session);
        new PanelSections(sections).connect(session);
        editors.connect(session);
    }

    @Override
    public UIElement build(Player player) {
        UIElement own = page.build(player);
        UIElement shown = Rows.page();
        UIElement above = Rows.page();
        if (!editors.isEmpty()) {
            above.addChildren(editors.launchers(player));
        }
        above.addChildren(new PanelSections(sections).build(player, shown));
        // The editors and sections scroll in a band of their own, as tall as they are up to a share of the page, so
        // the page's own content keeps the rest however many sections have rows.
        ScrollerView band = Rows.box();
        band.layout(layout -> layout.widthPercent(100).height(0).flexShrink(0));
        // With nothing in it a band still draws its bars, over the page.
        band.setVisible(false);
        band.addScrollViewChild(above);
        float[] laid = {0};
        shown.addEventListener(UIEvents.TICK, event -> {
            float height = Math.min(above.getSizeHeight(), shown.getSizeHeight() * BAND);
            if (Math.abs(height - laid[0]) > 0.5f) {
                laid[0] = height;
                band.setVisible(height > 0.5f);
                band.layout(layout -> layout.height(height));
            }
        });
        shown.addChildren(band, own);
        shown.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return shown;
    }

    @Override
    public List<UIElement> actions() {
        return page.actions();
    }

    @Override
    public boolean titled() {
        return page.titled();
    }

    @Override
    public void windows(Player player, Windows desk) {
        page.windows(player, desk);
        editors.windows(desk);
    }
}
