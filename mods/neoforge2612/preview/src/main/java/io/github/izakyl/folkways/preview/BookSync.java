package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

record BookSync(List<Component> pages) implements CustomPacketPayload {
    static final Type<BookSync> TYPE = new Type<>(PlatformIds.of("folkways_preview", "colony_book"));
    static final StreamCodec<RegistryFriendlyByteBuf, BookSync> CODEC =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(100)).map(BookSync::new, BookSync::pages);

    BookSync {
        if (pages.isEmpty() || pages.size() > 100) {
            throw new IllegalArgumentException("Invalid colony book page count " + pages.size());
        }
        pages = List.copyOf(pages);
    }

    @Override
    public Type<BookSync> type() {
        return TYPE;
    }
}
