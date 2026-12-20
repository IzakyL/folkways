package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Shared visual hierarchy for the two construction editors. */
final class EditorRail {
    private EditorRail() { }

    static UIElement title(Component title) {
        return band(title, ShipLook.PICKED | 0xFF000000, 0x32F2C45A, 21);
    }

    static UIElement section(Component title) {
        return band(title, Inks.HEADING, 0x306BA88A, 17);
    }

    private static UIElement band(Component title, int accent, int wash, int height) {
        UIElement bar = Rows.strip().layout(l -> l.height(height).flexShrink(0).paddingRight(3).gapAll(4));
        bar.style(s -> s.background(new ColorRectTexture(wash)));
        UIElement marker = new UIElement().layout(l -> l.width(2).heightPercent(100).flexShrink(0));
        marker.style(s -> s.background(new ColorRectTexture(accent)));
        bar.addChildren(marker, Rows.name(title.copy().withStyle(ChatFormatting.BOLD)));
        return bar;
    }

    static Button entry(ItemStack icon, Component label, Runnable action) {
        Button row = entry(icon, label);
        row.setOnClick(event -> action.run());
        return row;
    }

    static Button entry(ItemStack icon, Component label) {
        Button row = new Button().noText();
        row.layout(l -> l.flexDirection(FlexDirection.ROW).widthPercent(100).height(20)
            .flexShrink(0).alignItems(AlignItems.CENTER).gapAll(3).paddingAll(1));
        row.addClass("folkways_nav");
        row.setOverflowVisible(false);
        row.addChildren(Rows.icon(icon), Rows.name(label));
        return row;
    }
}
