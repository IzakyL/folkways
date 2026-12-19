package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.card.api.notice.CustomData;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

import static org.junit.Assert.*;

public class WorkTest {
    @Test
    public void movingDoesNotChangeTheIdentityOfAnEntityOrSeat() {
        UUID vehicle = UUID.randomUUID();
        WorldPos before = new WorldPos(new Realm.Frame(UUID.randomUUID()), BlockPos.ZERO);
        WorldPos after = before.above();

        assertEquals(new WorkSite.AtEntity(vehicle, before), new WorkSite.AtEntity(vehicle, after));
        var first = new WorkSite.AtSeat(vehicle, 0, before);
        var moved = new WorkSite.AtSeat(vehicle, 0, after);
        assertEquals(first, moved);
        assertEquals(first.hashCode(), moved.hashCode());
        assertNotEquals(first, new WorkSite.AtSeat(vehicle, 1, after));
        assertNotEquals(new WorkSite.AtBlock(before), new WorkSite.AtBlock(after));
    }

    @Test
    public void workCardRetainsCustomGoodsThroughSaveAndPacket() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:diamond_pickaxe");
        tag.putByte("Count", (byte) 1);
        CompoundTag custom = new CompoundTag();
        custom.putInt("Damage", 27);
        tag.put("tag", custom);
        var pick = new Sentence.Token.Ware(ResourceLocation.tryParse("minecraft:diamond_pickaxe"), 1,
            Optional.of(CustomData.of(tag)));
        custom.putInt("Damage", 99);
        assertEquals(27, pick.appearance().orElseThrow().copyTag().getCompound("tag").getInt("Damage"));

        var job = Sentence.of(pick, Sentence.YIELDS, Sentence.ware(ResourceLocation.tryParse("minecraft:stone"), 8));
        assertEquals(job, Sentence.load(job.save()));

        List<Line> lines = List.of(new Line.Told(job), new Line.Bar(17, 10));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Line.encodeAll(buffer, lines, 2);
            assertEquals(lines, Line.decodeAll(buffer, 2));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
    }
}
