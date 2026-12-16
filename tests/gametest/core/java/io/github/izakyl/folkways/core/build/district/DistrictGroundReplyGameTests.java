package io.github.izakyl.folkways.core.build.district;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DistrictGroundReplyGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictGroundReplyGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unloadedColumnsAreNotReportedAsRead(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos loaded = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos unloaded = loaded.offset(100_000, 0, 100_000);
        helper.assertTrue(!level.hasChunkAt(unloaded), "the distant column is not loaded");
        JsonObject body = new JsonObject();
        body.addProperty("cells", loaded.getX() + "," + loaded.getZ() + ";" + unloaded.getX() + "," + unloaded.getZ());
        try {
            var reply = DistrictDesk.ground(level, colony, body);
            var read = reply.getAsJsonArray("loaded");
            helper.assertValueEqual(read.size(), 2, "only one column was read");
            helper.assertValueEqual(read.get(0).getAsInt(), loaded.getX(), "loaded x");
            helper.assertValueEqual(read.get(1).getAsInt(), loaded.getZ(), "loaded z");
            helper.assertTrue(!level.hasChunkAt(unloaded), "the query does not load the unknown column");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
