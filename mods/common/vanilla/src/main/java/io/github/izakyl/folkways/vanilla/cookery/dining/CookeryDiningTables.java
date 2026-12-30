package io.github.izakyl.folkways.vanilla.cookery.dining;

import com.github.ysbbbbbb.kaleidoscopecookery.block.decoration.ChairBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.decoration.TableBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.TableBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.entity.SitEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.vanilla.VanillaHooks;
import io.github.izakyl.folkways.vanilla.cookery.CookeryDining;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes;
import io.github.izakyl.folkways.vanilla.person.living.DiningDrinks;
import io.github.izakyl.folkways.vanilla.person.living.DiningTables;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Uses native placed dishes and the four display slots, keeping native rendering/save data. */
public final class CookeryDiningTables {
    private static boolean registered;
    private CookeryDiningTables() { }
    public static synchronized void register() {
        if (registered) { return; }
        ResourceLocation id = PlatformIds.of("folkways_vanilla", "cookery_dining");
        DiningTables.register(id, new DiningTables.Table() {
            private final long interest = Interests.register("cookery_dining_table",
                state -> state.getBlock() instanceof TableBlock);
            public boolean stable() { return true; }
            public int dependencyRadius() { return 0; }
            public long interests() { return interest; }
            public Optional<BlockState> sample() {
                return Optional.of(CookeryRecipes.value(ModBlocks.TABLE_OAK).defaultBlockState());
            }
            public boolean preferredSample() { return true; }
            public boolean matches(ServerLevel level, BlockPos at) {
                return matches(level, at, level.getBlockState(at));
            }
            public boolean matches(ServerLevel level, BlockPos at, BlockState state) {
                return state.getBlock() instanceof TableBlock;
            }
            public boolean placeFood(ServerLevel level, BlockPos at, ItemStack actual, Direction facing) {
                return CookeryDining.placeOnTable(level, at.above(), actual, facing);
            }
            public Container inventory(ServerLevel level, BlockPos at) {
                return level.getBlockEntity(at) instanceof TableBlockEntity table ? new TableStore(table) : null;
            }
        });
        DiningTables.registerSeat(id, new DiningTables.Seat() {
            private final long interest = Interests.register(
                "cookery_dining_chair", state -> state.getBlock() instanceof ChairBlock);
            public int dependencyRadius() { return 0; }
            public long interests() { return interest; }
            public boolean matches(ServerLevel level, BlockPos at) { return level.getBlockState(at).getBlock() instanceof ChairBlock; }
            public boolean available(ServerLevel level, BlockPos at, Mob diner) {
                return level.getEntitiesOfClass(SitEntity.class, new AABB(at)).stream()
                    .allMatch(seat -> seat.getPassengers().stream().allMatch(passenger -> passenger == diner));
            }
            public boolean sit(ServerLevel level, BlockPos at, Mob body) {
                if (!matches(level, at) || body.isPassenger() || !available(level, at, body)) { return false; }
                var existing = level.getEntitiesOfClass(SitEntity.class, new AABB(at));
                boolean created = existing.isEmpty();
                SitEntity seat = created ? new SitEntity(level, at, 0.5125) : existing.get(0);
                seat.setYRot(level.getBlockState(at).getValue(ChairBlock.FACING).toYRot());
                if (created && !level.addFreshEntity(seat)) { return false; }
                if (!body.startRiding(seat, true)) { if (created) { seat.discard(); } return false; }
                return true;
            }
        });
        registered = true;
    }
    private static final class TableStore implements Container {
        private final TableBlockEntity table;
        TableStore(TableBlockEntity table) { this.table = table; }
        public int getContainerSize() { return TableSlots.size(table); }
        public boolean isEmpty() {
            for (int slot = 0; slot < getContainerSize(); slot++) { if (!getItem(slot).isEmpty()) { return false; } }
            return true;
        }
        public int getMaxStackSize() { return 1; }
        public int getMaxStackSize(ItemStack stack) { return displayable(stack) ? 1 : 0; }
        public ItemStack getItem(int slot) { return TableSlots.get(table, slot); }
        public ItemStack removeItem(int slot, int count) {
            ItemStack taken = TableSlots.remove(table, slot, count);
            if (!taken.isEmpty()) { setChanged(); }
            return taken;
        }
        public ItemStack removeItemNoUpdate(int slot) { return removeItem(slot, Integer.MAX_VALUE); }
        public void setItem(int slot, ItemStack stack) {
            if (!stack.isEmpty() && (stack.getCount() > 1 || !displayable(stack))) {
                throw new IllegalArgumentException("dining table display accepts one food or registered drink per slot");
            }
            TableSlots.set(table, slot, stack);
            setChanged();
        }
        public boolean canPlaceItem(int slot, ItemStack stack) { return displayable(stack); }
        private static boolean displayable(ItemStack stack) { return !stack.isEmpty()
            && (VanillaHooks.food(stack, null) != null || DiningDrinks.accepts(stack)); }
        public void setChanged() {
            // The native inventory mutation has already settled. A failing notification must not make
            // Commit refund a delivered portion or let an eating action replay its removed food.
            table.setChanged();
            try { table.refresh(); }
            catch (RuntimeException | LinkageError broken) {
                org.slf4j.LoggerFactory.getLogger("folkways-dining")
                    .warn("dining table refresh failed after its inventory settled at {}", table.getBlockPos(), broken);
            }
        }
        public boolean stillValid(Player player) { return Container.stillValidBlockEntity(table, player); }
        public void clearContent() {
            for (int slot = 0; slot < getContainerSize(); slot++) { TableSlots.set(table, slot, ItemStack.EMPTY); }
            setChanged();
        }
    }
}
