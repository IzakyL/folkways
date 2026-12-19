package io.github.izakyl.folkways.core.shell.storage.functionalfabric;

import com.koudesuk.functionalstorage.inventory.CompactingInventoryHandler;
import com.koudesuk.functionalstorage.util.CompactingUtil;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.facility.api.control.PortReader;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.SlotWindow;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import io.github.izakyl.folkways.core.facility.api.control.TransformHint;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** The native handler accounts for all compaction forms in one shared amount. */
record CompactingPort(WorldPos anchor, CompactingInventoryHandler handler) implements ItemPort {

    @Override
    public PortIdentity identity() {
        return PortIdentity.block(anchor);
    }

    @Override
    public Set<Operation> operations() {
        return Set.of(Operation.TAKE, Operation.PUT);
    }

    @Override
    public List<TransformHint> transforms() {
        List<ItemStack> forms = handler.getResultList().stream()
            .sorted(Comparator.comparingInt(CompactingUtil.Result::getNeeded)).map(CompactingUtil.Result::getResult)
            .filter(stack -> !stack.isEmpty()).map(stack -> stack.copyWithCount(1)).toList();
        if (forms.size() < 2) {
            return List.of(new TransformHint.Compacting());
        }
        List<TransformHint> hints = new ArrayList<>();
        for (int index = 1; index < forms.size(); index++) {
            hints.add(new TransformHint.Convert(forms.get(index - 1), forms.get(index)));
        }
        return List.copyOf(hints);
    }

    @Override
    public PortReader reader(ServerLevel level, Optional<SlotWindow> window) {
        if (window.isPresent() || !valid(level)) {
            return PortReader.EMPTY;
        }
        List<PortReader.Entry> entries = List.of();
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                entries = List.of(new PortReader.Entry(stack, stack.getCount()));
                break;
            }
        }
        var reading = new PortReader.PortReading(entries, Optional.empty(), Room.NONE, Set.of(), false);
        return new PortReader() {
            @Override
            public boolean step(int budget) {
                return true;
            }

            @Override
            public PortReading result() {
                return reading;
            }
        };
    }

    @Override
    public TransferResult take(ServerLevel level, List<Pull> requested, Optional<SlotWindow> window, boolean simulate) {
        return transfer(level, window, simulate, (staged, transaction) -> {
            List<ItemStack> moved = new ArrayList<>();
            for (Pull pull : requested) {
                long left = pull instanceof Pull.Exact exact
                    ? exact.stack().getCount() : ((Pull.Matching) pull).count();
                for (int slot = 0; slot < staged.getSlots() && left > 0; slot++) {
                    ItemStack visible = staged.getStackInSlot(slot);
                    boolean matches = pull instanceof Pull.Exact exact
                        ? StackIdentity.same(visible, exact.stack())
                        : Goods.matches(visible, ((Pull.Matching) pull).spec());
                    if (!matches) {
                        continue;
                    }
                    while (left > 0) {
                        long taken = staged.extract(ItemVariant.of(visible),
                            Math.min(left, visible.getMaxStackSize()), transaction);
                        if (taken == 0) {
                            break;
                        }
                        moved.add(visible.copyWithCount((int) taken));
                        left -= taken;
                    }
                }
                if (left > 0) {
                    return new TransferResult.Refused(TransferResult.Why.NOTHING_TO_TAKE);
                }
            }
            return new TransferResult.Done(moved);
        });
    }

    @Override
    public TransferResult put(ServerLevel level, List<ItemStack> goods, Optional<SlotWindow> window, boolean simulate) {
        return transfer(level, window, simulate, (staged, transaction) -> {
            for (ItemStack stack : goods) {
                if (staged.insert(ItemVariant.of(stack), stack.getCount(), transaction) != stack.getCount()) {
                    return new TransferResult.Refused(TransferResult.Why.NO_ROOM);
                }
            }
            return new TransferResult.Done(goods);
        });
    }

    private TransferResult transfer(ServerLevel level, Optional<SlotWindow> window, boolean simulate,
                                    BiFunction<CompactingInventoryHandler, Transaction, TransferResult> action) {
        if (!valid(level) || handler.isCreative() || handler.isVoid() || Transaction.isOpen()) {
            return new TransferResult.Refused(TransferResult.Why.UNUSABLE);
        }
        if (window.isPresent()) {
            return new TransferResult.Refused(TransferResult.Why.NOT_ALLOWED);
        }
        // Fabric's native transaction snapshot stores only the amount. Emptying an unlocked
        // drawer also clears the conversion table, so always operate on a detached handler.
        var staged = new CompactingInventoryHandler(handler.getSlots(), 1) {
            @Override public void onChange() {}
            @Override public int getMultiplier() { return handler.getMultiplier(); }
            @Override public boolean hasDowngrade() { return handler.hasDowngrade(); }
            @Override public boolean isVoid() { return false; }
            @Override public boolean isCreative() { return false; }
            @Override public boolean isLocked() { return handler.isLocked(); }
        };
        staged.totalAmount = handler.totalAmount;
        CompactingData.copy(level, handler, staged);
        TransferResult result;
        try (var transaction = Transaction.openOuter()) {
            result = action.apply(staged, transaction);
            if (result.done() && !simulate) {
                transaction.commit();
            }
        }
        if (result.done() && !simulate) {
            CompactingData.copy(level, staged, handler);
            handler.onChange();
            Ports.changed(level, anchor.block(level));
        }
        return result;
    }
}
