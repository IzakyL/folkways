package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

// Actions name the subject the player saw, even if the server's list has since changed order.
final class CharterRows {

    private ListTag shown = new ListTag();

    void show(ListTag rows) {
        shown = rows;
    }

    void send(String action, int slot) {
        if (slot >= 0 && slot < shown.size()) {
            CompoundTag request = new CompoundTag();
            request.putUUID("id", shown.getCompound(slot).getUUID("id"));
            PanelClient.send(action, request);
        }
    }

    static void action(PanelSession session, String key, Consumer<UUID> apply) {
        session.action(key, request -> {
            if (request.hasUUID("id")) {
                apply.accept(request.getUUID("id"));
            }
        });
    }
}
