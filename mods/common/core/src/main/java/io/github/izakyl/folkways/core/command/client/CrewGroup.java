package io.github.izakyl.folkways.core.command.client;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** The automatic crew release setting on the vehicle menu. */
final class CrewGroup {
    static final float TOGGLE = 18;

    private CrewGroup() {
    }

    static Toggle releaseIdle(String token, Component text, Component tip, boolean on, Consumer<Boolean> changed) {
        Toggle release = new Toggle().setText(text);
        Tokens.name(release, token);
        release.setOn(on, false);
        release.style(style -> style.tooltips(tip));
        release.setOnToggleChanged(changed::accept);
        return release;
    }
}
