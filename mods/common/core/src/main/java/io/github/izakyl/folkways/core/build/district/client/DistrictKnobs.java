package io.github.izakyl.folkways.core.build.district.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.ItemPicker;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * A district's settings as rows, using the same controls and pickers as the drawing page.
 * A pattern or kind's own words take precedence over the locale catalogs.
 */
final class DistrictKnobs {

    static final String TOKEN = "folkways.district.knob";
    private static final int CONTROL_MIN = 28;
    private static final int NUMBER_WIDTH = 34;

    private DistrictKnobs() {
    }

    /** One row a knob; {@code changed} hears each change as it is made. */
    static List<UIElement> rows(String token, DistrictData.Settings settings, KnobValues values, Runnable changed,
            Consumer<Dialog> opened) {
        List<UIElement> rows = new ArrayList<>();
        for (Schema.Setting setting : settings.schema().settings()) {
            Face face = settings.faces().getOrDefault(setting.key(), Face.plain());
            UIElement row = Rows.row();
            UIElement control;
            if (setting instanceof Schema.Setting.Flag flag) {
                control = flag(flag, values, changed);
            } else if (setting instanceof Schema.Setting.Count count) {
                control = count(count, values, changed);
            } else if (setting instanceof Schema.Setting.Hours) {
                throw new IllegalArgumentException("Colony-only setting");
            } else if (setting instanceof Schema.Setting.Choice choice) {
                control = choice(choice, face, values, changed, opened);
            } else if (setting instanceof Schema.Setting.Items items) {
                control = items(items, face, values, changed, opened);
            } else {
                throw new IllegalStateException("Unexpected setting: " + setting);
            }
            Tokens.name(control, token + "." + setting.key());
            ItemStack icon = stackOf(setting.icon());
            if (!icon.isEmpty() && !setting.icon().getPath().equals("paper")) {
                row.addChildren(Rows.icon(icon));
            }
            row.addChildren(Rows.name(name(setting, face)));
            if (setting instanceof Schema.Setting.Count count) {
                row.addChildren(Rows.value(Component.translatable("folkways.draft.range", count.min(), count.max())));
            }
            row.addChildren(control);
            rows.add(row);
        }
        return rows;
    }

    private static Component word(Face face, String key, Component fallback) {
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        return face.word(language, key).<Component>map(Component::literal).orElse(fallback);
    }

    private static Component name(Schema.Setting setting, Face face) {
        return word(face, setting.key(), Component.translatableWithFallback(TOKEN + "." + setting.key(),
            setting.name().getString()));
    }

    private static Component option(Schema.Setting.Choice choice, Face face, ResourceLocation option) {
        Component fallback = Component.translatableWithFallback("folkways.district.choice." + choice.key() + "."
            + option.getPath().replace('/', '.'), Picker.labelOf(option).getString());
        List<Face.Option> offered = face.offered(choice.key());
        int index = choice.options().indexOf(option);
        return index >= 0 && index < offered.size() ? word(face, Face.wordOf(choice.key(), offered.get(index)),
            fallback) : fallback;
    }

    private static UIElement flag(Schema.Setting.Flag flag, KnobValues values, Runnable changed) {
        Toggle box = Tick.bare();
        box.setOn(values.flag(flag.key()), false);
        box.setOnToggleChanged(on -> {
            values.set(flag.key(), on);
            changed.run();
        });
        return box;
    }

    private static UIElement count(Schema.Setting.Count count, KnobValues values, Runnable changed) {
        TextField field = new TextField();
        field.setNumbersOnlyInt(count.min(), count.max());
        field.textFieldStyle(style -> style.placeholder(Component.empty()));
        field.setValue(Integer.toString(values.count(count.key())), false);
        field.setTextResponder(typed -> {
            try {
                values.set(count, Integer.parseInt(typed.trim()));
                changed.run();
            } catch (NumberFormatException unfinished) {
                // Half-typed: the last whole number stands.
            }
        });
        field.layout(layout -> layout.width(NUMBER_WIDTH).flexShrink(0));
        return field;
    }

    private static UIElement choice(Schema.Setting.Choice choice, Face face, KnobValues values, Runnable changed,
            Consumer<Dialog> opened) {
        List<Picker.Row> rows = choice.options().stream()
            .map(id -> new Picker.Row(id.toString(), option(choice, face, id), Picker.iconOf(id))).toList();
        Button press = Rows.wearing();
        press.layout(layout -> layout.widthAuto().minWidth(CONTROL_MIN).flexShrink(1));
        Runnable show = () -> {
            press.clearAllChildren();
            press.addChildren(Rows.worn(option(choice, face, values.choice(choice.key()))));
        };
        press.setOnClick(event -> opened.accept(Picker.open(press, name(choice, face), rows,
            values.choice(choice.key()).toString(),
            picked -> {
                values.choose(choice, PlatformIds.parse(picked));
                show.run();
                changed.run();
            })));
        show.run();
        return press;
    }

    private static UIElement items(Schema.Setting.Items items, Face face, KnobValues values, Runnable changed,
            Consumer<Dialog> opened) {
        Button press = Rows.wearing();
        press.layout(layout -> layout.widthAuto().minWidth(CONTROL_MIN).maxWidth(140).flexShrink(1));
        Runnable show = () -> {
            press.clearAllChildren();
            List<ItemFilter> held = values.filtersOf(items.key());
            if (held.isEmpty()) {
                press.addChildren(Rows.worn(Rows.placeholder(Component.translatable("folkways.draft.empty"))));
                return;
            }
            press.addChildren(Rows.icon(ItemPicker.iconOf(held.get(0))));
            press.addChildren(Rows.worn(held.size() == 1 ? ItemPicker.labelOf(held.get(0))
                : Component.literal("+" + (held.size() - 1))));
        };
        press.setOnClick(event -> {
            if (!face.offered(items.key()).isEmpty() && !items.single()) {
                Map<String, ItemFilter> filters = new LinkedHashMap<>();
                List<Picker.Row> offered = new ArrayList<>();
                for (Face.Option option : face.offered(items.key())) {
                    String key = option.key();
                    ItemFilter filter = key.startsWith("#") ? ItemFilter.tag(PlatformIds.parse(key.substring(1)))
                        : ItemFilter.item(PlatformIds.parse(key));
                    if (!filter.tag() && !BuiltInRegistries.ITEM.containsKey(filter.id())) {
                        continue;
                    }
                    filters.put(key, filter);
                    offered.add(new Picker.Row(key, word(face, Face.wordOf(items.key(), option),
                        ItemPicker.labelOf(filter)), option.icon().map(DistrictKnobs::stackOf)
                            .orElseGet(() -> ItemPicker.iconOf(filter))));
                }
                Set<String> held = filters.entrySet().stream()
                    .filter(entry -> values.filtersOf(items.key()).contains(entry.getValue()))
                    .map(Map.Entry::getKey).collect(Collectors.toSet());
                opened.accept(Picker.openMany(press, name(items, face), offered, held, picked -> {
                    values.hold(items.key(), picked.stream().map(filters::get).toList());
                    show.run();
                    changed.run();
                }));
            } else if (items.single()) {
                ResourceLocation current = values.filtersOf(items.key()).stream()
                    .filter(filter -> filter.kind() == ItemFilter.Kind.ITEM).map(ItemFilter::id).findFirst()
                    .orElse(null);
                opened.accept(ItemPicker.one(press, name(items, face), current, items.blocks(), id -> {
                    values.hold(items.key(), List.of(ItemFilter.item(id)));
                    show.run();
                    changed.run();
                }));
            } else {
                opened.accept(ItemPicker.many(press, name(items, face), values.filtersOf(items.key()), true, filters -> {
                    values.hold(items.key(), filters);
                    show.run();
                    changed.run();
                }));
            }
        });
        show.run();
        return press;
    }

    private static ItemStack stackOf(ResourceLocation item) {
        return BuiltInRegistries.ITEM.getOptional(item).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
