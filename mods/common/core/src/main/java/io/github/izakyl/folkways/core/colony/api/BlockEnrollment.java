package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.front.engine.colony.BlockSweep;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySites;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Registers blocks and points for a colony without a player. Call on the server thread. */
public final class BlockEnrollment {

    public static final int MOST_CELLS = 32_768;

    public enum Status {
        ENROLLED, ALREADY_HELD, UNLOADED, NOT_ENROLLABLE, NO_BLOCK_ENTITY, PROXY_MEMBER, OCCUPIED, ENDED
    }

    /** The colony's new or existing claim, or the refusal. A rejected proxy store also explains why. */
    public record Result(Status status, Optional<Claim> claim, Optional<Component> reason) {
        private Result(Status status) {
            this(status, Optional.empty(), Optional.empty());
        }
    }

    private BlockEnrollment() {
    }

    /**
     * Registers the site under the delegation that accepts it, falling back to a store for an ordinary container.
     * Either half of a double chest names the same claim. The first registration remembers the supplied site.
     * A claim this colony already has at the anchor is returned as is, even if suspended or held for another use.
     */
    public static Result enroll(Colony colony, ServerLevel level, BlockPos site) {
        if (!standing(colony, level)) {
            return new Result(Status.ENDED);
        }
        if (!level.isLoaded(site)) {
            return new Result(Status.UNLOADED);
        }
        var candidate = ColonySites.candidate(level, site).orElse(null);
        if (candidate == null) {
            return new Result(Status.NOT_ENROLLABLE);
        }
        BlockPos anchor = candidate.anchor();
        if (!level.isLoaded(anchor)) {
            return new Result(Status.UNLOADED);
        }
        if (!anchor.equals(site) && ColonySites.accepting(level, anchor).isEmpty()) {
            return new Result(Status.NOT_ENROLLABLE);
        }
        if (!candidate.canRegister(level)) {
            return new Result(Status.NO_BLOCK_ENTITY);
        }
        WorldPos at = WorldPos.of(level, anchor);
        var held = colony.claimAt(at);
        if (held.isPresent()) {
            return new Result(Status.ALREADY_HELD, held, Optional.empty());
        }
        var refusal = candidate.proxyRefusal(level, colony);
        if (refusal.isPresent()) {
            return new Result(Status.PROXY_MEMBER, Optional.empty(), refusal);
        }
        var added = ColonyGround.hold(level, colony, candidate.kind().id(), anchor);
        if (added.isEmpty()) {
            return new Result(Status.OCCUPIED);
        }
        var id = added.get().id();
        colony.site(id, WorldPos.of(level, site));
        return new Result(Status.ENROLLED, colony.claim(id), Optional.empty());
    }

    /**
     * As for the book's sweep, takes only the selected delegation ids in the inclusive box. Skips unloaded cells,
     * unchanged claims and refused sites. Returns the claims newly made at selected anchors, once each, in sweep order.
     * An ended colony or a box larger than {@link #MOST_CELLS} cells gets nothing.
     */
    public static List<Claim> sweep(Colony colony, ServerLevel level, BlockPos first, BlockPos last,
                                   Set<ResourceLocation> kinds) {
        if (!standing(colony, level)) {
            return List.of();
        }
        List<Claim> added = new ArrayList<>();
        BlockSweep.found(level, first, last).forEach((kind, anchors) -> {
            if (kinds.contains(kind.id())) {
                for (BlockPos anchor : anchors) {
                    ColonyGround.hold(level, colony, kind.id(), anchor).ifPresent(added::add);
                }
            }
        });
        return List.copyOf(added);
    }

    private static boolean standing(Colony colony, ServerLevel level) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Blocks are enrolled on the server thread");
        }
        return Colonies.of(level.getServer(), colony.id()).isPresent();
    }
}
