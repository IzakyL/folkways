package io.github.izakyl.folkways.core.build;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import io.github.izakyl.folkways.core.front.api.ui.Confirms;
import io.github.izakyl.folkways.core.front.api.ui.Inspector;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class BlueprintHandoffPanel {

    public static final String TOKEN = "folkways.blueprint.handoff";

    private static final String ID = "blueprint_handoff";

    private static final float WIDTH = 340f;
    private static final float HEIGHT = 200f;

    private final Handing handOff;
    private Component warning = Component.empty();
    private final Button air = new Button();
    private final SiteNameField name = new SiteNameField();

    private boolean excavate;
    private boolean autoDamageControl = true;
    private Hull hull = Hull.GROUND;
    private boolean ship;

    private BlueprintHandoffPanel(Handing handOff) {
        this.handOff = handOff;
    }

    // What becomes of the blueprint once the page is settled: filed with the colony, or in creative raised at once.
    @FunctionalInterface
    public interface Handing {
        void hand(boolean excavate, String siteName, boolean raise, boolean autoDamageControl, Hull hull);
    }

    public static void open(Handing handOff) {
        open(Component.empty(), handOff);
    }

    public static void open(Component warning, Handing handOff) {
        open(warning, false, handOff);
    }

    /** A blueprint that is a ship of its own, as an airship's is, starts with building it as a Sable ship. */
    public static void open(Component warning, boolean ship, Handing handOff) {
        BlueprintHandoffPanel panel = new BlueprintHandoffPanel(handOff);
        panel.warning = warning;
        panel.ship = ship;
        Inspector.open(ID, Component.translatable(TOKEN), WIDTH, HEIGHT, panel::build);
    }

    private UIElement build(Pane pane) {
        air.layout(layout -> layout.flexShrink(0));
        air.setOnClick(event -> {
            excavate = !excavate;
            refresh();
        });
        Tokens.name(air, TOKEN + ".air");

        Runnable file = () -> {
            handOff.hand(excavate, name.typed(), false, autoDamageControl, hull);
            pane.close();
        };
        Button confirm = Confirms.mark(new Button().setText(Component.translatable(TOKEN + ".confirm")), file);
        confirm.setOnClick(event -> file.run());
        Tokens.name(confirm, TOKEN + ".confirm");

        Button raise = new Button()
            .setText(Component.translatable("folkways.draft.raise"))
            .setOnClick(event -> {
                handOff.hand(excavate, name.typed(), true, autoDamageControl, hull);
                pane.close();
            });
        Tokens.name(raise, TOKEN + ".raise");
        Minecraft minecraft = Minecraft.getInstance();
        raise.setDisplay(minecraft.player != null && minecraft.player.isCreative());

        Button maintain = new Button().setText(Component.translatable("folkways.build.auto_damage_control.on"));
        maintain.setOnClick(event -> {
            autoDamageControl = !autoDamageControl;
            maintain.setText(Component.translatable("folkways.build.auto_damage_control."
                + (autoDamageControl ? "on" : "off")));
        });
        Tokens.name(maintain, "folkways.build.auto_damage_control");
        Button hullToggle = HullToggle.button(ship, chosen -> hull = chosen);
        refresh();
        UIElement page = Rows.page().addChildren(
            name.row(),
            Rows.row().addChildren(Rows.name(Component.translatable(TOKEN + ".air.heading")), air),
            maintain,
            hullToggle,
            Rows.text(warning),
            Rows.spacer(),
            Rows.actions(confirm, raise));
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return page;
    }

    private void refresh() {
        air.setText(Component.translatable(TOKEN + (excavate ? ".air.excavate" : ".air.keep")));
    }
}
