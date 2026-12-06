package io.github.izakyl.folkways.core.build;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/** The handoff switch that builds a drawing as a new Sable ship rather than in the world; shown only with Sable. */
@OnlyIn(Dist.CLIENT)
public final class HullToggle {

    public static final String TOKEN = "folkways.build.hull";

    private HullToggle() {
    }

    public static Button button(Consumer<Hull> chosen) {
        return button(false, chosen);
    }

    /** A switch that starts on, when the drawing is a ship of its own, and tells its first state at once. */
    public static Button button(boolean ship, Consumer<Hull> chosen) {
        boolean[] on = {ship && ModList.get().isLoaded("sable")};
        Button button = new Button().setText(Component.translatable(TOKEN + (on[0] ? ".on" : ".off")));
        chosen.accept(on[0] ? Hull.NEW : Hull.GROUND);
        button.setOnClick(event -> {
            on[0] = !on[0];
            button.setText(Component.translatable(TOKEN + (on[0] ? ".on" : ".off")));
            chosen.accept(on[0] ? Hull.NEW : Hull.GROUND);
        });
        Tokens.name(button, TOKEN);
        button.setDisplay(ModList.get().isLoaded("sable"));
        return button;
    }
}
