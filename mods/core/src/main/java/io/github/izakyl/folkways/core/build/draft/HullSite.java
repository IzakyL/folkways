package io.github.izakyl.folkways.core.build.draft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.starlark.java.annot.Param;
import net.starlark.java.annot.StarlarkBuiltin;
import net.starlark.java.annot.StarlarkMethod;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkValue;

@StarlarkBuiltin(name = "hull", doc = "The ship a site stands on: its blocks and the sockets it already shows,"
    + " in points counted from the site's anchor.")
public final class HullSite implements StarlarkValue {

    private final Derivation drawing;
    private final HullWorld.View view;
    private final BlockPos anchor;

    HullSite(Derivation drawing, HullWorld.View view) {
        this.drawing = drawing;
        this.view = view;
        this.anchor = drawing.commission().hint().anchor();
    }

    @StarlarkMethod(name = "frame", doc = "The ship's id.", structField = true)
    public String frame() {
        return view.frame().toString();
    }

    @StarlarkMethod(name = "deck", doc = "The height, from the anchor, of the deck under the site: -1.",
        structField = true)
    public int deck() {
        return view.deck() - 1 - anchor.getY();
    }

    @StarlarkMethod(name = "sockets", doc = "The sockets the ship shows, nearest first: a door or doorway (walk),"
        + " a shaft end (shaft), a redstone link transmitter (redstone), a receiver or control terminal (control), and those built"
        + " modules marked with socket:<type> labels. type picks one kind.",
        parameters = {@Param(name = "type", defaultValue = "None", named = true, allowedTypes = {
            @net.starlark.java.annot.ParamType(type = String.class),
            @net.starlark.java.annot.ParamType(type = net.starlark.java.eval.NoneType.class)})})
    public StarlarkList<Port> sockets(Object type) throws EvalException {
        if (type instanceof String wanted && !HullSocket.TYPES.contains(wanted)) {
            throw Starlark.errorf("a socket is walk, shaft, redstone or control, not '%s'", wanted);
        }
        List<Port> found = view.sockets().stream()
            .filter(socket -> !(type instanceof String wanted) || socket.type().equals(wanted))
            .sorted(java.util.Comparator.comparingDouble(socket -> socket.cell().distSqr(anchor)))
            .map(socket -> new Port(Point.of(socket.cell().subtract(anchor)), socket.facing().getName(),
                socket.type())).toList();
        return StarlarkList.immutableCopyOf(found);
    }

    @StarlarkMethod(name = "has", doc = "Whether the ship holds a block at the point.",
        parameters = {@Param(name = "at")})
    public boolean has(Point at) throws EvalException {
        return !drawing.read(at.x(), at.y(), at.z()).isAir();
    }

    @StarlarkBuiltin(name = "socket", doc = "One socket: where it is, which way out of it a connector leaves,"
        + " and its kind.")
    public record Port(Point at, String facing, String type) implements StarlarkValue {

        @StarlarkMethod(name = "at", doc = "The socket's cell.", structField = true)
        public Point point() {
            return at;
        }

        @StarlarkMethod(name = "facing", doc = "north, east, south, west, up or down.", structField = true)
        public String way() {
            return facing;
        }

        @StarlarkMethod(name = "type", doc = "walk, shaft, redstone, control, or '' for a free placement.",
            structField = true)
        public String kind() {
            return type;
        }

        @Override
        public boolean isImmutable() {
            return true;
        }
    }
}
