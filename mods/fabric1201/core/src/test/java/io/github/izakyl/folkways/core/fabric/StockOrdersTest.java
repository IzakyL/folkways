package io.github.izakyl.folkways.core.fabric;

import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public final class StockOrdersTest {
    @BeforeClass
    public static void loadItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void restartKeepsExactTargetAndRegisteredStores() {
        StockOrders orders = new StockOrders();
        BlockPos source = BlockPos.ZERO;
        BlockPos destination = new BlockPos(64, 0, 0);
        assertFalse(orders.register(source));
        assertTrue(orders.found(source));
        var book = new CompoundTag();
        book.putUUID("founder", UUID.randomUUID());
        book.putLongArray("recruitedBeds", new long[]{new BlockPos(1, 0, -3).asLong()});
        book.putLongArray("workshops", new long[]{new BlockPos(3, 0, -1).asLong()});
        orders.readBookData(book);
        assertFalse(orders.found(destination));
        assertFalse(orders.register(destination.east()));
        assertTrue(orders.register(source));
        assertTrue(orders.register(destination));
        assertFalse(orders.register(destination));
        ItemStack apple = new ItemStack(Items.APPLE, 4);
        apple.getOrCreateTag().putInt("lot", 7);
        assertTrue(orders.stock(destination, apple));
        apple.shrink(1);
        StockOrders restored = StockOrders.load(orders.save(new CompoundTag()));
        assertEquals(source, restored.center());
        var restoredBook = new CompoundTag();
        restored.writeBookData(restoredBook);
        assertEquals(book, restoredBook);
        assertTrue(restored.target(source).isEmpty());
        assertEquals(4, restored.target(destination).getCount());
        assertEquals(7, restored.target(destination).getTag().getInt("lot"));
        assertFalse(restored.isDirty());
        assertTrue(restored.unregister(destination));
        assertTrue(restored.isDirty());
        assertFalse(restored.stock(destination, apple));
    }
}
