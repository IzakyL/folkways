package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.api.Xp;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

// Goods booked on a network shelf and taken by hand after checking the shelf still has them.
final class TakeNode implements Node {

    private final NodeSpec spec;
    private final Vocation hauling = Vocations.required(Vocations.HAULING);
    private final WorldPos at;
    private final Stash stash;
    private final ItemSpec want;
    private final long count;
    private final UUID network;
    private final InventoryFeedback feedback;
    private final Optional<InventorySnapshot.Version> observed;
    private volatile long takenAt = -1;

    TakeNode(WorldPos at, Stances stances, ItemSpec want, long count, int reachTicks, UUID network) {
        this(at, Stash.at(at), stances, want, count, reachTicks, network, InventoryFeedback.NONE, Optional.empty());
    }

    TakeNode(WorldPos at, Stash stash, Stances stances, ItemSpec want, long count, int reachTicks, UUID network,
             InventoryFeedback feedback, Optional<InventorySnapshot.Version> observed) {
        this.at = at;
        this.stash = stash;
        this.feedback = feedback;
        this.observed = observed;
        this.want = want;
        this.count = count;
        this.network = network;
        this.spec = NodeSpec.of(UUID.randomUUID(), DispatchContent.ID, new WorkSite.AtBlock(at), stances,
                Workload.Once.of(reachTicks, DispatchContent::haste))
            .gives(new Amount(want, count))
            .doing(Doings.FETCHING, want)
            .vocation(hauling)
            .gesture(WorkGesture.SWING)
            .focus(at.cell())
            .done();
    }

    @Override
    public Optional<StockDraw> stockDraw() {
        return Optional.of(new StockDraw(stash, new Amount(want, count)));
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    WorldPos container() {
        return at;
    }

    UUID network() {
        return network;
    }

    ItemSpec goods() {
        return want;
    }

    long count() {
        return count;
    }

    // When the goods left the container, or -1 while they are still there.
    long takenAt() {
        return takenAt;
    }

    // Until it is begun, another container or an order may serve in its place.
    @Override
    public boolean replannable() {
        return true;
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        if (!at.in(level) || !level.isLoaded(at.block(level))) {
            stale();
            return Outcome.failed(DispatchRefusal.NO_SUPPLY);
        }
        List<ItemStack> taken = PackageNetworks.get().takeOut(level, at.block(level),
            stack -> Goods.matches(stack, want), count);
        if (taken.isEmpty()) {
            stale();
            return Outcome.failed(DispatchRefusal.NO_SUPPLY);
        }
        InventoryFeedback.store(level, at);
        takenAt = level.getGameTime();
        return new Outcome.Done(List.of(Rummaged.at(at.block(level))), taken, Optional.of(new Xp(hauling, 1)));
    }

    private void stale() {
        observed.ifPresent(version -> feedback.stale(stash, version));
    }
}
