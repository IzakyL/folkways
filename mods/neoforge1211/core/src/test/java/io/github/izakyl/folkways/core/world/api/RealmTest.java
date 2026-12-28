package io.github.izakyl.folkways.core.world.api;

import static org.junit.Assert.assertEquals;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.level.Level;
import org.junit.Test;

public final class RealmTest {
    @Test
    public void keysNameBothShipsAndDimensions() {
        var ship = new Realm.Frame(UUID.fromString("26e75fd2-1641-432f-8b10-8506dd0e4bdb"));
        assertEquals("frame:26e75fd2-1641-432f-8b10-8506dd0e4bdb", ship.key());
        assertEquals(Optional.of(ship), Realm.ofKey(ship.key()));
        assertEquals(Optional.of(Realm.of(Level.OVERWORLD)), Realm.ofKey("minecraft:overworld"));
        assertEquals(Optional.empty(), Realm.ofKey("frame:not-a-uuid"));
    }
}
