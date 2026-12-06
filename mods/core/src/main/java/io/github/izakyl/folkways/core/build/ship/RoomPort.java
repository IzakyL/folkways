package io.github.izakyl.folkways.core.build.ship;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.starlark.java.eval.StarlarkValue;

/** A named connection on the boundary of a room, in its unrotated drawing coordinates. */
public record RoomPort(String id, String type, String role, Direction face, BlockPos at) implements StarlarkValue {

    public static final Set<String> TYPES = Set.of("walk", "shaft", "chain", "ae2", "rs2", "mount");
    public static final Set<String> ROLES = Set.of("needs", "offers", "both");

    public RoomPort {
        if (id.isBlank() || !TYPES.contains(type) || !ROLES.contains(role) || face == null) {
            throw new IllegalArgumentException("Invalid room port " + id);
        }
        at = at.immutable();
    }

    public boolean needs() {
        return role.equals("needs") || role.equals("both");
    }

    public boolean offers() {
        return role.equals("offers") || role.equals("both");
    }

    @Override
    public boolean isImmutable() {
        return true;
    }

    public RoomPort placed(BlockPos origin, Rotation rotation) {
        return new RoomPort(id, type, role, rotation.rotate(face), origin.offset(at.rotate(rotation)));
    }

    public boolean meets(RoomPort other) {
        return type.equals(other.type) && face == other.face.getOpposite() && at.equals(other.at);
    }
}
