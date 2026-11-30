package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.engine.net.Placards;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** The compact information a facility wears in the colony overview. */
public final class CardInfo {
    private static final String KEY = "folkways.rts.facility.value.";

    private CardInfo() {
    }

    public static List<Line> lines(ServerLevel level, Operating operating, Card.Side side) {
        var elements = operating.card().elements(side, Card.Face.INFO);
        Map<String, Value> readings = new LinkedHashMap<>();
        if (elements.stream().map(Card.IndexedElement::element).anyMatch(element ->
                element instanceof Card.Element.Lines || element instanceof Card.Element.Readout
                    || element instanceof Card.Element.Rows)) {
            operating.readings(level).forEach((name, reading) ->
                reading.read(level).ifPresent(value -> readings.put(name, value)));
        }
        List<Line> lines = new ArrayList<>();
        for (var indexed : elements) {
            switch (indexed.element()) {
                case Card.Element.Lines ignored -> lines.addAll(operating.facility().lines(level, readings));
                case Card.Element.Readout readout ->
                    readout(level, operating, readout, readings.get(readout.reading()), lines);
                case Card.Element.Note note -> lines.add(Line.text(note.text().component()));
                case Card.Element.Rows rows -> operating.facility().rows(level, rows.source(), readings).stream()
                    .limit(4).map(Card.Row::title).forEach(lines::add);
                default -> {
                }
            }
            if (lines.size() >= Placards.MAX_LINES) {
                break;
            }
        }
        return List.copyOf(lines.subList(0, Math.min(lines.size(), Placards.MAX_LINES)));
    }

    private static void readout(ServerLevel level, Operating operating, Card.Element.Readout readout, Value value,
                                List<Line> lines) {
        Component label = readout.label().map(Card.Label::component)
            .orElseGet(() -> Component.literal(readout.reading()));
        if (value == null) {
            lines.add(words(label, Component.translatable(KEY + "none")));
            return;
        }
        switch (readout.as()) {
            case TEXT -> lines.add(words(label, text(value)));
            case LIGHT -> {
                boolean on = lit(value);
                var status = Component.translatable(KEY + (on ? "on" : "off"));
                lines.add(words(label, on ? status.withColor(0x9BDB7F) : status.withStyle(ChatFormatting.GRAY)));
            }
            case PROGRESS -> {
                double[] range = operating.range(level, readout.reading()).orElse(new double[] {0, 1});
                int percent = (int) Math.round(fraction(value, range) * 100);
                lines.add(words(label, Component.literal(percent + "%")));
                lines.add(Line.bar(percent, 100));
            }
            case SLOTS -> {
                if (value instanceof Value.Data data) {
                    lines.add(Line.text(label));
                    lines.add(Line.goods(stacks(level, data)));
                } else {
                    lines.add(words(label, text(value)));
                }
            }
        }
    }

    private static Line words(Component label, Component value) {
        return Line.text(Component.translatable("folkways.card.info.readout", label, value));
    }

    private static boolean lit(Value value) {
        return switch (value) {
            case Value.Text text -> !text.value().isEmpty();
            case Value.Bool bool -> bool.on();
            case Value.Real real -> real.value() != 0;
            case Value.Vector vector -> vector.values().stream().anyMatch(each -> each != 0);
            case Value.Sequence sequence -> !sequence.values().isEmpty();
            case Value.Pulse ignored -> false;
            case Value.Items items -> !items.filters().isEmpty();
            case Value.Data data -> !data.tag().isEmpty();
        };
    }

    private static double fraction(Value value, double[] range) {
        double span = range[1] - range[0];
        double at = switch (value) {
            case Value.Bool bool -> bool.on() ? range[1] : range[0];
            case Value.Real real -> real.value();
            default -> range[0];
        };
        return span <= 0 ? 0 : Math.max(0, Math.min(1, (at - range[0]) / span));
    }

    private static Component text(Value value) {
        return switch (value) {
            case Value.Text text -> Component.literal(text.value());
            case Value.Bool bool -> Component.translatable(KEY + (bool.on() ? "on" : "off"));
            case Value.Real real -> Component.literal(number(real.value()));
            case Value.Vector vector -> Component.literal(vector.values().stream().map(CardInfo::number)
                .collect(Collectors.joining(", ", "(", ")")));
            case Value.Sequence sequence -> Component.literal(sequence.values().toString());
            case Value.Pulse ignored -> Component.translatable(KEY + "pulse");
            case Value.Items items -> Component.literal(String.join(", ",
                items.filters().stream().map(ItemFilter::describe).toList()));
            case Value.Data data -> {
                String snbt = data.tag().toString();
                yield Component.literal(snbt.length() > 40 ? snbt.substring(0, 39) + "…" : snbt);
            }
        };
    }

    private static String number(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e9 ? Long.toString((long) value)
            : String.format(Locale.ROOT, "%.2f", value);
    }

    private static List<Line.Stack> stacks(ServerLevel level, Value.Data data) {
        List<Line.Stack> stacks = new ArrayList<>();
        for (Tag item : data.tag().getList("Items", Tag.TAG_COMPOUND)) {
            ItemStack.parse(level.registryAccess(), item).filter(stack -> !stack.isEmpty()).ifPresent(stack ->
                stacks.add(new Line.Stack(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount())));
            if (stacks.size() >= Line.Goods.MOST_STACKS) {
                break;
            }
        }
        return stacks;
    }
}
