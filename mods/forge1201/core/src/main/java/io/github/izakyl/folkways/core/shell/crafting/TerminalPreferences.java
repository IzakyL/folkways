package io.github.izakyl.folkways.core.shell.crafting;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TerminalPreferences {

    public interface Menu {
        void folkways$refresh();
    }

    private static final String KEY = "folkways_network_recipes";
    private static volatile boolean visible = true;

    private TerminalPreferences() {
    }

    public static boolean visible(ServerPlayer player) {
        CompoundTag data = player.getPersistentData().getCompound("PlayerPersisted");
        return !data.contains(KEY) || data.getBoolean(KEY);
    }

    public static void set(ServerPlayer player, boolean show) {
        CompoundTag data = player.getPersistentData().getCompound("PlayerPersisted");
        data.putBoolean(KEY, show);
        player.getPersistentData().put("PlayerPersisted", data);
        if (player.containerMenu instanceof Menu menu) {
            menu.folkways$refresh();
        }
    }

    public static boolean visible() {
        return visible;
    }

    public static void request() {
        PacketDistributor.sendToServer(new Setting(true, true));
    }

    public static void toggle() {
        PacketDistributor.sendToServer(new Setting(!visible, false));
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION).playBidirectional(Setting.TYPE, Setting.CODEC,
            (setting, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    if (!setting.query()) {
                        set(player, setting.visible());
                    }
                    context.reply(new Setting(visible(player), false));
                } else {
                    visible = setting.visible();
                }
            }));
    }

    public record Setting(boolean visible, boolean query) implements CustomPacketPayload {
        public static final Type<Setting> TYPE = new Type<>(
            new ResourceLocation("folkways_core", "network_recipes"));
        public static final PacketCodec<net.minecraft.network.FriendlyByteBuf, Setting> CODEC = PacketCodec.composite(
            PacketFields.BOOL, Setting::visible, PacketFields.BOOL, Setting::query, Setting::new);

        @Override
        public Type<Setting> type() {
            return TYPE;
        }
    }
}
