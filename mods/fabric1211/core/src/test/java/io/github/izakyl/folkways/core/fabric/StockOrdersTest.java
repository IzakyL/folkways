package io.github.izakyl.folkways.core.fabric;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

public class StockOrdersTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void roundTripRetainsComponentTargetsAndEmptyRegistrations() {
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var orders = new StockOrders();
        var depot = new BlockPos(-30, -31, 12);
        var empty = depot.east();
        var target = new ItemStack(Items.APPLE, 5);
        target.set(DataComponents.CUSTOM_NAME, Component.literal("Orchard"));
        assertTrue(orders.found(BlockPos.ZERO));
        var book = new CompoundTag();
        book.putUUID("founder", UUID.randomUUID());
        book.putLongArray("recruitedBeds", new long[] {depot.north().asLong()});
        orders.readBookData(book);
        assertTrue(orders.register(depot));
        assertTrue(orders.register(empty));
        assertTrue(orders.stock(depot, target));

        var loaded = StockOrders.read(orders.save(new CompoundTag(), registries), registries);
        assertEquals(BlockPos.ZERO, loaded.center());
        var saved = new CompoundTag();
        loaded.writeBookData(saved);
        assertEquals(book.getUUID("founder"), saved.getUUID("founder"));
        assertArrayEquals(book.getLongArray("recruitedBeds"), saved.getLongArray("recruitedBeds"));
        assertTrue(ItemStack.matches(target, loaded.target(depot)));
        assertTrue(loaded.target(empty).isEmpty());
        assertNull(loaded.target(depot.west()));
    }
}
