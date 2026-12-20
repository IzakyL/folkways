package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.build.ship.NegotiatedRouter;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipNets;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Trace the generated paths through the shell without changing picking or the preview world. */
final class WiringOverlay {

    private static final String TOKEN = "folkways.design.wiring";
    private static final List<String> TYPES = List.of("shaft", "rs2");

    private record Piece(AABB box, int color, int step) {
    }

    final UIElement controls = new UIElement();
    private final EditorLayers layers;
    private final Label legend = Rows.value(Component.empty());
    private final List<Piece> pieces = new ArrayList<>();
    private final java.util.Set<BlockPos> routed = new java.util.HashSet<>();
    private long start;
    private int length;

    WiringOverlay(EditorLayers layers) {
        this.layers = layers;
        // Under the top bar, in the middle: what the layer traces, while it is on.
        controls.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).right(0)
            .top(EditorChrome.barHeight() + 4)
            .flexDirection(FlexDirection.COLUMN).alignItems(AlignItems.CENTER));
        controls.setAllowHitTest(false);
        Tokens.name(legend, TOKEN + ".legend");
        legend.layout(layout -> layout.paddingHorizontal(6).paddingVertical(2));
        legend.style(style -> style.background(new ColorRectTexture(Inks.PLATE)));
        legend.setAllowHitTest(false);
        controls.addChildren(legend);
        layers.listen(() -> {
            start = Util.getMillis();
            refresh();
        });
        refresh();
    }

    private boolean enabled() {
        return layers.on(EditorLayers.Layer.WIRING);
    }

    private void refresh() {
        legend.setDisplay(enabled());
    }

    /** The routes and terminals that stay solid while the shell is translucent. */
    java.util.Set<BlockPos> routed() {
        return java.util.Set.copyOf(routed);
    }

    void update(List<ShipAssembly.Net> nets, Map<ShipAssembly.End, RoomPort> ports) {
        pieces.clear();
        routed.clear();
        nets.forEach(net -> net.cells().forEach(cell -> routed.add(cell.at())));
        var caption = Component.empty();
        for (String type : TYPES) {
            int color = ShipLook.typeColor(type);
            var terminals = ports.values().stream().filter(port -> port.type().equals(type)).toList();
            if (terminals.isEmpty()) {
                continue;
            }
            for (RoomPort port : terminals) {
                routed.add(port.at());
                pieces.add(new Piece(new AABB(port.at()).deflate(0.17), color, -1));
            }
            int count = 0;
            for (var net : nets) {
                if (net.type().equals(type) && !net.cells().isEmpty()) {
                    trace(net, ports, color);
                    count += net.cells().size();
                }
            }
            if (!caption.getSiblings().isEmpty()) {
                caption.append("   ");
            }
            caption.append(Component.literal("■ ").withStyle(s -> s.withColor(color)))
                .append(ShipLook.type(type).copy().append(" × " + count));
        }
        length = pieces.stream().mapToInt(Piece::step).max().orElse(0);
        legend.setText(caption.getSiblings().isEmpty() ? Component.translatable(TOKEN + ".none") : caption);
        refresh();
    }

    // Route cells are stored in spatial order. Walk the actual connections from the first terminal so
    // the pulse splits at junctions, and never bridges parallel shafts or the blind side of a gearbox.
    private void trace(ShipAssembly.Net net, Map<ShipAssembly.End, RoomPort> ports, int color) {
        Map<BlockPos, Integer> axes = new HashMap<>();
        net.cells().forEach(cell -> axes.put(cell.at(), ShipNets.axes(net.type(), cell.state())));
        var terminals = net.ends().stream().map(ports::get).filter(Objects::nonNull).toList();
        var pending = new ArrayDeque<BlockPos>();
        Map<BlockPos, Integer> distance = new HashMap<>();
        for (RoomPort terminal : terminals) {
            BlockPos at = terminal.at().relative(terminal.face());
            if (axes.containsKey(at)) {
                pending.add(at);
                distance.put(at, 1);
                break;
            }
        }
        while (!pending.isEmpty()) {
            BlockPos at = pending.remove();
            int step = distance.get(at);
            int mask = axes.get(at);
            if (Integer.bitCount(mask) == 2) {
                pieces.add(new Piece(new AABB(at).deflate(0.22), color, step));
            }
            for (Direction way : Direction.values()) {
                BlockPos next = at.relative(way);
                if ((mask & axes.getOrDefault(next, 0) & NegotiatedRouter.axis(way.getAxis())) == 0) {
                    continue;
                }
                if (distance.putIfAbsent(next, step + 1) == null) {
                    pending.add(next);
                }
                if (at.compareTo(next) < 0) {
                    link(at, next, color, Math.max(step, distance.get(next)));
                }
            }
        }
        for (RoomPort terminal : terminals) {
            BlockPos at = terminal.at().relative(terminal.face());
            if (distance.containsKey(at)) {
                link(terminal.at(), at, color, distance.get(at));
            }
        }
    }

    private void link(BlockPos from, BlockPos to, int color, int step) {
        pieces.add(new Piece(new AABB(Vec3.atCenterOf(from), Vec3.atCenterOf(to)).inflate(0.14), color, step));
    }

    void render(PoseStack pose, VertexConsumer through, float alpha) {
        if (!enabled() || pieces.isEmpty()) {
            return;
        }
        double pulse = (Util.getMillis() - start) % 2400 / 1900.0 * (length + 1);
        for (Piece piece : pieces) {
            ShipScene.fill(pose, through, piece.box(), piece.color(), alpha);
            if (piece.step() > 0 && Math.abs(pulse - piece.step()) < 0.6) {
                ShipScene.fill(pose, through, piece.box(), 0xFFF7CB, alpha * 0.8f);
            }
        }
    }
}
