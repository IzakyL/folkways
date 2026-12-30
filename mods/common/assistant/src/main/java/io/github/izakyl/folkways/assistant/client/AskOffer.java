package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ui.BoxOffers;
import io.github.izakyl.folkways.core.front.client.BookTools;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Offered over a marked box: the box goes to the assistant, as the next turn's marks, and the chat opens with the
 * player's sentence about what stands in it begun, for them to finish. Nothing is asked in between. In a shape's
 * inspector it is the assistant's own icon in the title bar, beside the close button.
 */
final class AskOffer {

    static final ResourceLocation ID = PlatformIds.of(AssistantMod.ID, "ask");

    private static final String TOKEN = "folkways.assistant.ask";

    private AskOffer() {
    }

    static void register() {
        BoxOffers.register(new BoxOffers.Offer(ID, TOKEN, PlatformIds.vanilla("writable_book"),
                BoxOffers.acting(AskOffer::take)).in(Category.INSPECTOR).marked(AssistantClient.ICON));
    }

    private static void take(BlockPos min, BlockPos max) {
        AssistantClient.prefill(Component.translatable(TOKEN + ".prefill"), min, max,
            BookTools.marks().map(BookTools.Marks::site).orElse(max));
    }
}
