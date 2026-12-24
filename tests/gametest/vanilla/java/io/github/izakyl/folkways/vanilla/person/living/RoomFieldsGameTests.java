package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.front.engine.net.RoomsPacket;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class RoomFieldsGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(RoomFieldsGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void furnishAndMix(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos bed = shell(level, origin);
        BlockPos door = origin.offset(2, 0, 0);
        HousingRooms rooms = new HousingRooms();
        helper.runAfterDelay(5, () -> {
            var first = scan(rooms, level, bed);
            helper.assertValueEqual(first.completeness(), 2, "lighting alone");
            helper.assertValueEqual(first.comfort(), 0, "plain room");
            BlockPos chest = origin.offset(4, 0, 4);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            BlockWatch.flush(level.getServer());
            var second = scan(rooms, level, bed);
            helper.assertValueEqual(second.completeness(), 4, "storage and lighting");
            helper.assertValueEqual(second.spaciousness(), 4, "ample space");
            helper.assertValueEqual(second.grade(), HousingRooms.Grade.MODEST, "comfort caps grade: " + second);
            var title = (TranslatableContents) second.title().getContents();
            helper.assertValueEqual(title.getKey(), "folkways.housing.title", "room title");
            helper.assertValueEqual(((TranslatableContents) ((Component) title.getArgs()[1]).getContents()).getKey(),
                "folkways.housing.use.sleep", "bedroom name");
            helper.assertValueEqual(second.scores().getSiblings().getFirst(),
                Component.translatable("folkways.housing.cap"), "lowest-score cap");
            var suggestion = (TranslatableContents) second.advice().getContents();
            helper.assertValueEqual(suggestion.getKey(), "folkways.housing.reason.comfort", "one improvement");
            helper.assertTrue(suggestion.getArgs()[0] instanceof Component, "decoration name");
            helper.assertTrue((Integer) suggestion.getArgs()[1] > second.comfort(), "projected comfort");
            BlockPos carpet = origin.offset(2, 0, 2);
            double outside = Fields.value(level, Fields.COMFORT, door.north());
            level.setBlockAndUpdate(carpet, Blocks.RED_CARPET.defaultBlockState());
            BlockWatch.flush(level.getServer());
            var decorated = scan(rooms, level, bed);
            helper.assertTrue(decorated.comfort() > 0, "carpet raises comfort");
            helper.assertTrue(Fields.value(level, Fields.COMFORT, door.north()) == outside, "carpet stays inside");
            BlockPos table = origin.offset(3, 0, 3);
            level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            BlockWatch.flush(level.getServer());
            var mixed = scan(rooms, level, bed);
            helper.assertValueEqual(mixed.grade(), HousingRooms.Grade.MODEST, "mixed use caps at one");
            helper.assertValueEqual(mixed.mixedBlock(), table, "the offending workstation is recorded");
            var removal = (TranslatableContents) mixed.advice().getContents();
            helper.assertValueEqual(removal.getKey(), "folkways.housing.reason.mixed", "mixed-use suggestion");
            helper.assertValueEqual(removal.getArgs()[0], Blocks.CRAFTING_TABLE.getName(), "offender named, not coordinates");
            rooms.clear();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void workshopEffects(GameTestHelper helper) throws ReflectiveOperationException {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos anchor = shell(level, origin);
        level.setBlockAndUpdate(anchor.south(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(anchor, Blocks.CRAFTING_TABLE.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(4, 0, 4), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(2, 0, 2), Blocks.RED_CARPET.defaultBlockState());
        var colony = Colonies.mint(level.getServer());
        var living = colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
        var field = LivingPresence.class.getDeclaredField("rooms");
        field.setAccessible(true);
        var rooms = (HousingRooms) field.get(living);
        helper.runAfterDelay(5, () -> {
            try {
                var room = scan(rooms, level, anchor);
                helper.assertValueEqual(room.grade(), HousingRooms.Grade.FINE, "grade three workshop: " + room);
                var title = (TranslatableContents) room.title().getContents();
                helper.assertValueEqual(((TranslatableContents) ((Component) title.getArgs()[1]).getContents()).getKey(),
                    "folkways.housing.use.work", "workshop name");
                var effects = living.effects(UUID.randomUUID(), level, origin.offset(3, 0, 2));
                helper.assertTrue(Math.abs(effects.value(Stats.WORK_SPEED, net.minecraft.resources.ResourceLocation.parse("folkways_vanilla:crafting"))
                    - 1.06) < 0.001, "workplace multiplier");
                helper.assertValueEqual(effects.value(Stats.WORK_SPEED), 1.0, "no unscoped workshop bonus");
                helper.assertValueEqual(effects.value(Stats.WORK_SPEED,
                    net.minecraft.resources.ResourceLocation.parse("folkways_vanilla:herding")), 1.0, "other vocation");
                helper.succeed();
            } finally {
                colony.raze();
            }
        });
    }

    // The Rooms lens: rooms in view are surveyed without being asked for first, and reach the client whole.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void lookSurveysRoomsInView(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos bed = shell(level, origin);
        var colony = Colonies.mint(level.getServer());
        helper.runAfterDelay(5, () -> {
            try {
                var rooms = HousingRooms.of(colony.id()).orElseThrow();
                helper.assertTrue(rooms.look(level, origin, 16).isEmpty(), "nothing surveyed before the view looks");
                for (int i = 0; i < 40; i++) {
                    rooms.tick();
                }
                var seen = rooms.look(level, origin, 16);
                helper.assertValueEqual(seen.size(), 1, "the unheld bed's room is surveyed for the view");
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                RoomsPacket.STREAM_CODEC.encode(buffer, RoomsPacket.of(seen));
                var room = RoomsPacket.STREAM_CODEC.decode(buffer).rooms().getFirst();
                helper.assertValueEqual(room.anchor(), bed, "anchored at the bed");
                helper.assertValueEqual(room.uses(), List.of("sleep"), "a bedroom");
                helper.assertValueEqual(room.cells().length, 16, "every floor cell");
                helper.assertValueEqual(room.door(), Optional.of(origin.offset(2, 0, 0)), "its door");
                helper.assertValueEqual(room.tier(), seen.getFirst().room().grade().tier, "its grade");
                helper.assertValueEqual(room.title(), seen.getFirst().room().title(), "its title as a component");
                helper.assertTrue(rooms.look(level, origin.offset(200, 0, 0), 16).isEmpty(), "nothing far off");
                helper.succeed();
            } finally {
                colony.raze();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void attackSafetyDecays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        long now = level.getGameTime();
        Fields.event(level, "patrol-test", new Fields.Source(Fields.SAFETY, at, 4, 8, now, now + 48000, false));
        helper.assertValueEqual(Fields.value(level, Fields.SAFETY, at), 4.0, "patrol makes the area safe");
        Fields.attack(level, "attacked-test", at);
        helper.assertValueEqual(Fields.value(level, Fields.SAFETY, at), 0.0, "attack reduces safety");
        Fields.event(level, "attacked-test", new Fields.Source(Fields.SAFETY, at, -4, 8, now - 24000, now, true));
        helper.assertValueEqual(Fields.value(level, Fields.SAFETY, at), 4.0, "attack expires after a day");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ordinaryFencesAndSlabsDoNotMakeADiningRoom(GameTestHelper helper) {
        var level = helper.getLevel();
        var anchor = shell(level, helper.absolutePos(new BlockPos(2, 2, 2)));
        level.setBlockAndUpdate(anchor.south(), Blocks.AIR.defaultBlockState());
        for (var block : List.of(Blocks.OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.OAK_SLAB, Blocks.SPRUCE_SLAB)) {
            level.setBlockAndUpdate(anchor, block.defaultBlockState());
            helper.assertFalse(DiningTables.table(level, anchor), block + " is not a dining table");
        }
        HousingRooms rooms = new HousingRooms();
        helper.runAfterDelay(5, () -> {
            scan(rooms, level, anchor);
            helper.assertValueEqual(rooms.tierAt(level, anchor, "dining"), 0, "a slab does not furnish a dining room");
            rooms.clear();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void outsideDoorFloorInvalidates(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 2, 2));
        var bed = shell(level, origin);
        var rooms = new HousingRooms();
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(scan(rooms, level, bed).entrance(), "initial entrance");
                level.setBlockAndUpdate(origin.offset(2, -1, -1), Blocks.AIR.defaultBlockState());
                BlockWatch.flush(level.getServer());
                helper.assertValueEqual(rooms.get(level, bed).grade(), HousingRooms.Grade.PENDING,
                    "outside footing invalidated room");
                helper.assertTrue(!scan(rooms, level, bed).entrance(), "outside step is missing");
                helper.succeed();
            } finally {
                rooms.clear();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void viewFindsNewAnchorWithoutWaiting(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 2, 2));
        var rooms = new HousingRooms();
        helper.runAfterDelay(5, () -> {
            try {
                rooms.look(level, origin.offset(100, 0, 0), 8);
                rooms.look(level, origin, 8);
                BlockPos bed = shell(level, origin);
                BlockWatch.flush(level.getServer());
                rooms.look(level, origin, 8);
                for (int i = 0; i < 40; i++) {
                    rooms.tick();
                }
                helper.assertTrue(rooms.get(level, bed).grade().tier >= 0,
                    "newly discovered anchor at the changed focus");
                helper.succeed();
            } finally {
                rooms.clear();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void surveyRestartsWhenAlreadyReadRoofChanges(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos bed = shell(level, origin);
        var rooms = new HousingRooms();
        helper.runAfterDelay(5, () -> {
            try {
                rooms.request(level, bed);
                rooms.tick();
                helper.assertValueEqual(rooms.get(level, bed).grade(), HousingRooms.Grade.PENDING,
                    "the flood still has work to do");
                level.setBlockAndUpdate(bed.above(3), Blocks.AIR.defaultBlockState());
                BlockWatch.flush(level.getServer());
                for (int i = 0; i < 40; i++) {
                    rooms.tick();
                }
                helper.assertValueEqual(rooms.get(level, bed).problem(), "roof", "the old roof read is discarded");
                helper.succeed();
            } finally {
                rooms.clear();
            }
        });
    }

    private static BlockPos shell(ServerLevel level, BlockPos origin) {
        for (int x = 0; x <= 5; x++) {
            for (int z = 0; z <= 5; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(origin.offset(x, 3, z), Blocks.GLOWSTONE.defaultBlockState());
                for (int y = 0; y < 3; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), x == 0 || x == 5 || z == 0 || z == 5
                        ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        BlockPos bed = origin.offset(1, 0, 1);
        level.setBlockAndUpdate(bed, Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(bed.south(), Blocks.WHITE_BED.defaultBlockState()
            .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
        BlockPos door = origin.offset(2, 0, 0);
        level.setBlockAndUpdate(door.north().below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState());
        level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        return bed;
    }

    private static HousingRooms.Room scan(HousingRooms rooms, ServerLevel level, BlockPos bed) {
        rooms.request(level, bed);
        for (int i = 0; i < 40; i++) {
            rooms.tick();
        }
        return rooms.get(level, bed);
    }
}
