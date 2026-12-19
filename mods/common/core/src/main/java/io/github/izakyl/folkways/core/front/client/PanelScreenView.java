package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import java.util.UUID;
import net.minecraft.network.chat.Component;

public final class PanelScreenView extends ModularUIScreen {
    private final UUID session;

    public PanelScreenView(UUID session, ModularUI ui, Component title) {
        super(ui, title);
        this.session = session;
    }

    @Override
    public void tick() {
        // A child screen can restore its parent after the session has already closed.
        if (!PanelClient.active(session)) {
            PanelClient.close();
            return;
        }
        modularUI.tick();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        PanelClient.removed(session);
        super.removed();
    }
}
