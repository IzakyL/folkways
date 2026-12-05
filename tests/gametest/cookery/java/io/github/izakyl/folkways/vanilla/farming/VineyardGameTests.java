package io.github.izakyl.folkways.vanilla.farming;

import com.github.ysbbbbbb.kaleidoscopetavern.block.plant.GrapeCropBlock;
import com.github.ysbbbbbb.kaleidoscopetavern.block.plant.GrapevineTrellisBlock;
import com.github.ysbbbbbb.kaleidoscopetavern.block.plant.ITrellis;
import com.github.ysbbbbbb.kaleidoscopetavern.block.properties.TrellisType;
import com.github.ysbbbbbb.kaleidoscopetavern.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopetavern.init.ModItems;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.runtime.HoldingFixture;
import io.github.izakyl.folkways.core.testing.Proxies;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class VineyardGameTests {

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void harvestStaysOnTheGround(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos ground = helper.absolutePos(new BlockPos(5, 1, 5));
        Set<BlockPos> plot = new LinkedHashSet<>();
        for (BlockPos at : BlockPos.betweenClosed(ground.offset(-5, 0, -4), ground.offset(3, 0, 3))) {
            level.setBlockAndUpdate(at, Blocks.DIRT.defaultBlockState());
        }
        var vine = ModBlocks.GRAPEVINE_TRELLIS.get().defaultBlockState();
        var roof = vine.setValue(ITrellis.TYPE, TrellisType.CROSS_UP_DOWN);
        for (BlockPos at : BlockPos.betweenClosed(ground.offset(-1, 0, -1), ground.offset(1, 0, 1))) {
            plot.add(at.immutable());
            level.setBlockAndUpdate(at.above(5), roof);
        }
        BlockPos post = ground.offset(-1, 0, -1);
        for (int up = 1; up <= 4; up++) {
            level.setBlockAndUpdate(post.above(up), vine.setValue(ITrellis.TYPE, TrellisType.SINGLE));
        }
        BlockPos fruit = ground.above(4);
        level.setBlockAndUpdate(fruit.above(), level.getBlockState(fruit.above()).setValue(GrapevineTrellisBlock.AGE, 3));
        level.setBlockAndUpdate(fruit, ModBlocks.GRAPE_CROP.get().defaultBlockState().setValue(GrapeCropBlock.AGE, 5));
        helper.assertFalse(Footing.withFeetAt(level, post.above()), "the living post is not a resident ladder");
        helper.assertFalse(Footing.withFeetAt(level, fruit.above()), "the resident cannot stand inside the fruit-bearing roof");
        helper.assertFalse(Footing.withFeetAt(level, fruit.above(2)), "the roof offers no standing position");

        Crop crop = Crop.of(level, ground, ResourceLocation.fromNamespaceAndPath("kaleidoscope_tavern", "grapevine_trellis")).orElseThrow();
        UUID zoneId = UUID.randomUUID();
        ZoneView zone = Proxies.of(ZoneView.class, (proxy, method, args) -> switch (method.getName()) {
            case "id" -> zoneId;
            case "cells" -> plot;
            default -> throw new AssertionError(method.getName());
        });
        Field field = new Field(crop, Tillage.Clearing.ALL, WorldPos.of(level, ground), () -> { }, new PastDay());
        helper.assertValueEqual(field.scan(level, zone, crop, 1).ripe(), 1, "the hanging ripe grapes are surveyed from below");
        field.settle(1);
        List<Grown> goals = new ArrayList<>();
        field.chores().forEach(chores -> chores.goals(level, goals));
        var node = goals.stream().flatMap(goal -> goal.nodes().stream()).filter(HarvestNode.class::isInstance).findFirst().orElseThrow();
        Set<BlockPos> stances = node.spec().stances().cells().stream().map(at -> at.block(level)).collect(Collectors.toSet());
        helper.assertTrue(!stances.isEmpty() && stances.stream().allMatch(at -> at.getY() == ground.getY() + 1),
            "every harvest stance is at ground level");

        var actor = PersonBody.RESIDENT.get().create(level);
        actor.setPos(Vec3.atBottomCenterOf(ground.offset(-5, 1, 0)));
        actor.setInvulnerable(true);
        level.addFreshEntity(actor);
        var holding = new HoldingFixture(level, node, TestWorker.of(actor));
        helper.onEachTick(() -> {
            helper.assertTrue(Math.abs(actor.getY() - (ground.getY() + 1)) < 0.1,
                "the harvester stays on the ground throughout its approach and work");
            var state = level.getBlockState(actor.blockPosition());
            helper.assertTrue(!state.is(ModBlocks.GRAPEVINE_TRELLIS.get()) && !state.is(ModBlocks.TRELLIS.get())
                && !state.is(ModBlocks.GRAPE_CROP.get()), "the harvester never enters a vine or bunch");
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(actor.onGround(), "resident is on the ground"))
            .thenExecute(() -> {
                var canopyPath = actor.getNavigation().createPath(Set.of(fruit.above(2)), 0);
                helper.assertTrue(canopyPath == null || !canopyPath.canReach(), "the canopy is not a walking destination");
                var path = actor.getNavigation().createPath(stances, 0);
                helper.assertTrue(path != null && path.canReach(), "resident can approach the ripe fruit");
                for (int i = 0; i < path.getNodeCount(); i++) {
                    helper.assertValueEqual(path.getNode(i).y, ground.getY() + 1, "the route never climbs the trellis");
                }
                helper.assertTrue(actor.getNavigation().moveTo(path, 1.0), "resident starts walking");
            })
            .thenWaitUntil(() -> helper.assertTrue(actor.getNavigation().isDone() && stances.contains(actor.blockPosition()),
                "resident arrives at a harvest stance"))
            .thenExecute(() -> helper.assertTrue(node.planned(level).isEmpty(), "harvest is planned"))
            .thenWaitUntil(() -> {
                holding.tick();
                var settled = holding.settled();
                helper.assertTrue(settled.isPresent(), "wait for the harvest to settle");
                helper.assertTrue(settled.get() instanceof Outcome.Done done
                    && done.made().stream().anyMatch(stack -> stack.is(ModItems.GRAPE.get())), "actual grapes are harvested");
            })
            .thenExecute(() -> {
                helper.assertTrue(level.getBlockState(fruit).isAir(), "the ripe bunch is removed");
                helper.assertTrue(level.getBlockState(fruit.above()).is(ModBlocks.GRAPEVINE_TRELLIS.get()), "the vine remains intact");
                field.close();
                actor.discard();
            }).thenSucceed();
    }
}
