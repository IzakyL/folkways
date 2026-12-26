package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.front.api.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A settings schema as the parameter elements of a card. */
public final class SchemaCards {
    private SchemaCards() {
    }

    public static List<Card.Element> elements(Schema schema) {
        List<Card.Element> elements = new ArrayList<>();
        for (Schema.Setting setting : schema.settings()) {
            Optional<Card.Label> label = Optional.of(setting.nameKey().isEmpty()
                ? new Card.Label(setting.key(), false) : new Card.Label(setting.nameKey(), true));
            if (setting instanceof Schema.Setting.Flag flag) {
                elements.add(new Card.Element.Flag(flag.key(), Optional.of(flag.icon()), label, flag.byDefault()));
            } else if (setting instanceof Schema.Setting.Count count) {
                elements.add(new Card.Element.Number(count.key(), count.min(), count.max(), 1,
                    Optional.of(count.icon()), label, Optional.of((double) count.byDefault()), true));
            } else if (setting instanceof Schema.Setting.Hours hours) {
                elements.add(new Card.Element.Hours(hours.key(), Optional.of(hours.icon()), label, hours.byDefault()));
            } else if (setting instanceof Schema.Setting.Choice choice) {
                elements.add(new Card.Element.Choice(choice.key(),
                    choice.options().stream().map(Object::toString).toList(), List.of(), List.of(),
                    Optional.of(choice.icon()), label, Optional.of(choice.byDefault().toString()), Optional.empty(),
                    Map.of()));
            } else if (setting instanceof Schema.Setting.Items items) {
                elements.add(new Card.Element.Items(items.key(), Optional.of(items.icon()), label,
                    items.byDefault(), items.single(), items.blocks()));
            }
        }
        return elements;
    }
}
