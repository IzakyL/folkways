package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Rooms own ports. Joins and routes link across branches, including cycles, without nesting rooms twice. */
final class ShipTree {
    private static final String KEY = ShipLook.TOKEN + ".tree";

    final Window window;
    private final UIElement list = Rows.page();
    private final Set<UUID> expanded = new HashSet<>();
    private final Consumer<UUID> focusRoom;
    private final Consumer<ShipAssembly.End> selectFreePort;
    private final Consumer<ShipAssembly.Net> focusNet;
    private Optional<UUID> selected = Optional.empty();

    ShipTree(Consumer<UUID> focusRoom, Consumer<ShipAssembly.End> selectFreePort,
            Consumer<ShipAssembly.Net> focusNet) {
        this.focusRoom = focusRoom;
        this.selectFreePort = selectFreePort;
        this.focusNet = focusNet;
        int height = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        float top = EditorChrome.barHeight() + 6;
        window = Window.of("editor.ship.tree", title(), 6, top, EditorChrome.TREE_WIDTH,
            Math.min(260, height - top - 6), 122, 80).anchored();
        ScrollerView scroll = Rows.fills(Rows.box());
        list.layout(layout -> layout.gapAll(1));
        scroll.addScrollViewChild(list);
        window.body().addChildren(scroll);
    }

    static Component title() {
        return Component.translatable(KEY);
    }

    void refresh(ShipAssembly assembly, Map<UUID, ShipAssemblies.Geometry> drawn, ShipAssemblies.Check check,
            Optional<UUID> room, Optional<ShipAssembly.End> port) {
        list.clearAllChildren();
        if (assembly.rooms().isEmpty()) {
            list.addChildren(Rows.note(Component.translatable(EditorChrome.KEY + "add_hint",
                Component.translatable(ShipLook.TOKEN + ".rooms"))));
        }
        Map<UUID, Integer> numbers = new HashMap<>();
        for (ShipAssembly.Room placed : assembly.rooms()) {
            numbers.put(placed.id(), numbers.size() + 1);
        }
        expanded.retainAll(numbers.keySet());
        Optional<UUID> owner = port.map(ShipAssembly.End::room).or(() -> room);
        if (!owner.equals(selected) || port.isPresent()) {
            owner.ifPresent(expanded::add);
            selected = owner;
        }

        Map<ShipAssembly.End, ShipAssembly.End> peers = new HashMap<>();
        Set<ShipAssembly.End> ambiguous = new HashSet<>();
        for (ShipAssembly.Join join : assembly.joins()) {
            if (peers.put(join.first(), join.second()) != null) {
                ambiguous.add(join.first());
            }
            if (peers.put(join.second(), join.first()) != null) {
                ambiguous.add(join.second());
            }
        }
        Map<ShipAssembly.End, ShipAssembly.Net> nets = new HashMap<>();
        for (var net : assembly.nets()) {
            for (var end : net.ends()) {
                if (nets.put(end, net) != null || peers.containsKey(end)) {
                    ambiguous.add(end);
                }
            }
        }

        list.addChildren(EditorRail.section(Component.translatable(ShipLook.TOKEN + ".onboard", numbers.size())));
        var free = Set.copyOf(check.free());
        for (var placed : assembly.rooms()) {
            UUID id = placed.id();
            int number = numbers.get(id);
            String key = KEY + ".room." + number;
            var geometry = drawn.get(id);
            UIElement branch = roomBranch(placed, number, key, geometry);
            if (geometry == null) {
                continue;
            }
            for (var connection : geometry.ports().values()) {
                var end = new ShipAssembly.End(id, connection.id());
                var peer = peers.get(end);
                var net = nets.get(end);
                var text = Component.literal(end.port() + " · ").append(ShipLook.type(connection.type()));
                Runnable action = null;
                if (!ambiguous.contains(end)) {
                    if (peer != null && drawn.containsKey(peer.room())) {
                        text.append(" → " + numbers.get(peer.room()) + "." + peer.port());
                        action = () -> focusRoom.accept(peer.room());
                    } else if (net != null && !net.cells().isEmpty()) {
                        text.append(" → ").append(Component.translatable(KEY + ".network"));
                        action = () -> focusNet.accept(net);
                    } else if (free.contains(end) && peer == null) {
                        text.append(" · ").append(Component.translatable(ShipLook.TOKEN + ".ports.free"));
                        action = () -> selectFreePort.accept(end);
                    }
                }
                if (action == null) {
                    text.append(" · ").append(Component.translatable(ambiguous.contains(end)
                        ? KEY + ".conflict" : ShipLook.TOKEN + ".invalid"));
                }
                branch.addChildren(link(key + ".port." + end.port(), text, port.filter(end::equals).isPresent(), action));
            }
        }
        networks(assembly, numbers, drawn.keySet());
    }

    private UIElement roomBranch(ShipAssembly.Room placed, int number, String key, ShipAssemblies.Geometry geometry) {
        UUID id = placed.id();
        Component label = Component.literal(number + "  ").append(ShipLook.title(placed.pattern()));
        Button pick = EditorRail.entry(ShipLook.icon(placed.pattern()), label, () -> focusRoom.accept(id));
        Tokens.name(pick, key);
        pick.layout(layout -> layout.widthAuto().flexGrow(1).flexShrink(1).minWidth(0));
        if (selected.filter(id::equals).isPresent()) {
            pick.addClass("folkways_chosen");
        }
        pick.setActive(geometry != null);
        UIElement branch = Rows.page().layout(layout -> layout.paddingLeft(16).gapAll(1));
        Button fold = new Button();
        Tokens.name(fold, key + ".expand");
        fold.layout(layout -> layout.width(14).height(16).flexShrink(0));
        fold.setActive(geometry != null && !geometry.ports().isEmpty());
        Runnable show = () -> {
            boolean open = expanded.contains(id);
            fold.setText(Component.literal(open ? "−" : "+"));
            branch.setDisplay(open);
        };
        fold.setOnClick(event -> {
            if (!expanded.add(id)) {
                expanded.remove(id);
            }
            show.run();
        });
        show.run();
        list.addChildren(Rows.strip().layout(layout -> layout.gapAll(1)).addChildren(fold, pick), branch);
        return branch;
    }

    private void networks(ShipAssembly assembly, Map<UUID, Integer> numbers, Set<UUID> drawn) {
        if (!assembly.nets().isEmpty()) {
            list.addChildren(EditorRail.section(Component.translatable(KEY + ".network")));
        }
        int index = 0;
        for (var net : assembly.nets()) {
            String key = KEY + ".net." + ++index;
            var title = ShipLook.type(net.type()).copy().append(" × " + net.cells().size());
            list.addChildren(link(key, title, false, net.cells().isEmpty() ? null : () -> focusNet.accept(net)));
            for (var end : net.ends()) {
                if (drawn.contains(end.room())) {
                    var text = Component.literal("    → " + numbers.get(end.room()) + "." + end.port());
                    list.addChildren(link(key + "." + numbers.get(end.room()) + "." + end.port(), text,
                        selected.filter(end.room()::equals).isPresent(), () -> focusRoom.accept(end.room())));
                }
            }
        }
    }

    private static Button link(String key, Component text, boolean chosen, Runnable action) {
        Button row = new Button().noText();
        Tokens.name(row, key);
        row.addClass("folkways_nav");
        if (chosen) {
            row.addClass("folkways_chosen");
        }
        row.layout(layout -> layout.widthPercent(100).heightAuto().minHeight(14).paddingAll(2).flexShrink(0));
        row.addChildren(Rows.text(text));
        if (action == null) {
            row.setActive(false);
        } else {
            row.setOnClick(event -> action.run());
        }
        return row;
    }
}
