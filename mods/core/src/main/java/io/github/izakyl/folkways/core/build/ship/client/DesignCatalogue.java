package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The library stays mounted across edits so selecting a template keeps the scroll position. */
final class DesignCatalogue {
    private record Entry(Button row, String terms, BooleanSupplier selected) { }

    private record Group(UIElement header, Label count, List<Entry> entries) {
        int filter(String query) {
            int shown = 0;
            for (Entry entry : entries) {
                boolean visible = entry.terms().contains(query);
                entry.row().setDisplay(visible);
                if (visible) {
                    shown++;
                }
            }
            header.setDisplay(shown > 0);
            count.setText(Component.literal(Integer.toString(shown)));
            return shown;
        }
    }

    private final Map<Component, List<Entry>> groups = new LinkedHashMap<>();

    Button add(Component group, ResourceLocation id, ItemStack icon, Component label, Runnable load,
               BooleanSupplier selected) {
        Button row = EditorRail.entry(icon, label, load);
        String terms = group.getString() + " " + id + " " + label.getString();
        groups.computeIfAbsent(group, ignored -> new ArrayList<>())
            .add(new Entry(row, terms.toLowerCase(Locale.ROOT), selected));
        return row;
    }

    TextField populate(UIElement list) {
        var sections = new ArrayList<Group>();
        groups.forEach((title, entries) -> {
            UIElement header = EditorRail.section(title);
            var count = Rows.value(Component.literal(Integer.toString(entries.size())));
            header.addChildren(count);
            sections.add(new Group(header, count, entries));
            list.addChildren(header);
            entries.forEach(entry -> list.addChildren(entry.row()));
        });
        var empty = Rows.note(Component.translatable("folkways.design.no_match"));
        list.addChildren(empty);
        empty.setDisplay(groups.isEmpty());
        var search = new TextField();
        Tokens.name(search, "folkways.design.search");
        search.textFieldStyle(s -> s.placeholder(Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.setTextResponder(value -> {
            String query = value.strip().toLowerCase(Locale.ROOT);
            int matches = 0;
            for (Group section : sections) {
                matches += section.filter(query);
            }
            empty.setDisplay(matches == 0);
        });
        return search;
    }

    void highlight() {
        for (var entries : groups.values()) {
            for (Entry entry : entries) {
                if (entry.selected().getAsBoolean()) {
                    entry.row().addClass("folkways_selected");
                } else {
                    entry.row().removeClass("folkways_selected");
                }
            }
        }
    }
}
