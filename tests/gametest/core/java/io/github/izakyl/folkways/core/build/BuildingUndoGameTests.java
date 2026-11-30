package io.github.izakyl.folkways.core.build;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingUndoGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BuildingUndoGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void undo(GameTestHelper helper) {
        exercise(helper, "undo");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void manualChange(GameTestHelper helper) {
        exercise(helper, "manual");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void rerun(GameTestHelper helper) {
        exercise(helper, "rerun");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void legacyRerun(GameTestHelper helper) {
        exercise(helper, "legacy");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void registerAll(GameTestHelper helper) {
        exercise(helper, "register");
    }

    private static void exercise(GameTestHelper helper, String action) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        try {
            var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
            level.setBlockAndUpdate(anchor, bed.setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(anchor.east(), bed.setValue(BedBlock.PART, BedPart.HEAD));
            level.setBlockAndUpdate(anchor.south(), Blocks.CHEST.defaultBlockState());
            boolean library = action.equals("register");
            var record = Buildings.completed(colony, new Building(UUID.randomUUID(),
                "blueprint:folkways_core:blueprint/" + (library ? "post_register_all" : "post_undo"),
                new CompoundTag(), "Workshop", WorldPos.of(level, anchor), Direction.NORTH,
                List.of(anchor, anchor.east(), anchor.south()), Marks.EMPTY, level.getGameTime()));
            helper.assertValueEqual(record.problems(), List.of(), "script problems");
            helper.assertValueEqual(record.ledger().size(), 2, "two writes");
            boolean rerun = action.equals("rerun") || action.equals("legacy");
            if (action.equals("legacy")) {
                var old = record.save();
                old.remove("script");
                Buildings.replace(colony, Building.load(io.github.izakyl.folkways.core.base.persist.Reader.of(old))
                    .orElseThrow());
                helper.assertTrue(Buildings.all(colony).getFirst().script().isEmpty(), "legacy record has no snapshot");
            }
            var registry = StateRegistry.STATES;
            var context = new StateContext(colony, new Actor.Building(record.id()), Scope.COLONY);
            var bedEntry = record.ledger().stream().filter(entry -> entry.path().startsWith("blocks/"))
                .findFirst().orElseThrow();
            if (library) {
                helper.assertTrue(record.ledger().stream().allMatch(entry -> entry.path().startsWith("blocks/")),
                    "both blocks registered");
            } else {
                var facility = record.ledger().stream().filter(entry -> entry.path().startsWith("facilities/"))
                    .findFirst().orElseThrow();
                if (action.equals("manual")) {
                    var operation = registry.operation(context, bedEntry.path(), JsonNull.INSTANCE);
                    registry.operations().prepare(context, operation.name(), operation.arguments()).apply().get().join();
                }
                String path = "buildings/" + record.id();
                JsonObject request = new JsonObject();
                request.addProperty("do", rerun ? "rerun" : "undo");
                var operation = registry.operation(context, path + "/actions/test", request);
                var result = registry.operations().prepare(context, operation.name(), operation.arguments())
                    .apply().get().join().data();
                helper.assertValueEqual(result.getAsJsonArray("failed").size(), 0, "undo failures");
                var skipped = result.getAsJsonArray("skipped");
                helper.assertValueEqual(skipped.size(), action.equals("manual") ? 1 : 0, "undo skips");
                if (action.equals("manual")) {
                    helper.assertValueEqual(skipped.get(0).getAsString(), bedEntry.path(), "skipped bed");
                }
                var current = Buildings.all(colony).getFirst();
                helper.assertValueEqual(current.ledger().size(), rerun ? 2 : 0, "ledger");
                helper.assertValueEqual(current.problems(), List.of(), "problems");
                helper.assertValueEqual(registry.snapshot(context, false).get(bedEntry.path()).isJsonNull(),
                    !rerun, "bed registration");
                helper.assertTrue(colony.claim(UUID.fromString(facility.path().substring("facilities/".length())))
                    .isEmpty(), "original facility removed");
                if (rerun) {
                    var fresh = current.ledger().stream().filter(entry -> entry.path().startsWith("facilities/"))
                        .findFirst().orElseThrow();
                    var oldValue = facility.after().getAsJsonObject().deepCopy();
                    var newValue = fresh.after().getAsJsonObject().deepCopy();
                    oldValue.remove("id");
                    newValue.remove("id");
                    helper.assertValueEqual(newValue, oldValue, "facility state restored");
                }
                var deletion = registry.operation(context, path, JsonNull.INSTANCE);
                registry.operations().prepare(context, deletion.name(), deletion.arguments()).apply().get().join();
                helper.assertTrue(Buildings.all(colony).isEmpty(), "building record removed");
                helper.assertTrue(level.getBlockState(anchor).is(Blocks.RED_BED), "bed remains built");
            }
            helper.succeed();
        } finally {
            colony.raze();
        }
    }
}
