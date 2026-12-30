package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.Test;

import static org.junit.Assert.*;

public class SettlementsTest {
    @Test
    public void territoriesNeverShareAStorageSite() {
        var first = new ForgeSites(new ColonyData().works());
        UUID owner = UUID.randomUUID();
        Settlements.settle(first.colony(), "minecraft:overworld", owner, BlockPos.ZERO);
        assertEquals(owner, first.owner());
        assertFalse(Settlements.available(List.of(first), new BlockPos(128, 0, 0)));
        assertTrue(Settlements.available(List.of(first), new BlockPos(129, 0, 0)));
        assertTrue(Settlements.inRange(first.center(), new BlockPos(64, 0, 0)));
        assertFalse(Settlements.inRange(first.center(), new BlockPos(65, 0, 0)));
        assertFalse(Settlements.inRange(first.center(), new BlockPos(-65, 0, 0)));
    }
}
