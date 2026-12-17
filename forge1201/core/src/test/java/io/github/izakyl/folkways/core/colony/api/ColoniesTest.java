package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.Test;

import static org.junit.Assert.*;

public class ColoniesTest {
    @Test
    public void territoriesNeverShareAStorageSite() {
        Colony first = new ColonyData().works();
        UUID owner = UUID.randomUUID();
        Colonies.settle(first, "minecraft:overworld", owner, BlockPos.ZERO);
        assertEquals(owner, first.owner());
        assertFalse(Colonies.available(List.of(first), new BlockPos(128, 0, 0)));
        assertTrue(Colonies.available(List.of(first), new BlockPos(129, 0, 0)));
        assertTrue(Colonies.inRange(first.center(), new BlockPos(64, 0, 0)));
        assertFalse(Colonies.inRange(first.center(), new BlockPos(65, 0, 0)));
        assertFalse(Colonies.inRange(first.center(), new BlockPos(-65, 0, 0)));
    }
}
