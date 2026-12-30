package io.github.izakyl.folkways.core.build.api;

import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.Commissions;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/**
 * Builds from the server's library for a trusted add-on. Call on the server thread and let the server keep ticking
 * while the drawing is prepared. The caller chooses the colony and checks any player's access to it and the drawing.
 * A blank name numbers the site. Completion runs the drawing's script under the usual building script policy.
 */
public final class Construction {

    public sealed interface Drawing permits Blueprint, Pattern {
    }

    /** Anchor is the lowest corner after transformation. Excavating clears air cells in the blueprint. */
    public record Blueprint(ResourceLocation id, BlockPos anchor, Rotation rotation, Mirror mirror, boolean excavate,
            String name, boolean autoDamageControl) implements Drawing {
        public Blueprint {
            anchor = anchor.immutable();
        }

        public Blueprint(ResourceLocation id, BlockPos anchor) {
            this(id, anchor, Rotation.NONE, Mirror.NONE, false, "", true);
        }
    }

    /** Mark a zone or a path. Settings override the pattern's defaults, as in a commissioning request. */
    public record Pattern(ResourceLocation id, Hint hint, Direction facing, CompoundTag settings, String name,
            boolean autoDamageControl) implements Drawing {
        public Pattern {
            settings = settings.copy();
        }

        public Pattern(ResourceLocation id, Hint hint, Direction facing) {
            this(id, hint, facing, new CompoundTag(), "", true);
        }

        @Override
        public CompoundTag settings() {
            return settings.copy();
        }
    }

    public enum Status {
        COMMISSIONED, RAISED, UNAVAILABLE, UNKNOWN_BLUEPRINT, INVALID_BLUEPRINT, UNKNOWN_PATTERN_OR_MARK,
        INVALID_SETTINGS, DRAWING_REFUSED, TOO_MANY_ORDERS, RAISE_FAILED, CANCELLED
    }

    /**
     * The order id for a commission or the building id for a raise. Raising a matching outstanding order keeps
     * its id and lets the order finish normally. A refusal has no id.
     */
    public record Result(Status status, Optional<UUID> id, Component message) {
        public boolean filed() {
            return id.isPresent();
        }
    }

    public enum Stage {
        PENDING, BUILT, CANCELLED, UNKNOWN, UNAVAILABLE
    }

    /**
     * The order and its eventual building share one id. Progress is the same tally as on the order card, available
     * once the site is open. A built drawing can have problems from its script even though construction succeeded.
     */
    public record Snapshot(UUID id, Stage stage, Optional<Commissioning.Progress> progress, List<String> problems) {
        public Snapshot {
            problems = List.copyOf(problems);
        }

        public Snapshot(UUID id, Stage stage) {
            this(id, stage, Optional.empty(), List.of());
        }
    }

    private Construction() {
    }

    /**
     * Looks up a saved order or building id, including after restart. Cancelled orders remain visible during
     * cleanup. After cleanup or removal of a building, the id is unknown. No historical records are kept.
     */
    public static Snapshot lookup(Colony colony, UUID id) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(site -> site.lookup(id))
            .orElseGet(() -> new Snapshot(id, Stage.UNAVAILABLE));
    }

    /**
     * Waits for a pending order to finish or be cancelled. Other stages return immediately. The future resolves
     * with UNAVAILABLE if the colony closes. After a reload, subscribe again using the saved id.
     * Cancelling the future only stops this caller waiting.
     */
    public static CompletableFuture<Snapshot> completion(Colony colony, UUID id) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(site -> site.completion(id))
            .orElseGet(() -> CompletableFuture.completedFuture(new Snapshot(id, Stage.UNAVAILABLE)));
    }

    /** Calls off a pending order just as the order card does. Existing blocks stay in place. */
    public static boolean cancel(Colony colony, UUID id) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(site -> site.cancelOrder(id)).orElse(false);
    }

    /** Files work for the colony's builders. The future completes when the order is filed or refused. */
    public static CompletableFuture<Result> commission(Colony colony, ServerLevel level, Drawing drawing) {
        return Commissions.build(colony, level, drawing, false);
    }

    /** Places blocks over server ticks without builders or materials. Completes after placement or on refusal. */
    public static CompletableFuture<Result> raise(Colony colony, ServerLevel level, Drawing drawing) {
        return Commissions.build(colony, level, drawing, true);
    }
}
