package io.github.izakyl.folkways.core.shell.crafting;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public final class TerminalPreferences {

    public interface Menu {
        void folkways$refresh();
    }

    private static final String KEY = "folkways_network_recipes";
    private static volatile boolean visible = true;

    private TerminalPreferences() {
    }

    public static boolean visible(ServerPlayer player) {
        CompoundTag data = PersistentTags.get(player).getCompound("PlayerPersisted");
        return !data.contains(KEY) || data.getBoolean(KEY);
    }

    public static void set(ServerPlayer player, boolean show) {
        CompoundTag data = PersistentTags.get(player).getCompound("PlayerPersisted");
        data.putBoolean(KEY, show);
        PersistentTags.get(player).put("PlayerPersisted", data);
        if (player.containerMenu instanceof Menu menu) {
            menu.folkways$refresh();
        }
    }

    public static boolean visible() {
        return visible;
    }

    public static void request() {
        Packets.sendToServer(new Setting(true, true));
    }

    public static void toggle() {
        Packets.sendToServer(new Setting(!visible, false));
    }

    public static void register(PlayChannel channel) {
        channel.bidirectional(Setting.TYPE, Setting.CODEC, (setting, player) -> {
            if (!setting.query()) {
                set(player, setting.visible());
            }
            return new Setting(visible(player), false);
        }, setting -> visible = setting.visible());
    }

    public record Setting(boolean visible, boolean query) implements PlayPayload {
        public static final Type<Setting> TYPE = new Type<>(
            PlatformIds.of("folkways_core", "network_recipes"));
        public static final PacketCodec<FriendlyByteBuf, Setting> CODEC = PacketCodec.composite(
            PacketFields.BOOL, Setting::visible, PacketFields.BOOL, Setting::query, Setting::new);

        @Override
        public Type<Setting> type() {
            return TYPE;
        }
    }
}
