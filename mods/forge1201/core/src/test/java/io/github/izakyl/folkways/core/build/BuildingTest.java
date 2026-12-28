package io.github.izakyl.folkways.core.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.Test;

public final class BuildingTest {
    @Test
    public void roundTrip() {
        CompoundTag settings = new CompoundTag();
        settings.putInt("width", 2);
        BlockPos anchor = new BlockPos(12, 64, -7);
        Building building = new Building(UUID.randomUUID(), "folkways_core:test", settings, "Workshop",
            new WorldPos(new io.github.izakyl.folkways.core.world.api.Realm.Frame(UUID.randomUUID()), anchor), Direction.WEST, List.of(anchor, anchor.east()),
            new Marks(Map.of("label:floor", List.of(anchor))), 12345L,
            List.of(new Building.Entry("blocks/minecraft:overworld/12,64,-7", JsonNull.INSTANCE,
                new JsonPrimitive("bed"))), List.of("outside building"), Optional.empty());
        assertEquals(2, building.save().getLongArray("cells").length);
        assertEquals(building, Building.load(Reader.of(building.save())).orElseThrow());
        var snapshotted = building.withScript(new BuildingScriptSnapshot("def on_built(b): pass",
            Map.of(new ResourceLocation("local:library"), "#".repeat(70_000)), true));
        assertEquals(snapshotted, Building.load(Reader.of(snapshotted.save())).orElseThrow());
    }

    @Test
    public void oldOrdersDoNotEnableMaintenance() {
        var order = BlueprintBuildOrder.create(UUID.randomUUID(), "Workshop",
            new WorldPos(new io.github.izakyl.folkways.core.world.api.Realm.Frame(UUID.randomUUID()), BlockPos.ZERO), Optional.empty(), "", 0);
        var saved = order.save(null);
        assertTrue(BlueprintBuildOrder.load(Reader.of(saved), null).orElseThrow().autoDamageControl());
        saved.remove("autoDamageControl");
        assertFalse(BlueprintBuildOrder.load(Reader.of(saved), null).orElseThrow().autoDamageControl());
        assertFalse(BlueprintBuildOrder.load(Reader.of(order.maintaining(false).save(null)), null)
            .orElseThrow().autoDamageControl());
    }

    @Test
    public void undoRetainsFailedEntriesInOriginalOrder() {
        var first = new Building.Entry("first", JsonNull.INSTANCE, new JsonPrimitive("registered"));
        var second = new Building.Entry("second", JsonNull.INSTANCE, new JsonPrimitive("registered"));
        var restored = new Building.Entry("restored", JsonNull.INSTANCE, new JsonPrimitive("registered"));
        var result = Buildings.restore(List.of(first, restored, second), path -> first.after(), entry -> {
            if (!entry.equals(restored)) {
                throw new IllegalStateException("temporarily unavailable");
            }
        });
        assertEquals(List.of(first, second), result.remaining());
        assertEquals(2, result.failed().size());
    }

    @Test
    public void undoSkipsManualChange() {
        var bed = new Building.Entry("bed", JsonNull.INSTANCE, new JsonPrimitive("registered"));
        var zone = new Building.Entry("zone", JsonNull.INSTANCE, new JsonPrimitive("created"));
        var restored = new java.util.ArrayList<String>();
        var result = Buildings.restore(List.of(bed, zone),
            path -> path.equals("bed") ? JsonNull.INSTANCE : zone.after(),
            entry -> restored.add(entry.path()));
        assertEquals(List.of("bed"), result.skipped());
        assertEquals(List.of("zone"), restored);
        assertEquals(List.of(), result.failed());
    }
}
