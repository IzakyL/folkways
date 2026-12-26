package io.github.izakyl.folkways.core.plan.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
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
        Claim a = new Claim(link, first, 3);
        Claim b = new Claim(link, second, 4);
        claims.take(a);
        claims.take(b);
        var snapshot = claims.snapshot();
        assertEquals(7, claims.taken(link));
        claims.release(first);
        assertEquals(4, claims.taken(link));
        assertEquals(0, claims.count(first));
        assertEquals(1, claims.count(second));
        assertEquals(Map.of(link, 4L), claims.totals());
        assertEquals(List.of(a), snapshot.get(first));
        claims.drop(b);
        claims.drop(b);
        assertEquals(4, claims.revision());
        assertTrue(claims.totals().isEmpty());
    }
}
