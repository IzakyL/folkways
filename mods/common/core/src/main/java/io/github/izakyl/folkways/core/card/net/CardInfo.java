package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.StackIdentity;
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
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;

/** The compact information a facility wears in the colony overview. */
public final class CardInfo {
    private static final String READOUT = "folkways.card.info.readout";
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
            var cardElement = indexed.element();
            if (cardElement instanceof Card.Element.Lines) {
                lines.addAll(operating.facility().lines(level, readings));
            } else if (cardElement instanceof Card.Element.Readout readout) {
                readout(level, operating, readout, readings.get(readout.reading()), lines);
            } else if (cardElement instanceof Card.Element.Note note) {
                lines.add(Line.text(note.text().component()));
            } else if (cardElement instanceof Card.Element.Rows rows) {
                operating.facility().rows(level, rows.source(), readings).stream()
                    .limit(4).map(Card.Row::title).forEach(lines::add);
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
                lines.add(words(label, on ? status.withStyle(style -> style.withColor(0x9BDB7F)) : status.withStyle(ChatFormatting.GRAY)));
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
        return Line.text(Component.translatable(READOUT, label, value));
    }

    /** Recognise a switch reading by its translation keys, independent of the client's language. */
    public static Optional<Boolean> switchValue(Line line) {
        if (line instanceof Line.Text text && text.after().isEmpty()
            && text.component().getContents() instanceof TranslatableContents reading
            && reading.getKey().equals(READOUT) && reading.getArgs().length == 2
            && reading.getArgs()[1] instanceof Component value
            && value.getContents() instanceof TranslatableContents state) {
            return switch (state.getKey()) {
                case KEY + "on" -> Optional.of(true);
                case KEY + "off" -> Optional.of(false);
                default -> Optional.empty();
            };
        }
        return Optional.empty();
    }

    private static boolean lit(Value value) {
        if (value instanceof Value.Text text) {
            return !text.value().isEmpty();
        } else if (value instanceof Value.Bool bool) {
            return bool.on();
        } else if (value instanceof Value.Real real) {
            return real.value() != 0;
        } else if (value instanceof Value.Vector vector) {
            return vector.values().stream().anyMatch(each -> each != 0);
        } else if (value instanceof Value.Sequence sequence) {
            return !sequence.values().isEmpty();
        } else if (value instanceof Value.Pulse) {
            return false;
        } else if (value instanceof Value.Items items) {
            return !items.filters().isEmpty();
        } else if (value instanceof Value.Data data) {
            return !data.tag().isEmpty();
        } else {
            throw new IllegalArgumentException("Unknown value " + value);
        }
    }

    private static double fraction(Value value, double[] range) {
        double span = range[1] - range[0];
        double at;
        if (value instanceof Value.Bool bool) {
            at = bool.on() ? range[1] : range[0];
        } else if (value instanceof Value.Real real) {
            at = real.value();
        } else {
            at = range[0];
        }
        return span <= 0 ? 0 : Math.max(0, Math.min(1, (at - range[0]) / span));
    }

    private static Component text(Value value) {
        if (value instanceof Value.Text text) {
            return Component.literal(text.value());
        } else if (value instanceof Value.Bool bool) {
            return Component.translatable(KEY + (bool.on() ? "on" : "off"));
        } else if (value instanceof Value.Real real) {
            return Component.literal(number(real.value()));
        } else if (value instanceof Value.Vector vector) {
            return Component.literal(vector.values().stream().map(CardInfo::number)
                .collect(Collectors.joining(", ", "(", ")")));
        } else if (value instanceof Value.Sequence sequence) {
            return Component.literal(sequence.values().toString());
        } else if (value instanceof Value.Pulse) {
            return Component.translatable(KEY + "pulse");
        } else if (value instanceof Value.Items items) {
            return Component.literal(String.join(", ",
                items.filters().stream().map(ItemFilter::describe).toList()));
        } else if (value instanceof Value.Data data) {
            String snbt = data.tag().toString();
            return Component.literal(snbt.length() > 40 ? snbt.substring(0, 39) + "…" : snbt);
        } else {
            throw new IllegalArgumentException("Unknown value " + value);
        }
    }

    private static String number(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e9 ? Long.toString((long) value)
            : String.format(Locale.ROOT, "%.2f", value);
    }

    private static List<Line.Stack> stacks(ServerLevel level, Value.Data data) {
        List<Line.Stack> stacks = new ArrayList<>();
        for (Tag item : data.tag().getList("Items", Tag.TAG_COMPOUND)) {
            StackIdentity.read(level.registryAccess(), item).filter(stack -> !stack.isEmpty()).ifPresent(stack ->
                stacks.add(new Line.Stack(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount())));
            if (stacks.size() >= Line.Goods.MOST_STACKS) {
                break;
            }
        }
        return stacks;
    }
}
