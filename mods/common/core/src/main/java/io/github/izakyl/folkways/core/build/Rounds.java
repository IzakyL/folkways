package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.DraftTemplate;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.World;
import io.github.izakyl.folkways.core.front.api.Settings;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class Rounds {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-patterns");

    private Rounds() {
    }

    // What a drafting thread hands back is taken up on the server's thread; once the server has stopped, it is not.
    static <T> CompletableFuture<T> onServer(ServerLevel level, CompletableFuture<T> drawing) {
        MinecraftServer server = level.getServer();
        return drawing.thenApplyAsync(Function.identity(), task -> {
            if (!server.isStopped()) {
                server.execute(task);
            }
        });
    }

    /** Logs what went wrong in taking up a drawing, which would otherwise vanish into its future. */
    static void logged(CompletableFuture<?> taken) {
        taken.whenComplete((done, broken) -> {
            if (broken != null) {
                LOGGER.error("taking up a drawing failed", broken);
            }
        });
    }

    static Optional<Blueprint> blueprintOf(ServerLevel level, String name, Draft draft) {
        return StructureNbt.toBlueprint(
            DraftTemplate.of(draft, SharedConstants.getCurrentVersion().getDataVersion().getVersion()),
            level.registryAccess(), UUID.randomUUID(), name, level.getGameTime(), StructureNbt.AirMeaning.EXCAVATE,
            BlueprintBook.maxCaptureBlocks());
    }

    static Optional<Blueprint> blueprintOf(ServerLevel level, String name, Drawn.Ready ready) {
        return StructureNbt.toBlueprint(
            DraftTemplate.of(ready, SharedConstants.getCurrentVersion().getDataVersion().getVersion()),
            level.registryAccess(), UUID.randomUUID(), name, level.getGameTime(), StructureNbt.AirMeaning.EXCAVATE,
            BlueprintBook.maxCaptureBlocks());
    }

    sealed interface Once {

        record Drafted(Blueprint blueprint, BlockPos corner, Marks marks) implements Once {
        }

        record Refused(Component why, String key) implements Once {

            Refused(Component why) {
                this(why, "");
            }
        }
    }

    static CompletableFuture<Once> drawOnce(ServerLevel level, Pattern pattern, Hint hint, Settings settings,
            Direction facing) {
        World world = pattern.capture(level, hint);
        return onServer(level, draw(pattern, hint, settings, facing, world))
            .thenApply(drawn -> blueprinted(level, pattern, drawn));
    }

    /** A redrawn way sees its original ground below its former drawing, including outside its painted band. */
    static CompletableFuture<Once> drawDistrict(ServerLevel level, Pattern pattern, Hint hint, Settings settings,
            Direction facing, List<BlockPos> ground, Direction normal, Set<SurfaceCell> anchors,
            Map<Cell, Integer> graded, Map<Cell, District.Terrain> terrain) {
        World captured = pattern.capture(level, hint);
        Map<Cell, Integer> tops = ground.stream().collect(Collectors.toUnmodifiableMap(
            at -> new Cell(at.getX(), at.getZ()), BlockPos::getY, Math::max));
        World world = new World() {
            @Override
            public Optional<BlockState> block(BlockPos at) {
                Cell cell = new Cell(at.getX(), at.getZ());
                var original = normal == Direction.UP ? terrain.get(cell) : null;
                Integer pad = graded.get(cell);
                if (pad == null && original != null) {
                    if (at.getY() >= original.top()) {
                        // Vegetation does not alter surveyed ground, but the pattern must still be able to clear it.
                        return Optional.of(captured.block(at).filter(SiteGround::vegetation)
                            .orElse(Blocks.AIR.defaultBlockState()));
                    }
                    if (at.getY() >= original.bed()) {
                        return Optional.of(Blocks.WATER.defaultBlockState());
                    }
                    return Optional.of(captured.block(at).filter(state -> !state.isAir() && state.getFluidState().isEmpty())
                        .orElse(Blocks.DIRT.defaultBlockState()));
                }
                if (pad == null) {
                    Optional<BlockState> state = captured.block(at);
                    // A district path may read the verge beyond its loaded paint. Nothing is built on an
                    // unavailable verge; it is not a reason to refuse the loaded part of the road.
                    return state.isEmpty() && hint instanceof Hint.Path && !tops.containsKey(cell)
                        ? Optional.of(Blocks.AIR.defaultBlockState()) : state;
                }
                if (at.getY() >= pad) {
                    return Optional.of(Blocks.AIR.defaultBlockState());
                }
                // Below the pad is ground, read or not.
                return Optional.of(captured.block(at).map(state -> state.isAir() || state.canBeReplaced()
                    ? Blocks.DIRT.defaultBlockState() : state).orElse(Blocks.DIRT.defaultBlockState()));
            }

            @Override
            public OptionalInt top(int x, int z) {
                Cell cell = new Cell(x, z);
                Integer painted = tops.get(cell);
                if (painted != null) {
                    return OptionalInt.of(painted);
                }
                Integer pad = graded.get(cell);
                if (pad != null) {
                    return OptionalInt.of(pad);
                }
                var original = normal == Direction.UP ? terrain.get(cell) : null;
                if (original != null) {
                    return OptionalInt.of(original.top());
                }
                OptionalInt top = captured.top(x, z);
                return top.isEmpty() && hint instanceof Hint.Path ? OptionalInt.of(captured.floor()) : top;
            }

            @Override
            public int floor() {
                return captured.floor();
            }
        };
        return onServer(level, Drafting.draw(pattern, new Commission(hint, settings, world, facing,
            Patterns.seedOf(pattern, hint), normal, anchors)))
            .thenApply(drawn -> blueprinted(level, pattern, drawn));
    }

    static CompletableFuture<Drawn> draw(Pattern pattern, Hint hint, Settings settings, Direction facing, World world) {
        return Drafting.draw(pattern, new Commission(hint, settings, world, facing, Patterns.seedOf(pattern, hint)));
    }

    private static Once blueprinted(ServerLevel level, Pattern pattern, Drawn drawn) {
        if (drawn instanceof Drawn.Refused refused) {
            return new Once.Refused(refused.component(), refused.explanation().map(notice -> notice.key())
                .orElse(refused.why().translationKey()));
        }
        Drawn.Ready ready = (Drawn.Ready) drawn;
        return blueprintOf(level, pattern.id().getPath(), ready)
            .<Once>map(blueprint -> new Once.Drafted(blueprint, ready.corner(), Marks.of(ready.draft())))
            .orElseGet(() -> new Once.Refused(
                Component.translatable("folkways.blueprint.too_large", BlueprintBook.maxCaptureBlocks())));
    }
}
