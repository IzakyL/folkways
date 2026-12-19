package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.front.api.Category;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class PathOffers {

    private static final Ledger<Offer> OFFERS =
        Ledger.sealedOnceRead("offered over a marked path", Offer::id);

    private PathOffers() {
    }

    public static void register(Offer offer) {
        OFFERS.claim(offer);
    }

    public static List<Offer> all() {
        return OFFERS.all();
    }

    public static Optional<Offer> of(ResourceLocation id) {
        return OFFERS.of(id);
    }

    /** Something a drawn shape can be handed to; the category groups it with the book's other drawing tools. */
    public record Offer(ResourceLocation id, String nameKey, ResourceLocation icon, Body body, ResourceLocation category) {

        public Offer(ResourceLocation id, String nameKey, ResourceLocation icon, Body body) {
            this(id, nameKey, icon, body, Category.OTHER.id());
        }

        /** The same offer, grouped under that category. */
        public Offer in(Category category) {
            return new Offer(id, nameKey, icon, body, category.id());
        }
    }

    @FunctionalInterface
    public interface Body {

        /** What the offer asks before it is taken, drawn in the page; {@code taking} is told what was decided. */
        UIElement build(List<BlockPos> points, Taking taking);
    }
}
