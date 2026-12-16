package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public final class ShipSourceTest {
    private static final ResourceLocation HALL = ResourceLocation.parse("test:hall");
    private static final ResourceLocation DESIGN = ResourceLocation.parse("test:ship");
    private static Map<ResourceLocation, String> previous;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        previous = Patterns.sources();
        Patterns.acceptFromServer(Map.of(HALL, """
            knobs = [count("length", 2, 8, default = 3)]
            def ports(site):
                return [port("back", "walk", "south", point(0, 0, 0)),
                        port("front", "walk", "north", point(0, 0, -site.count("length")))]
            def draw(site):
                return [blocks("hall", {point(x, y, -z): "minecraft:stone" for x in range(-1, 2)
                    for y in range(3) for z in range(site.count("length") + 1)})]
            """));
    }

    @AfterClass
    public static void restore() {
        Patterns.acceptFromServer(previous);
    }

    private static ShipAssembly ship() {
        var knobs = Chosen.defaults(Patterns.find(HALL).orElseThrow().knobs()).save();
        var origin = new BlockPos(4, 1, -1);
        var a = new ShipAssembly.Room(UUID.randomUUID(), HALL, knobs, origin, Rotation.NONE);
        var b = new ShipAssembly.Room(UUID.randomUUID(), HALL, knobs, origin.north(3), Rotation.NONE);
        var join = new ShipAssembly.Join(new ShipAssembly.End(a.id(), "front"), new ShipAssembly.End(b.id(), "back"));
        return new ShipAssembly(List.of(a, b), List.of(join));
    }

    @Test
    public void attachmentFollowsEditedLengthAndKeepsRoomIdentity() {
        var ship = ship();
        String text = ShipSource.write(ship);
        assertEquals(ship, Pattern.inline(DESIGN, text).ship());
        var edited = Pattern.inline(DESIGN, text.replace("\"length\": 3", "\"length\": 5")).ship();
        assertEquals(ship.joins(), edited.joins());
        assertEquals(ship.rooms().getLast().origin().north(2), edited.rooms().getLast().origin());
    }

    @Test
    public void refusesUnanchoredAndContradictoryAttachments() {
        String source = ShipSource.write(ship());
        for (String bad : List.of(source.replace(", at = point(4, 1, -1)", ""),
                source.replace("room_2 = room(\"test:hall\",", "room_2 = room(\"test:hall\", at = point(8, 2, 4),"))) {
            Pattern pattern = Pattern.inline(DESIGN, bad);
            var result = pattern.drawOn(new Commission(new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO),
                Chosen.defaults(pattern.knobs()), 0));
            assertTrue(result.toString(), result instanceof Drawn.Refused);
        }
    }
}
