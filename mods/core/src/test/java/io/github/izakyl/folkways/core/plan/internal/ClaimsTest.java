package io.github.izakyl.folkways.core.plan.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public class ClaimsTest {

    @Test
    public void releasingOneOwnerKeepsOtherBookingsOnTheSameLink() {
        Claims claims = new Claims();
        Resource.Transport link = new Resource.Transport(ResourceLocation.tryParse("folkways:rail"),
            ResourceLocation.tryParse("folkways:wagon"));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        claims.take(new Claim(link, first, 3));
        claims.take(new Claim(link, second, 4));
        assertEquals(7, claims.taken(link));
        claims.release(first);
        assertEquals(4, claims.taken(link));
        assertEquals(0, claims.count(first));
        assertEquals(1, claims.count(second));
        claims.release(second);
        assertTrue(claims.totals().isEmpty());
    }
}
