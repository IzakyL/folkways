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

    private record Group(UIElement list, Label count, List<Entry> entries) {
        int filter(String query) {
            int shown = 0;
            for (Entry entry : entries) {
                boolean visible = entry.terms().contains(query);
                entry.row().setDisplay(visible);
                if (visible) {
                    shown++;
                }
            }
            list.setDisplay(shown > 0);
            count.setText(Component.literal(Integer.toString(shown)));
            return shown;
        }
    }

    private final Map<Component, Group> groups = new LinkedHashMap<>();
    private final UIElement sections = Rows.page().layout(layout -> layout.gapAll(1));
    private final Label empty = Rows.note(Component.translatable("folkways.design.no_match"));
    private String query = "";

    private Group section(Component title) {
        UIElement header = EditorRail.section(title);
        Label count = Rows.value(Component.empty());
        header.addChildren(count);
        UIElement list = Rows.page().layout(layout -> layout.gapAll(1));
        list.addChildren(header);
        sections.addChildren(list);
        return new Group(list, count, new ArrayList<>());
    }

    Button add(Component group, ResourceLocation id, ItemStack icon, Component label, BooleanSupplier selected) {
        Button row = EditorRail.entry(icon, label);
        String terms = group.getString() + " " + id + " " + label.getString();
        Group section = groups.computeIfAbsent(group, this::section);
        section.entries().add(new Entry(row, terms.toLowerCase(Locale.ROOT), selected));
        section.list().addChildren(row);
        if (sections.getParent() != null && section.filter(query) > 0) {
            empty.setDisplay(false);
        }
        return row;
    }

    TextField populate(UIElement list) {
        list.addChildren(sections, empty);
        empty.setDisplay(groups.isEmpty());
        groups.values().forEach(group -> group.filter(query));
        var search = new TextField();
        Tokens.name(search, "folkways.design.search");
        search.textFieldStyle(s -> s.placeholder(Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.setTextResponder(value -> {
            query = value.strip().toLowerCase(Locale.ROOT);
            int matches = 0;
            for (Group section : groups.values()) {
                matches += section.filter(query);
            }
            empty.setDisplay(matches == 0);
        });
        return search;
    }

    void highlight() {
        for (Group group : groups.values()) {
            for (Entry entry : group.entries()) {
                if (entry.selected().getAsBoolean()) {
                    entry.row().addClass("folkways_selected");
                } else {
                    entry.row().removeClass("folkways_selected");
                }
            }
        }
    }
}
