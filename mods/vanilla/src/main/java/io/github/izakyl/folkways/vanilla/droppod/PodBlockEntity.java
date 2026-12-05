package io.github.izakyl.folkways.vanilla.droppod;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The lower half keeps a seat identity or supply inventory even while Create transports its NBT. */
public final class PodBlockEntity extends BlockEntity {
    private UUID seat;
    private String cargo = "";
    private final SimpleContainer inventory = new SimpleContainer(27) {
        @Override
        public boolean stillValid(Player player) {
            return level != null && level.getBlockEntity(worldPosition) == PodBlockEntity.this
                && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64;
        }
    };

    public SimpleContainer inventory() {
        return inventory;
    }

    public boolean supplies() {
        return PodBlock.lower(getBlockState()) && getBlockState().getBlock() instanceof PodBlock pod
            && pod.kind() == PodBlock.Kind.SUPPLY;
    }

    public ItemStack supplyStack() {
        var stack = DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
        stack.set(DataComponents.CONTAINER,
            ItemContainerContents.fromItems(inventory.getItems()));
        return stack;
    }

    public void restore(ItemStack stack) {
        var contents = stack.getOrDefault(DataComponents.CONTAINER,
            ItemContainerContents.EMPTY);
        contents.copyInto(inventory.getItems());
        setChanged();
    }

    public static void writeItems(CompoundTag tag, SimpleContainer inventory,
                                  HolderLookup.Provider lookup) {
        ContainerHelper.saveAllItems(tag, inventory.getItems(), lookup);
    }

    public static void readItems(CompoundTag tag, SimpleContainer inventory,
                                 HolderLookup.Provider lookup) {
        inventory.getItems().clear();
        ContainerHelper.loadAllItems(tag, inventory.getItems(), lookup);
        inventory.setChanged();
    }

    public PodBlockEntity(BlockPos pos, BlockState state) {
        super(DropPodContent.POD_BLOCK_ENTITY.get(), pos, state);
        inventory.addListener(ignored -> setChanged());
    }

    public void bind(DropPodEntity pod) {
        seat = pod.getUUID();
        cargo = pod.cargo();
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public UUID seat() {
        return seat;
    }

    public String cargo() {
        return cargo;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (seat != null) tag.putUUID("seat", seat);
        tag.putString("cargo", cargo);
        if (supplies()) writeItems(tag, inventory, lookup);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        seat = tag.hasUUID("seat") ? tag.getUUID("seat") : null;
        cargo = tag.getString("cargo");
        if (supplies()) readItems(tag, inventory, lookup);
    }
}
