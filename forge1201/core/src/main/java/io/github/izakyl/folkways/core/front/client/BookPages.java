package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.engine.net.OpenBookPagePacket;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;

/** Client bridge for a tool opening its book page through the ordinary held-book authority check. */
public final class BookPages {
    private BookPages() {
    }

    public static void open(ResourceLocation page) {
        open(page, Optional.empty());
    }

    public static void open(ResourceLocation page, UUID focus) {
        open(page, Optional.of(focus));
    }

    private static void open(ResourceLocation page, Optional<UUID> focus) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            return;
        }
        HeldBook.bound(minecraft.player)
            .ifPresent(book -> PacketDistributor.sendToServer(new OpenBookPagePacket(book.colonyId(), page, focus)));
    }
}
