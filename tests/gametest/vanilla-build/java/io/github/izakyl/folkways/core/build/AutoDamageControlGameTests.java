package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.colony.api.WorkListener;
import io.github.izakyl.folkways.core.colony.internal.ColonyWorks;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class AutoDamageControlGameTests {
    private static final ResourceLocation DAMAGE_CONTROL = ResourceLocation.parse("folkways_vanilla:damage_control");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AutoDamageControlGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void oversizedBlueprintRetainsOnlyAnOrderWarning(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        BlockPos corner = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(corner, Blocks.STONE.defaultBlockState());
        colony.hold(ResourceLocation.parse("folkways_vanilla:farm"),
            new Claimed.Area(Set.of(WorldPos.of(level, corner.below())))).orElseThrow();
        Blueprint blueprint = new Blueprint(UUID.randomUUID(), "Large drawing", List.of(
            new BlueprintBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), BlockData.EMPTY)),
            BlueprintVolume.of(65, 65, 65).orElseThrow(), level.getGameTime());
        var order = presence.file(level, blueprint, corner, "Large drawing", Optional.empty(), "").orElseThrow();
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> {
                presence.settle(level.getServer());
                return presence.orders().isEmpty();
            }, "order completes"))
            .thenExecute(() -> {
                helper.assertTrue(colony.claims(DAMAGE_CONTROL).isEmpty(), "oversized drawing has no zone");
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building -> building.id().equals(order.id())),
                    "the build itself succeeds");
                var restored = new BuildPresence(colony, level.getServer());
                var card = restored.operation(order.id()).orElseThrow();
                helper.assertTrue(card.lines(level, Map.of()).stream().anyMatch(line -> line instanceof Line.Text text
                    && text.component().getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals("folkways.page.build.damage_control_too_large")),
                    "completed order retains the translated warning after reload");
                helper.assertTrue(card.run(null, BuildPresence.OrderFacility.ACKNOWLEDGE, Map.of()).isEmpty(),
                    "the warning can be dismissed");
                helper.assertTrue(restored.operation(order.id()).isEmpty(), "the dismissed order is no longer listed");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void aRaisedBlueprintRepairsExplosionButAcceptsPlayers(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = (ColonyWorks) Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        BlockPos corner = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos wall = corner.east(4);
        BlockPos air = corner.east(2);
        for (BlockPos cell : BlockPos.betweenClosed(corner.offset(-2, -1, -2), wall.offset(2, -1, 2))) {
            level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        }
        Blueprint blueprint = new Blueprint(UUID.randomUUID(), "Two walls", List.of(
            new BlueprintBlock(BlockPos.ZERO, Blocks.WHITE_WOOL.defaultBlockState(), BlockData.EMPTY),
            new BlueprintBlock(new BlockPos(4, 0, 0), Blocks.STONE.defaultBlockState(), BlockData.EMPTY)),
            BlueprintVolume.of(5, 1, 1).orElseThrow(), level.getGameTime());
        Map<UUID, Node> repairs = new LinkedHashMap<>();
        WorkListener listener = new WorkListener() {
            public void submitted(ResourceLocation owner, Grown work) {
                if (owner.equals(DAMAGE_CONTROL)) {
                    work.nodes().forEach(node -> repairs.put(node.id(), node));
                }
            }

            public void withdrawn(ResourceLocation owner, UUID node) {
                repairs.remove(node);
                colony.withdrawnGone(level.dimension(), node);
            }

            public void offered() {
            }
        };
        colony.listen(level.dimension(), listener);
        var raised = BuildPackets.raised(level, presence, blueprint, corner, "blueprint:" + blueprint.id(),
            new CompoundTag(), Direction.NORTH, Marks.EMPTY, Optional.empty());
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "blueprint printed"))
            .thenExecute(() -> {
                helper.assertTrue(raised.join().filed(), "blueprint was raised");
                helper.assertTrue(level.getBlockState(air).isAir(), "the drawing contains unlisted interior air");
                helper.assertValueEqual(colony.claims(DAMAGE_CONTROL).size(), 1, "automatic region created");
                level.explode(null, corner.getX() + .5, corner.getY() + .5, corner.getZ() + .5, 1.5f,
                    Level.ExplosionInteraction.TNT);
                helper.assertTrue(level.getBlockState(corner).isAir(), "the explosion destroyed the corner");
                var player = helper.makeMockPlayer(GameType.SURVIVAL);
                NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, wall, level.getBlockState(wall), player));
                level.removeBlock(wall, false);
                level.setBlockAndUpdate(corner.west().below(), Blocks.STONE.defaultBlockState());
            }).thenWaitUntil(AsyncWait.until(helper, () -> repairs.values().stream().anyMatch(node ->
                node.readiness(level).isReady()), "damage control submitted repair work"))
            .thenExecute(() -> {
                var body = EntityType.PIG.create(level);
                try {
                    helper.assertValueEqual(repairs.size(), 1, "only the explosion produces repair work");
                    Node repair = repairs.values().iterator().next();
                    helper.assertValueEqual(((WorkSite.AtBlock) repair.spec().site()).pos(), WorldPos.of(level, corner),
                        "the explosion corner is the repair target");
                    body.setPos(Vec3.atBottomCenterOf(corner.west()));
                    var pack = new SimpleContainer(new ItemStack(Items.WHITE_WOOL));
                    var worker = TestWorker.of(body, new Resident(body.getUUID(), ResourceLocation.withDefaultNamespace(
                        "pig")), pack).spill(stack -> { });
                    helper.assertTrue(Commit.run(level, repair, worker) instanceof Outcome.Done, "worker repaired corner");
                    repair.ended(level, Ending.DONE);
                    colony.ended(level.dimension(), repair.id(), Ending.DONE);
                    helper.assertTrue(level.getBlockState(corner).is(Blocks.WHITE_WOOL), "explosion damage restored");
                    helper.assertTrue(level.getBlockState(wall).isAir(), "the player's wall stays gone");
                    helper.assertTrue(level.getBlockState(air).isAir(), "air is not filled in");
                } finally {
                    body.discard();
                    colony.unlisten(level.dimension(), listener);
                    colony.raze();
                }
            }).thenSucceed();
    }
}
