package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.testing.Proxies;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class FishingPerkGameTests {
    @SubscribeEvent public static void register(RegisterGameTestsEvent event) { event.register(FishingPerkGameTests.class); }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aDryFisheryFindsNewWaterWithoutChangingItsMarks(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos mark = helper.absolutePos(new BlockPos(2, 10, 2));
        for (BlockPos cell : BlockPos.betweenClosed(mark.offset(-5, -5, -5), mark.offset(5, 6, 5))) {
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
        }
        level.setBlock(mark, Blocks.STONE.defaultBlockState(), 2);
        UUID id = UUID.randomUUID();
        var zone = Proxies.of(io.github.izakyl.folkways.core.front.api.ZoneView.class,
            (proxy, method, args) -> switch (method.getName()) {
                case "id" -> id;
                case "delegation" -> FishingContent.FISHERY;
                case "cells" -> java.util.Set.of(mark);
                default -> throw new AssertionError(method.getName());
            });
        var view = Proxies.of(io.github.izakyl.folkways.core.colony.api.ColonyView.class,
            (proxy, method, args) -> level);
        var front = Proxies.of(io.github.izakyl.folkways.core.front.api.FrontView.class,
            (proxy, method, args) -> List.of(zone));
        Fisheries fisheries = new Fisheries();
        try {
            helper.assertTrue(fisheries.waters(front, List.of(view)).isEmpty(), "dry fishing spot is inactive");
            BlockPos water = mark.above().east();
            level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
            helper.assertValueEqual(fisheries.waters(front, List.of(view)).get(id).water(),
                WorldPos.of(level, water), "new water invalidates negative geometry");
            level.setBlock(water, Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(fisheries.waters(front, List.of(view)).isEmpty(), "draining invalidates the spot");

            BlockPos feet = mark.above();
            for (BlockPos cell : BlockPos.betweenClosed(feet.east(), feet.east(2).south())) {
                level.setBlock(cell, Blocks.WATER.defaultBlockState(), 2);
            }
            helper.assertValueEqual(fisheries.waters(front, List.of(view)).get(id).water(),
                WorldPos.of(level, water), "a 2x2 pool still offers the nearest cast");

            for (BlockPos cell : BlockPos.betweenClosed(feet.east(3), feet.east(4).south())) {
                level.setBlock(cell, Blocks.WATER.defaultBlockState(), 2);
            }
            Spot spot = fisheries.waters(front, List.of(view)).get(id);
            helper.assertValueEqual(spot.water(), WorldPos.of(level, water),
                "a long but narrow pool still offers the nearest cast");
            helper.assertValueEqual(fisheries.waters(front, List.of(view)).get(id).water(),
                spot.water(), "the target is stable between refreshes");
            var node = new CastNode(UUID.randomUUID(), spot, () -> { }, new PastDay());
            helper.assertValueEqual(node.spec().focus().orElseThrow(), spot.water().cell(),
                "the fishing gesture and facing use the selected water");

            for (BlockPos cell : BlockPos.betweenClosed(feet.east(3), feet.east(4).south())) {
                level.setBlock(cell.above(), Blocks.STONE.defaultBlockState(), 2);
            }
            helper.assertValueEqual(fisheries.waters(front, List.of(view)).get(id).water(),
                WorldPos.of(level, water), "covered distant water falls back to an exposed surface");

            for (BlockPos cell : BlockPos.betweenClosed(feet.east(3), feet.east(4).south())) {
                level.setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2);
            }
            for (BlockPos cell : BlockPos.betweenClosed(feet.east(2).above(), feet.east(2).south().above())) {
                level.setBlock(cell, Blocks.STONE.defaultBlockState(), 2);
            }
            helper.assertValueEqual(fisheries.waters(front, List.of(view)).get(id).water(),
                WorldPos.of(level, water), "an intervening wall prevents a distant cast");
        } finally {
            fisheries.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void fisheryOffersOnlyDryShoreStances(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos shore = helper.absolutePos(new BlockPos(2, 10, 2));
        for (BlockPos cell : BlockPos.betweenClosed(shore.offset(-5, -5, -5), shore.offset(6, 6, 5))) {
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
        }
        Set<BlockPos> marks = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(shore, shore.east(4).south())) {
            level.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 2);
            marks.add(cell.immutable());
        }
        for (BlockPos cell : BlockPos.betweenClosed(shore.east(), shore.east(5).south())) {
            level.setBlock(cell, Blocks.WATER.defaultBlockState(), 2);
        }
        UUID id = UUID.randomUUID();
        var zone = Proxies.of(io.github.izakyl.folkways.core.front.api.ZoneView.class,
            (proxy, method, args) -> switch (method.getName()) {
                case "id" -> id;
                case "delegation" -> FishingContent.FISHERY;
                case "cells" -> marks;
                default -> throw new AssertionError(method.getName());
            });
        var view = Proxies.of(io.github.izakyl.folkways.core.colony.api.ColonyView.class,
            (proxy, method, args) -> level);
        var front = Proxies.of(io.github.izakyl.folkways.core.front.api.FrontView.class,
            (proxy, method, args) -> List.of(zone));
        Fisheries fisheries = new Fisheries();
        try {
            Spot spot = fisheries.waters(front, List.of(view)).get(id);
            helper.assertTrue(spot != null, "a mixed shore and water zone still offers a fishing spot");
            helper.assertTrue(spot.stances().cells().stream().allMatch(stance ->
                level.getFluidState(stance.cell()).isEmpty()
                    && level.getFluidState(stance.cell().above()).isEmpty()), "all fishing stances are dry");
            helper.assertTrue(spot.stances().cells().stream().anyMatch(stance ->
                stance.cell().equals(shore) || stance.cell().equals(shore.south())), "fishers can cast from the shore");

            level.setBlock(shore.above(), Blocks.WATER.defaultBlockState(), 2);
            level.setBlock(shore.south().above(), Blocks.WATER.defaultBlockState(), 2);
            helper.assertTrue(fisheries.waters(front, List.of(view)).isEmpty(),
                "water at head height invalidates the remaining shore stances");
        } finally {
            fisheries.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void fisheryCastsIntoOpenWaterFromTheBank(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos shore = helper.absolutePos(new BlockPos(2, 10, 2));
        for (BlockPos cell : BlockPos.betweenClosed(shore.offset(-5, -5, -5), shore.offset(8, 6, 5))) {
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
        }
        Set<BlockPos> marks = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(shore.west(2).north(2), shore.south(2))) {
            level.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 2);
            marks.add(cell.immutable());
        }
        for (BlockPos cell : BlockPos.betweenClosed(shore.east().north(2), shore.east(5).south(2))) {
            level.setBlock(cell, Blocks.WATER.defaultBlockState(), 2);
        }
        UUID id = UUID.randomUUID();
        var zone = Proxies.of(io.github.izakyl.folkways.core.front.api.ZoneView.class,
            (proxy, method, args) -> switch (method.getName()) {
                case "id" -> id;
                case "delegation" -> FishingContent.FISHERY;
                case "cells" -> marks;
                default -> throw new AssertionError(method.getName());
            });
        var view = Proxies.of(io.github.izakyl.folkways.core.colony.api.ColonyView.class,
            (proxy, method, args) -> level);
        var front = Proxies.of(io.github.izakyl.folkways.core.front.api.FrontView.class,
            (proxy, method, args) -> List.of(zone));
        Fisheries fisheries = new Fisheries();
        try {
            Spot spot = fisheries.waters(front, List.of(view)).get(id);
            helper.assertValueEqual(spot.water().cell(), shore.east(3),
                "the wide pool offers water three blocks from every bank");
            helper.assertTrue(spot.stances().cells().stream().anyMatch(stance -> stance.cell().equals(shore)),
                "a fisher stands adjacent to the water edge");
            helper.assertTrue(spot.stances().cells().stream().allMatch(stance -> stance.cell().getX() == shore.getX()),
                "the planner cannot choose an inland footing instead");

            // This bank cell lies beyond the reach of every marked footing, but within the openness check.
            level.setBlock(shore.east(5), Blocks.STONE.defaultBlockState(), 2);
            Spot changed = fisheries.waters(front, List.of(view)).get(id);
            helper.assertTrue(!changed.water().equals(spot.water()), "a distant shoreline change invalidates geometry");
            BlockPos water = changed.water().cell();
            for (BlockPos cell : BlockPos.betweenClosed(water.north().west(), water.south().east())) {
                helper.assertTrue(level.getFluidState(cell).is(net.minecraft.tags.FluidTags.WATER),
                    "fallback water remains at least two blocks from every bank");
            }
        } finally {
            fisheries.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void schoolsAndDiscoveriesAreIncludedInTheActualCatch(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(at, Blocks.WATER.defaultBlockState(), 3);
        var body = PersonBody.RESIDENT.get().create(level);
        var effects = Effects.of(List.of(
            new Effects.Part("school", Modifier.add(FishingContent.EXTRA_FISH, 1)),
            new Effects.Part("size", Modifier.add(FishingContent.SCHOOL_SIZE, 2)),
            new Effects.Part("treasure", Modifier.add(FishingContent.TREASURE_CHANCE, 1))));
        Worker worker = Proxies.of(Worker.class, (proxy, method, args) -> switch (method.getName()) {
            case "body" -> body.mob();
            case "held" -> new ItemStack(Items.FISHING_ROD);
            case "effects" -> effects;
            default -> throw new AssertionError(method.getName());
        });
        var node = new CastNode(UUID.randomUUID(), new Spot(WorldPos.of(level, at), Stances.WHEREVER, 20),
            () -> { }, new PastDay());
        boolean fishFound = false;
        for (int i = 0; i < 32 && !fishFound; i++) {
            Outcome result = node.commit(level, worker);
            helper.assertTrue(result instanceof Outcome.Done, "catch succeeds");
            var made = ((Outcome.Done) result).made();
            helper.assertTrue(made.size() >= 2, "guaranteed discovery supplies extra local loot");
            for (ItemStack stack : made) {
                if (WaterLoot.fish(stack)) {
                    helper.assertValueEqual(stack.getCount(), 3, "school adds two fish to the original catch");
                    fishFound = true;
                }
            }
        }
        helper.assertTrue(fishFound, "ordinary fishing produces fish within repeated catches");
        helper.succeed();
    }
}
