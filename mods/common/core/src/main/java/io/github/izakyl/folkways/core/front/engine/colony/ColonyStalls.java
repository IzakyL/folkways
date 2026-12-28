package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.work.api.Stall;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

// The colony's work standing still, told on the cards and pages of the place it stands in: a zone, a block, a site.
public final class ColonyStalls {

    // A card tells only so many; past that, more work standing still for other reasons says nothing new.
    private static final int MOST = 3;

    private ColonyStalls() {
    }

    // On a card, goods that were missing or had nowhere to go are told in pictures, as a resident's balk is: "Missing:
    // [sowing] ✗ wheat seeds"; any other stall in its own words.
    public static List<Line> lines(Colony colony, ServerLevel level, Predicate<BlockPos> inside) {
        return lines(colony, level, inside, stall -> true);
    }

    public static List<Line> lines(Colony colony, ServerLevel level, Predicate<BlockPos> inside,
            Predicate<Stall> relevant) {
        Set<Line> said = new LinkedHashSet<>();
        boolean noOneFit = false;
        for (Stall stall : colony.stallsIn(level.dimension())) {
            if (said.size() >= MOST) {
                break;
            }
            if (stall.where().in(level) && inside.test(stall.where().block(level)) && relevant.test(stall)) {
                if (stall.why() == LaborRefusal.NO_ONE_FIT) {
                    if (noOneFit) {
                        continue;
                    }
                    noOneFit = true;
                }
                said.add(pictured(stall).orElseGet(() -> blocked(stall)));
            }
        }
        return new ArrayList<>(said);
    }

    private static Optional<Line> pictured(Stall stall) {
        Optional<ResourceLocation> item = stall.goods().flatMap(Doings::item)
            .filter(BuiltInRegistries.ITEM::containsKey);
        if (item.isEmpty()) {
            return Optional.empty();
        }
        return switch (stall.why().shortfall()) {
            case LACKING -> Optional.of(Line.blocked(Notice.of(LookNotice.LACKING), goods(stall, item.get(), "lacks")));
            case NO_ROOM -> Optional.of(Line.blocked(Notice.of(LookNotice.NO_ROOM), goods(stall, item.get(), "refuses")));
            case NONE -> Optional.empty();
        };
    }

    private static Sentence goods(Stall stall, ResourceLocation item, String mark) {
        return Sentence.of(Sentence.doing(stall.doing()))
            .then(Sentence.wares(Sentence.glyph(mark), List.of(new Sentence.Token.Ware(item, 0L))));
    }

    private static Line blocked(Stall stall) {
        // Keep the notice's machine-readable argument for tool readouts; the card displays the localized names.
        Notice.Arg filled = stall.goods().map(goods -> Doings.item(goods)
                .map(id -> Notice.named(BuiltInRegistries.ITEM.get(id).getDescriptionId()))
                .orElseGet(() -> Notice.text(goods.describe())))
            .orElseGet(() -> stall.about().map(Notice::named).orElseGet(() -> Notice.text("")));
        return new Line.Blocked(Notice.of(stall.why(), filled), Optional.empty(), Optional.of(reason(stall)));
    }

    // Filled with the goods the work went short of, else with what the work is done to, as a resident's balk is.
    public static Component reason(Stall stall) {
        Component filled = stall.goods().map(ColonyStalls::named)
            .orElseGet(() -> stall.about().map(Component::translatable).orElseGet(Component::empty));
        return Component.translatable(stall.why().translationKey(), filled);
    }

    private static Component named(ItemSpec goods) {
        if (!goods.anyOf().isEmpty()) {
            List<Component> alternatives = goods.anyOf().stream()
                .sorted(Comparator.comparing(ItemSpec::describe)).map(ColonyStalls::named).toList();
            return ComponentUtils.formatList(alternatives, Component.literal(" | "));
        }
        return Doings.about(goods).<Component>map(Component::translatable)
            .orElseGet(() -> Component.literal(goods.describe()));
    }
}
