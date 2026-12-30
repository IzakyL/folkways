package io.github.izakyl.folkways.core.inventory.internal;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Founding;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoreUnloadGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(StoreUnloadGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void aColonysStoresLetTheirChunkUnload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(new ChunkPos(helper.absolutePos(BlockPos.ZERO)).x, 100_000);
        BlockPos barrel = chunk.getBlockAt(4, 100, 4);
        BlockPos chest = chunk.getBlockAt(8, 100, 8);
        Colony colony = Founding.found(level.getServer(), "Far store", Optional.empty());
        Cleanup.on(helper, () -> {
            level.setChunkForced(chunk.x, chunk.z, false);
            colony.raze();
        });
        level.setChunkForced(chunk.x, chunk.z, true);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> level.isPositionEntityTicking(barrel), "the forced chunk"))
            .thenExecute(() -> {
                level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
                var half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
                level.setBlock(chest, half.setValue(ChestBlock.TYPE, ChestType.LEFT), 2);
                level.setBlock(chest.east(), half.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2);
                for (BlockPos store : List.of(barrel, chest)) {
                    helper.assertTrue(colony.hold(ColonyStores.ID,
                        new Claimed.Block(WorldPos.of(level, store))).isPresent(), "the colony takes the store");
                }
            })
            .thenIdle(60)
            .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
            .thenWaitUntil(AsyncWait.until(helper, () -> !level.isLoaded(barrel), "the chunk to unload"))
            .thenExecute(() -> helper.assertValueEqual(
                colony.claims().stream().filter(claim -> claim.owner().equals(ColonyStores.ID)).count(), 2L,
                "stores still held while unloaded"))
            .thenSucceed();
    }
}
