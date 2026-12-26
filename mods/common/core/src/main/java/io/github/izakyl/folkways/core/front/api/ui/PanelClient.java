package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.front.client.PanelScreenView;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** Readings and listeners belong to one screen, including editors opened after the first snapshot. */
public final class PanelClient {
    private static PanelClient current;
    private final UUID id;
    private final CompoundTag latest = new CompoundTag();
    private final Map<String, List<Consumer<Tag>>> listeners = new HashMap<>();

    private PanelClient(UUID id) {
        this.id = id;
    }

    static void open(PanelMessages.Open packet) {
        Minecraft minecraft = Minecraft.getInstance();
        current = new PanelClient(packet.session());
        if (minecraft.player == null || minecraft.level == null) {
            removed(packet.session());
            return;
        }
        if (packet.block().isPresent()) {
            var pos = packet.block().get();
            if (minecraft.level.getBlockState(pos).getBlock() instanceof BlockPanel block) {
                minecraft.setScreen(new PanelScreenView(packet.session(), block.createPanel(minecraft.player, pos),
                    block.panelTitle()));
            } else {
                removed(packet.session());
            }
        } else {
            minecraft.setScreen(new PanelScreenView(packet.session(),
                ColonyShell.createUI(minecraft.player, packet.settled(), packet.page()),
                Component.translatable("folkways.panel.title")));
        }
    }

    static void update(PanelMessages.Update packet) {
        PanelClient client = current;
        if (client == null || !client.id.equals(packet.session())) {
            return;
        }
        if (packet.batch().isEmpty()) {
            current = null;
            close();
            return;
        }
        CompoundTag changes = packet.batch().get();
        for (String key : changes.getAllKeys()) {
            Tag value = changes.get(key);
            client.latest.put(key, value);
            for (Consumer<Tag> listener : List.copyOf(client.listeners.getOrDefault(key, List.of()))) {
                listener.accept(value);
            }
        }
    }

    public static void watch(String key, Consumer<Tag> listener) {
        current.listeners.computeIfAbsent(key, ignored -> new ArrayList<>()).add(listener);
        Tag value = current.latest.get(key);
        if (value != null) {
            listener.accept(value);
        }
    }

    public static void send(String key) {
        send(key, new CompoundTag());
    }

    public static void send(String key, CompoundTag data) {
        if (current != null && Minecraft.getInstance().getConnection() != null) {
            Packets.sendToServer(new PanelMessages.Request(current.id, key, data));
        }
    }

    public static void text(String key, String value) {
        CompoundTag data = new CompoundTag();
        data.putString("text", value);
        send(key, data);
    }

    public static void close() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof PanelScreenView) {
            minecraft.setScreen(null);
        }
    }

    public static boolean active(UUID session) {
        return current != null && current.id.equals(session);
    }

    public static void removed(UUID session) {
        if (active(session)) {
            send("");
            current = null;
        }
    }
}
