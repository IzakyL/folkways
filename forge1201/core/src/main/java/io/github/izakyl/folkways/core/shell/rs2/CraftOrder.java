package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.autocrafting.ICraftingManager;
import com.refinedmods.refinedstorage.api.util.Action;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.shell.crafting.CraftRefusals;
import io.github.izakyl.folkways.core.shell.crafting.OrderedOutputs;
import io.github.izakyl.folkways.core.shell.crafting.TakeNode;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class CraftOrder implements TakeNode.Order {
    private final WorldPos at;
    private final ItemSpec wanted;
    private final Tally.Ticket ticket;
    private final Colony colony;
    private final OrderedOutputs.Output output;
    private ICraftingManager crafting;
    private UUID task;
    private long startedAt;
    private Optional<RefusalKind> refused = Optional.empty();

    CraftOrder(WorldPos at, ItemSpec item, Tally.Ticket ticket, Colony colony, OrderedOutputs outputs) {
        this.at = at;
        this.wanted = item;
        this.ticket = ticket;
        this.colony = colony;
        output = outputs.open(at, Goods.display(item));
        ticket.cancelWith(this::cancel);
    }

    private Optional<NetworkPort> port(ServerLevel level) {
        if (!at.in(level) || !level.isLoaded(at.block(level))
                || !colony.storesIn(level.dimension()).contains(at)) {
            return Optional.empty();
        }
        return Rs2Devices.at(level, at.block(level)).filter(port -> port.crafts()
            && StoreAccess.usability(level, port).usable() && port.allowsCraft(Goods.display(wanted))
            && port.identity().key().equals(ticket.network()));
    }

    @Override
    public Optional<RefusalKind> start(ServerLevel level) {
        if (crafting != null || refused.isPresent()) {
            return refused;
        }
        var device = port(level);
        if (device.isEmpty()) {
            return refuse(CraftRefusals.RS2.noDevice());
        }
        crafting = device.get().storage().getCraftingManager();
        if (ticket.executor() == null || ticket.nativeExecutor() != crafting || !crafting.getTasks().isEmpty()) {
            return refuse(CraftRefusals.RS2.busy());
        }
        try {
            var result = crafting.create(Goods.display(wanted), Math.toIntExact(ticket.count()));
            if (!result.isOk()) {
                return refuse(CraftRefusals.RS2.missingInputs());
            }
            var job = result.getTask();
            task = job.getId();
            TaskCompletions.watch(task);
            startedAt = level.getGameTime();
            crafting.start(job);
            return Optional.empty();
        } catch (RuntimeException failure) {
            return refuse(CraftRefusals.RS2.submissionFailed());
        }
    }

    @Override
    public Optional<RefusalKind> poll(ServerLevel level) {
        if (task == null || refused.isPresent()) {
            return refused;
        }
        var device = port(level);
        if (device.isEmpty()) {
            return refuse(CraftRefusals.RS2.noDevice());
        }
        long elapsed = level.getGameTime() - startedAt;
        if (elapsed > Math.max(12000L, ticket.estimatedWaitTicks() * 4L)) {
            return refuse(CraftRefusals.RS2.canceled());
        }
        if (elapsed <= 1 || crafting.getTask(task) != null) {
            return Optional.empty();
        }
        boolean completed = TaskCompletions.finish(task);
        task = null;
        if (!completed) {
            return refuse(CraftRefusals.RS2.canceled());
        }
        // RS1 returns crafted products to the network. Move only this order's quantity into
        // persisted custody before letting the resident begin the trip to collect it.
        var network = device.get().storage();
        if (Transfers.extract(network, wanted, ticket.count(), Action.SIMULATE) != ticket.count()) {
            return refuse(CraftRefusals.RS2.noStock());
        }
        long taken = Transfers.extract(network, wanted, ticket.count(), Action.PERFORM);
        output.receive(taken, false);
        Ports.changed(level, at.block(level));
        if (!output.ready(ticket.count())) {
            return refuse(CraftRefusals.RS2.noStock());
        }
        colony.service(Rs2Integration.OWNER, NetworkPresence.class)
            .ifPresent(presence -> presence.completed(ticket.network(), ticket.patterns(), Math.max(1L, elapsed)));
        return Optional.empty();
    }

    private Optional<RefusalKind> refuse(RefusalKind why) {
        refused = Optional.of(why);
        cancel();
        return refused;
    }

    private void cancel() {
        output.release();
        if (task != null) {
            TaskCompletions.finish(task);
            crafting.cancel(task);
            task = null;
        }
    }

    @Override
    public boolean done(ServerLevel level) {
        return poll(level).isEmpty() && output.ready(ticket.count());
    }

    @Override
    public List<ItemStack> collect() {
        return output.collect(ticket.count());
    }
}
