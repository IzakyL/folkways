package io.github.izakyl.folkways.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

@EventBusSubscriber(modid = "folkways_preview", value = Dist.CLIENT)
public final class BookClient {
    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(BookSync.TYPE, (book, context) -> Minecraft.getInstance()
            .setScreen(new BookViewScreen(new BookViewScreen.BookAccess(book.pages()))));
    }

    private BookClient() {
    }
}
