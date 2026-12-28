package io.github.izakyl.folkways.vanilla.toms;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

final class TerminalTooltips {
    private TerminalTooltips() {
    }

    static void install() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> TomsOrdersClient.tooltip(stack, lines));
    }
}
