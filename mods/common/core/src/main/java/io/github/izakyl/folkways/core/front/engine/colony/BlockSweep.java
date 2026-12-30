package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.NoticeKind;
import io.github.izakyl.folkways.core.colony.api.BlockEnrollment;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

// Every block in a marked box the book could take in one by one, taken in at once: the box is looked through by the
// same rules a single point follows, so either half of a double chest names one member.
public final class BlockSweep {

    public static final int MOST_CELLS = BlockEnrollment.MOST_CELLS;

    public enum Swept implements NoticeKind {
        TAKEN;

        @Override
        public String translationKey() {
            return "folkways.sweep." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum SweepRefusal implements RefusalKind.Named {
        TOO_LARGE,
        NOTHING_TO_TAKE;
    }

    private BlockSweep() {
    }

    public static boolean fits(BlockPos min, BlockPos max) {
        long width = Math.abs((long) max.getX() - min.getX()) + 1;
        long height = Math.abs((long) max.getY() - min.getY()) + 1;
        long depth = Math.abs((long) max.getZ() - min.getZ()) + 1;
        return width <= MOST_CELLS / height / depth;
    }

    // The blocks each delegation would take, by the cell each is held under, in the order they were come upon.
    public static Map<Delegation, List<BlockPos>> found(Level level, BlockPos min, BlockPos max) {
        Map<Delegation, List<BlockPos>> found = new LinkedHashMap<>();
        if (!fits(min, max)) {
            return found;
        }
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(min, max)) {
            var candidate = ColonySites.candidate(level, cell).orElse(null);
            if (candidate != null && seen.add(candidate.anchor()) && candidate.present(level)) {
                found.computeIfAbsent(candidate.kind(), any -> new ArrayList<>()).add(candidate.anchor());
            }
        }
        return found;
    }

    // Takes in what the chosen delegations would, past what some colony already holds.
    public static Attempt take(ServerLevel level, Colony colony, BlockPos min, BlockPos max,
                               Set<ResourceLocation> kinds, ServerPlayer player) {
        if (!fits(min, max)) {
            return told(player, Attempt.refused(SweepRefusal.TOO_LARGE));
        }
        int taken = BlockEnrollment.sweep(colony, level, min, max, kinds).size();
        if (taken == 0) {
            return told(player, Attempt.refused(SweepRefusal.NOTHING_TO_TAKE));
        }
        player.displayClientMessage(Notice.of(Swept.TAKEN, Notice.count(taken)).component(), true);
        return Attempt.went();
    }

    private static Attempt told(ServerPlayer player, Attempt attempt) {
        attempt.refusal().ifPresent(why -> player.displayClientMessage(why.component(), true));
        return attempt;
    }
}
