package io.github.izakyl.folkways.core.build;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateDraft;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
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
public final class StatePathsGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(StatePathsGameTests.class);
    }

    private static StateDraft draft(StateContext context) {
        return new StateDraft(StateRegistry.STATES, StateRegistry.STATES.snapshot(context, false));
    }

    private static void write(StateContext context, String path, JsonElement value) {
        var draft = draft(context);
        draft.write(path, value.isJsonNull(), () -> value, steps -> { }, () -> { });
        for (var change : draft.changes()) {
            var operation = StateRegistry.STATES.operation(context, change.path(), change.after());
            StateRegistry.STATES.operations().prepare(context, operation.name(), operation.arguments())
                    .apply().get().join();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void blockPathRegistersBed(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos foot = helper.absolutePos(new BlockPos(2, 2, 2));
        var context = StateContext.forExtension(colony, ResourceLocation.parse("example:settlement"),
            WorldPos.of(level, foot), Scope.COLONY);
        level.setBlockAndUpdate(foot.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(foot.east().below(), Blocks.STONE.defaultBlockState());
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
        level.setBlockAndUpdate(foot.east(), bed.setValue(BedBlock.PART, BedPart.HEAD));
        String path = "blocks/" + level.dimension().location() + "/" + foot.getX() + "," + foot.getY()
                + "," + foot.getZ();
        try {
            var value = JsonParser.parseString("{\"as\":\"bed\"}");
            var restricted = StateContext.forExtension(colony, ResourceLocation.parse("example:settlement"),
                WorldPos.of(level, foot), affected -> false);
            helper.assertTrue(restricted.playerActor().isEmpty(), "an extension has no player");
            try {
                write(restricted, path, value);
                helper.fail("a denied scope cannot claim the bed");
            } catch (OperationRegistry.Refused denied) {
                helper.assertValueEqual(denied.code, "out_of_scope", "extension scope checked");
            }
            write(context, path, value);
            helper.assertValueEqual(draft(context).read(path, steps -> { }).value(), value, "registered bed");
            write(context, path, JsonNull.INSTANCE);
            helper.assertTrue(draft(context).read(path, steps -> { }).value().isJsonNull(), "released bed");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void buildingNamePathPersists(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var id = UUID.randomUUID();
        var anchor = helper.absolutePos(new BlockPos(2, 1, 2));
        var context = new StateContext(colony, new Actor.Building(id), Scope.COLONY);
        Buildings.completed(colony, new Building(id, "test", new CompoundTag(), "Old",
                WorldPos.of(level, anchor), Direction.NORTH, List.of(anchor), Marks.EMPTY, 1));
        try {
            String path = "buildings/" + id;
            helper.assertTrue(draft(context).list("buildings", false, List.of(), steps -> { }).contains(id.toString()),
                    "building listed");
            write(context, path + "/name", new JsonPrimitive("New"));
            var snapshot = draft(context);
            helper.assertValueEqual(snapshot.read(path + "/name", steps -> { }).value(), new JsonPrimitive("New"),
                    "name persisted");
            helper.assertValueEqual(snapshot.read(path, steps -> { }).value().getAsJsonObject().get("name"),
                    new JsonPrimitive("New"), "summary updated");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
