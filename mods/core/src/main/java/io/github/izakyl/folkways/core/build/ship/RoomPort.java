package io.github.izakyl.folkways.core.build.ship;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.starlark.java.eval.StarlarkValue;

/** A named connection on the boundary of a room, in its unrotated drawing coordinates. */
public record RoomPort(String id, String type, Direction face, BlockPos at, Spin spin) implements StarlarkValue {

    public static final Set<String> TYPES = Set.of("walk", "shaft", "chain", "ae2", "rs2", "mount", "hoist");

    public RoomPort {
        if (id.isBlank() || !TYPES.contains(type) || face == null || spin == null || !type.equals("shaft") && spin != Spin.ANY) {
            throw new IllegalArgumentException("Invalid room port " + id);
        }
        at = at.immutable();
    }

    public enum Spin {
        ANY, CLOCKWISE, COUNTER_CLOCKWISE;

        public static Spin parse(String value) {
            return switch (value) {
                case "any" -> ANY;
                case "clockwise" -> CLOCKWISE;
                case "counter-clockwise" -> COUNTER_CLOCKWISE;
                default -> throw new IllegalArgumentException("Invalid shaft spin " + value);
            };
        }

        /** Sign of the right-handed angular velocity along the positive world axis. */
        public int sign(Direction face) {
            return this == ANY ? 0 : (this == CLOCKWISE ? -1 : 1) * face.getAxisDirection().getStep();
        }
    }

    public RoomPort(String id, String type, Direction face, BlockPos at) {
        this(id, type, face, at, Spin.ANY);
    }

    @Override
    public boolean isImmutable() {
        return true;
    }

    public RoomPort placed(BlockPos origin, Rotation rotation) {
        return new RoomPort(id, type, rotation.rotate(face), origin.offset(at.rotate(rotation)), spin);
    }

    public boolean meets(RoomPort other) {
        return type.equals(other.type) && face == other.face.getOpposite() && at.equals(other.at);
    }
}
