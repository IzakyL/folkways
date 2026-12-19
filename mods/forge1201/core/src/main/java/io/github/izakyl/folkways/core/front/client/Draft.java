package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.ui.Inspector;
import io.github.izakyl.folkways.core.front.api.ui.Taking;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;

/** A shape drawn with the book, a box or a line, and what it can be handed to once it is whole. */
record Draft<D>(
    Supplier<Optional<D>> drawn,
    Runnable dropped,
    Function<D, Component> size,
    ToIntFunction<D> counted,
    Sender<D> sender,
    Function<ResourceLocation, Optional<BiFunction<D, Taking, UIElement>>> offer,
    Function<ResourceLocation, Optional<Consumer<D>>> act
) {
    private static final String OFFER_PANEL = "folkways_offer";
    private static final float OFFER_WIDTH = 300f;
    private static final float OFFER_HEIGHT = 240f;

    boolean ready() {
        return drawn.get().isPresent();
    }

    Optional<Component> measure() {
        return drawn.get().map(size);
    }

    /** How much was drawn, in what a shape's limit counts: the cells of a box, the points of a line. */
    int extent() {
        return drawn.get().map(counted::applyAsInt).orElse(0);
    }

    void drop() {
        ShapePreview.clear();
        dropped.run();
    }

    /** Sends the shape to become a holding of the delegation, set so; its card opens once it stands. */
    void send(UUID colony, ResourceLocation delegation, CompoundTag settings) {
        drawn.get().ifPresent(shape -> {
            PacketDistributor.sendToServer(sender.packet(colony, shape, delegation, settings));
            drop();
        });
    }

    /** What is drawn now, to tell whether it has changed. */
    Optional<?> shape() {
        return drawn.get();
    }

    /**
     * Opens what an offer asks before it takes the shape in an inspector, or hands the shape straight to an offer
     * that asks nothing; false if it cannot be offered. The inspector stays beside the world: what the offer would
     * build stands in the shape as it is set, and the inspector is put away if the shape changes or is let go.
     */
    boolean offer(ResourceLocation id, Component title) {
        Optional<D> shape = drawn.get();
        Optional<Consumer<D>> now = act.apply(id);
        if (shape.isPresent() && now.isPresent()) {
            now.get().accept(shape.get());
            return true;
        }
        Optional<BiFunction<D, Taking, UIElement>> body = offer.apply(id);
        if (shape.isEmpty() || body.isEmpty()) {
            return false;
        }
        // The shape stays drawn until the offer has been taken, so backing out of it loses nothing.
        D over = shape.get();
        Inspector.open(OFFER_PANEL, title, OFFER_WIDTH, OFFER_HEIGHT, pane -> {
            UIElement asked = body.get().apply(over, new Taking() {
                @Override
                public void done() {
                    drop();
                    pane.close();
                }

                @Override
                public void preview(List<Ghost> ghosts) {
                    ShapePreview.show(id, over, drawn, ghosts);
                }

                @Override
                public boolean previewed() {
                    return ShapePreview.of(id, over);
                }
            });
            asked.addEventListener(UIEvents.TICK, event -> {
                if (pane.isOpen() && !drawn.get().filter(over::equals).isPresent()) {
                    pane.close();
                }
            });
            return asked;
        });
        return true;
    }

    static void say(Component message) {
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(message, true);
        }
    }

    @FunctionalInterface
    interface Sender<D> {

        CustomPacketPayload packet(UUID colony, D drawn, ResourceLocation delegation, CompoundTag settings);
    }
}
