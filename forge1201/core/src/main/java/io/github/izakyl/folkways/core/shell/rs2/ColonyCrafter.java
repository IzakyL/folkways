package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.RSItems;
import com.refinedmods.refinedstorage.api.autocrafting.ICraftingManager;
import com.refinedmods.refinedstorage.api.autocrafting.ICraftingPattern;
import com.refinedmods.refinedstorage.api.autocrafting.ICraftingPatternContainer;
import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.util.Action;
import com.refinedmods.refinedstorage.item.PatternItem;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.shell.crafting.ColonyRecipes;
import io.github.izakyl.folkways.core.shell.crafting.NetworkBuffers;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/** A processing pattern whose inputs go directly into a colony's persistent service queue. */
public final class ColonyCrafter implements ICraftingPatternContainer {
    private static final Map<ICraftingManager, List<ColonyCrafter>> ACTIVE = new IdentityHashMap<>();

    private final NetworkBuffers buffers;
    private final INetwork network;
    private final NetworkPort device;
    private final WorldPos at;
    private final String reference;
    private final UUID id;
    private final ICraftingPattern pattern;

    static Optional<ColonyCrafter> create(NetworkBuffers buffers, NetworkPort device, ColonyRecipes.Entry entry) {
        var recipe = entry.recipe();
        if (recipe.inputs().isEmpty() || recipe.inputs().size() > 9
                || recipe.outputs().isEmpty() || recipe.outputs().size() > 9) {
            return Optional.empty();
        }
        var stack = new ItemStack(RSItems.PATTERN.get());
        PatternItem.setToCurrentVersion(stack);
        PatternItem.setProcessing(stack, true);
        PatternItem.setExact(stack, true);
        int index = 0;
        for (var input : recipe.inputs()) {
            var sample = Goods.display(input.spec());
            if (sample.isEmpty() || !Goods.matches(sample, input.spec()) || input.count() < 1 || input.count() > 64) {
                return Optional.empty();
            }
            PatternItem.setInputSlot(stack, index++, sample.copyWithCount((int) input.count()));
        }
        index = 0;
        for (var output : recipe.outputs()) {
            var sample = Goods.display(output.spec());
            if (sample.isEmpty() || output.count() < 1 || output.count() > 64) {
                return Optional.empty();
            }
            PatternItem.setOutputSlot(stack, index++, sample.copyWithCount((int) output.count()));
        }
        var crafter = new ColonyCrafter(buffers, device, entry.reference(), stack);
        return crafter.pattern != null && crafter.pattern.isValid() ? Optional.of(crafter) : Optional.empty();
    }

    private ColonyCrafter(NetworkBuffers buffers, NetworkPort device, String reference, ItemStack stack) {
        this.buffers = buffers;
        this.device = device;
        this.network = device.storage();
        this.reference = reference;
        this.at = device.anchor();
        this.id = UUID.nameUUIDFromBytes((at + "|" + reference).getBytes(StandardCharsets.UTF_8));
        this.pattern = RSItems.PATTERN.get().create(network.getLevel(), stack, this);
    }

    public static void append(ICraftingManager manager, List<ICraftingPatternContainer> containers) {
        containers.addAll(ACTIVE.getOrDefault(manager, List.of()));
    }

    void register() {
        ACTIVE.computeIfAbsent(network.getCraftingManager(), ignored -> new ArrayList<>()).add(this);
    }

    void unregister() {
        var manager = network.getCraftingManager();
        var list = ACTIVE.get(manager);
        if (list != null) {
            list.remove(this);
            if (list.isEmpty()) {
                ACTIVE.remove(manager);
            }
        }
    }

    @Override
    public boolean insertItemsIntoInventory(Collection<ItemStack> inputs, Action action) {
        if (device.storage() != network || !device.node().isActive()) {
            return false;
        }
        var stacks = inputs.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
        if (action == Action.SIMULATE) {
            return buffers.canAccept(at, network, reference, stacks);
        }
        // RS has already removed these inputs after a successful simulation.
        if (!buffers.accept(at, network, reference, stacks)) {
            buffers.recover(at, network, stacks);
        }
        return true;
    }

    @Override
    public boolean hasConnectedInventory() {
        return device.storage() == network && device.node().isActive();
    }

    @Override
    public IItemHandler getConnectedInventory() {
        return null;
    }

    @Override
    public IFluidHandler getConnectedFluidInventory() {
        return null;
    }

    @Override
    public BlockEntity getConnectedBlockEntity() {
        return device.node().getLevel().getBlockEntity(getPosition());
    }

    @Override
    public BlockEntity getFacingBlockEntity() {
        return getConnectedBlockEntity();
    }

    @Override
    public Direction getDirection() {
        return Direction.UP;
    }

    @Override
    public List<ICraftingPattern> getPatterns() {
        return List.of(pattern);
    }

    @Override
    public IItemHandlerModifiable getPatternInventory() {
        // No editable physical pattern slots.
        return null;
    }

    @Override
    public Component getName() {
        return Component.translatable("folkways.vocation.folkways_core.network_service");
    }

    @Override
    public BlockPos getPosition() {
        return device.node().getPos();
    }

    @Override
    public ICraftingPatternContainer getRootContainer() {
        return this;
    }

    @Override
    public UUID getUuid() {
        return id;
    }

    @Override
    public void unlock() {
        // There is no redstone lock. Capacity is tested by the service queue on each simulation.
    }
}
