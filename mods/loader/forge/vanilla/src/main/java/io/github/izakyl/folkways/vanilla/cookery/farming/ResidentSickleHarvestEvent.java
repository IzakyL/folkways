package io.github.izakyl.folkways.vanilla.cookery.farming;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/** The resident counterpart to Cookery's PlayerEvent; it never impersonates a player. */
@Cancelable
public final class ResidentSickleHarvestEvent extends Event {
    private final LivingEntity resident;
    private final ItemStack sickle;
    private final BlockPos pos;
    private final BlockState state;
    private boolean costDurability;

    public ResidentSickleHarvestEvent(LivingEntity resident, ItemStack sickle, BlockPos pos, BlockState state) {
        this.resident = resident;
        this.sickle = sickle;
        this.pos = pos.immutable();
        this.state = state;
    }

    public LivingEntity getEntity() { return resident; }
    public ItemStack getSickle() { return sickle; }
    public BlockPos getHarvestPos() { return pos; }
    public BlockState getHarvestState() { return state; }
    public boolean isCostDurability() { return costDurability; }
    public void setCostDurability(boolean costDurability) { this.costDurability = costDurability; }

    boolean post() {
        return MinecraftForge.EVENT_BUS.post(this);
    }
}
