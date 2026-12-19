package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

// Clears one parcel no collection is waiting on, so strays do not fill the port.
final class StrayNode implements Node {

    private final NodeSpec spec;
    private final Vocation hauling = Vocations.required(Vocations.HAULING);
    private final WorldPos at;
    private final Map<UUID, CollectNode> collecting;

    StrayNode(WorldPos at, Stances stances, int reachTicks, Map<UUID, CollectNode> collecting) {
        this.at = at;
        this.collecting = collecting;
        this.spec = NodeSpec.of(idOf(at), DispatchContent.ID, new WorkSite.AtBlock(at), stances,
                Workload.Once.of(reachTicks, DispatchContent::haste))
            .vocation(hauling)
            .gesture(WorkGesture.SWING)
            .focus(at.cell())
            .doing(DispatchContent.TIDYING)
            .done();
    }

    // A parcel some collection waits on is spoken for wherever it is: at its pick-up point, or still in the port it was
    // sent from by hand.
    static boolean stray(Map<UUID, CollectNode> collecting, WorldPos at, PackageNetwork.Parcel parcel) {
        return collecting.values().stream().noneMatch(node -> node.owns(parcel));
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    @Override
    public Readiness readiness(ServerLevel level) {
        if (!at.in(level) || !level.isLoaded(at.block(level))) {
            return Readiness.notYet();
        }
        return Readiness.of(PackageNetworks.get().parcelsAt(level, at.block(level)).stream()
            .anyMatch(parcel -> stray(collecting, at, parcel)));
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        PackageNetwork network = PackageNetworks.get();
        if (!network.isPort(level.getBlockState(at.block(level)))) {
            return Outcome.failed(DispatchRefusal.NO_PORT);
        }
        Optional<List<ItemStack>> taken = network.clearOne(level, at.block(level),
            parcel -> stray(collecting, at, parcel));
        if (taken.isEmpty()) {
            return Outcome.failed(DispatchRefusal.NOTHING_ARRIVED);
        }
        return new Outcome.Done(List.of(Rummaged.at(at.block(level))), taken.get(),
            Optional.of(new Xp(hauling, 1)));
    }

    private static UUID idOf(WorldPos at) {
        return UUID.nameUUIDFromBytes(("folkways_create:dispatch/stray/" + at).getBytes(StandardCharsets.UTF_8));
    }
}
