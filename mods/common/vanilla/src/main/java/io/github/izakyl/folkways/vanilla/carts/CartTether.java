package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.work.api.Tether;
import net.minecraft.resources.ResourceLocation;

/**
 * The hand cart a resident draws, whoever hitched it. One off to see to anything of its own leaves the cart where it
 * is; one under the player's orders, or only passing the time, goes on drawing it.
 */
final class CartTether implements Tether {

    static final CartTether INSTANCE = new CartTether();

    private CartTether() {
    }

    @Override
    public ResourceLocation id() {
        return CartsPlugin.OWNER;
    }

    @Override
    public boolean holds(Body body) {
        return CartLinks.drawnBy(body.mob()).isPresent();
    }

    @Override
    public boolean keeps(Turn turn) {
        return turn == Turn.PASTIME || turn == Turn.ORDER;
    }

    @Override
    public void letGo(Body body) {
        CartLinks.drawnBy(body.mob()).ifPresent(cart -> cart.setPulling(null));
    }
}
