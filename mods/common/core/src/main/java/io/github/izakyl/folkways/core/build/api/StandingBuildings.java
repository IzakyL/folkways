package io.github.izakyl.folkways.core.build.api;

import io.github.izakyl.folkways.core.build.Adoption;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;

/** Runs blueprint hooks on existing structures, optionally recording a finished building. */
public final class StandingBuildings {

    public enum Status {
        /** Recorded by this call. {@code on_built} ran if the drawing has one and {@code buildings.scripts} allows it. */
        ADOPTED,
        /** The colony already records this blueprint at this anchor, whoever built it. Its script did not run again. */
        ALREADY_RECORDED,
        /** The hook ran without a building record. */
        APPLIED,
        /** The blueprint or its script has no on_built hook. */
        NO_HOOK,
        /** Server policy prevented running the script. */
        DISABLED,
        /** The script failed or one or more writes were refused. Earlier successful writes remain. */
        PROBLEMS,
        /** The given colony is no longer active on this server. */
        ENDED,
        /** No blueprint with this id is loaded on the server. */
        UNKNOWN_BLUEPRINT,
        /** The file is unreadable, exceeds the {@code [blueprints]} limits or holds no block known here. */
        UNUSABLE_BLUEPRINT,
        /** Part of the structure is in unloaded chunks; ask again once they are loaded. */
        UNLOADED,
        /** Fewer than half of the blueprint's blocks stand: most likely a wrong anchor or rotation. */
        MISMATCHED,
        /** The anchor is aboard a moving structure, which is not supported. */
        MOVING_STRUCTURE
    }

    /**
     * The result of matching a structure and either running its hook or recording the building.
     *
     * @param building the building's record, for {@code ADOPTED} and {@code ALREADY_RECORDED}
     * @param missing how many of the blueprint's blocks do not stand, when checked
     * @param problems refused writes or the fault that stopped the script
     * @param writes state paths successfully written by this call, including the assigned facility ids
     */
    public record Result(Status status, Optional<UUID> building, int missing, List<String> problems,
            List<String> writes) {
        public Result {
            problems = List.copyOf(problems);
            writes = List.copyOf(writes);
        }

        public Result(Status status, Optional<UUID> building, int missing, List<String> problems) {
            this(status, building, missing, problems, List.of());
        }
    }

    private StandingBuildings() {
    }

    /**
     * Runs only the blueprint's {@code on_built(b)} on a matching structure. Uses the same block checks,
     * script permissions and local write scope as {@link #adopt}. The hook sees {@code b.id == None}.
     *
     * <p>Successful writes belong to the colony. There is no building record, undo ledger, automatic cleanup
     * or deduplication across calls. The caller decides when to run and keeps any paths it needs for cleanup.
     * Call on the server thread with the lowest corner after rotation.
     */
    public static Result runOnBuilt(Colony colony, ServerLevel level, ResourceLocation blueprint, BlockPos anchor,
            Rotation rotation, String name) {
        return Adoption.apply(colony, level, blueprint, anchor, rotation, name, false);
    }

    /**
     * Records a standing structure as a finished building and runs its blueprint's {@code on_built}. No block is
     * changed, no material spent and no damage control zone made; {@link BuildingCompletion#publish} makes one.
     *
     * <p>A blueprint block stands where the same block is in the world, whatever its state. Blocks that do not stand
     * are left out of the building, so its script does not see them. Air in the blueprint is ignored.
     *
     * <p>Repeated calls are recognised by the saved record. Once a player deletes it, or the structure is wholly
     * removed, the next call may adopt again. Call on the server thread, after the structure is placed.
     *
     * @param blueprint the library id, such as {@code example:blueprint/station}
     * @param anchor the structure's lowest corner in the world after rotation, not a template's rotation pivot
     * @param rotation how the blueprint was turned
     * @param name the building's name; blank takes the blueprint's file name
     */
    public static Result adopt(Colony colony, ServerLevel level, ResourceLocation blueprint, BlockPos anchor,
            Rotation rotation, String name) {
        return Adoption.apply(colony, level, blueprint, anchor, rotation, name, true);
    }
}
