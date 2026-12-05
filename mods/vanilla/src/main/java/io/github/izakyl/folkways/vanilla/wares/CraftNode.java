package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Recourse;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkNoise;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.work.api.Ending;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;

abstract class CraftNode implements Node {

    private static final int FULL_WAIT_TICKS = 40;

    private final NodeSpec spec;
    private final WorldPos at;
    private final Block block;

    CraftNode(NodeSpec spec, WorldPos at, Block block) {
        this.spec = spec;
        this.at = at;
        this.block = block;
    }

    static NodeSpec.Builder specOf(WorldPos at, Stances stances, Workload workload) {
        return specOf(UUID.randomUUID(), at, stances, workload);
    }

    static NodeSpec.Builder specOf(UUID id, WorldPos at, Stances stances, Workload workload) {
        return specOf(id, new WorkSite.AtBlock(at), stances, workload);
    }

    static NodeSpec.Builder specOf(WorkSite site, Stances stances, Workload workload) {
        return specOf(UUID.randomUUID(), site, stances, workload);
    }

    private static NodeSpec.Builder specOf(UUID id, WorkSite site, Stances stances, Workload workload) {
        return NodeSpec
            .of(id, WaresContent.ID, site, stances, workload)
            .vocation(WaresContent.trade())
            .gesture(WorkGesture.SWING)
            .focus(site.cell());
    }

    private BlockWatch.Handle blockWatch;

    @Override
    public Optional<RefusalKind> planned(ServerLevel level, Consumer<RefusalKind> fail) {
        if (at.in(level) && spec.site() instanceof WorkSite.AtBlock) {
            BlockPos cell = at.block(level);
            blockWatch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(cell)), Interests.BLOCK_TYPE, changes -> {
                if (changes.stream().anyMatch(change -> change.rebuild()
                        || change.before().getBlock() != change.after().getBlock())) {
                    refusal(level).ifPresent(fail);
                }
            });
        }
        return refusal(level);
    }

    @Override
    public void ended(ServerLevel level, Ending how) {
        if (blockWatch != null) {
            blockWatch.close();
            blockWatch = null;
        }
    }

    @Override
    public final NodeSpec spec() {
        return spec;
    }

    @Override
    public final Outcome commit(ServerLevel level, Worker who) {
        if (!standing(level) || worker().filter(id -> !id.equals(who.resident().id())).isPresent()) {
            return Outcome.failed(WaresRefusal.NOT_A_STATION);
        }
        return work(level, who);
    }

    abstract Outcome work(ServerLevel level, Worker who);

    // A station broken or taken away is no place to work any more: the node fails, and what it was grown for is
    // grown again elsewhere, rather than a load waiting at the empty spot for a slot that will never empty.
    @Override
    public Optional<RefusalKind> refusal(ServerLevel level) {
        return at.in(level) && level.isLoaded(at.block(level)) && !standing(level)
            ? Optional.of(WaresRefusal.NOT_A_STATION)
            : Optional.empty();
    }

    // A slot some other hand filled empties again as the cooker works; a station gone does not come back.
    @Override
    public Recourse failing(ServerLevel level, RefusalKind why) {
        return why == WaresRefusal.STATION_FULL ? Recourse.waitFor(FULL_WAIT_TICKS) : Recourse.FAIL;
    }

    boolean standing(ServerLevel level) {
        return at.in(level) && level.isLoaded(at.block(level)) && level.getBlockState(at.block(level)).is(block)
            && !io.github.izakyl.folkways.core.facility.api.DefinedFacilities.covers(level, at);
    }

    final Optional<Container> machine(ServerLevel level) {
        return Machines.at(level, at.block(level));
    }

    final BlockPos cell() {
        return at.cell();
    }

    List<WorkNoise> worked() {
        return StationNoise.of(block, cell());
    }

    final Optional<Xp> earned() {
        return earned(1);
    }

    final Optional<Xp> earned(int times) {
        return Optional.of(new Xp(WaresContent.trade(), times));
    }
}
