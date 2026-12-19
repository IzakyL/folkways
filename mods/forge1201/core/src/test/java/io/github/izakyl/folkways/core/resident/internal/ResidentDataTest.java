package io.github.izakyl.folkways.core.resident.internal;

import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.vocation.internal.VocationRegistry;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.Test;

import static org.junit.Assert.*;

public class ResidentDataTest {
    private static final ResourceLocation TRADE = new ResourceLocation("test", "work");

    @Test
    public void doingPreservesBothKindsOfProgressAndWares() {
        var wares = new Doing.Wares(List.of(new Doing.Ware(TRADE, 9)), List.of());
        var span = Doing.over(TRADE, 10, 30).with(wares);
        var ground = Doing.along(TRADE, 1.5F).about(Optional.of("test.key"));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            span.encode(buffer);
            ground.encode(buffer);
            assertEquals(span, Doing.decode(buffer));
            assertEquals(ground, Doing.decode(buffer));
            assertFalse(buffer.isReadable());
            assertEquals(0.5F, span.fraction(20).orElseThrow(), 0);
            assertEquals(1.0F, ground.fraction(20).orElseThrow(), 0);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void workSettingsAndPartialExperienceSurviveReload() {
        var kind = new ResourceLocation("test", "resident");
        VocationRegistry.install();
        Ledger.open();
        try {
            Vocations.register(VocationSpec.of(TRADE));
        } finally {
            Ledger.close();
        }
        Participations.register(kind, Stake.vocation(TRADE), Participation.OPTIONAL);
        var work = Vocations.required(TRADE);
        var licences = new ResidentLicences(kind);
        var trade = licences.trade(work).orElseThrow();
        licences.setKeenness(trade, Keenness.FIRST);
        licences.allow(trade, false);
        var loaded = new ResidentLicences(kind);
        loaded.deserializeNBT(RegistryAccess.EMPTY, licences.serializeNBT(RegistryAccess.EMPTY));
        assertTrue(loaded.of(work).isEmpty());
        loaded.allow(trade, true);
        assertEquals(Keenness.FIRST, loaded.of(work).orElseThrow().keenness());

        var random = RandomSource.create(10L);
        var perks = new BodyPerks();
        perks.worked(TRADE, 39, random);
        var restored = new BodyPerks();
        restored.load(perks.save());
        assertEquals(1, restored.xp(TRADE));
        restored.worked(TRADE, 1, random);
        assertEquals(2, restored.xp(TRADE));
    }
}
