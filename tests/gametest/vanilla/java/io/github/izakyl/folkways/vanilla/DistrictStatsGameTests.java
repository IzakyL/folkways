package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictStats;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictStatsGameTests {

    private static final ResourceLocation BED = ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, "bed");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictStatsGameTests.class);
    }

    // A district's card counts who lives in it, the facilities in it and what was made there, from the world's facts
    // over its area alone; its figures stand until its paint changes, and then follow the new area.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2000)
    public static void figuresFollowTheFactsOverTheArea(GameTestHelper helper) {
        var fixture = new DistrictGrowthGameTests.Fixture(helper, 18, 18);
        UUID id = UUID.randomUUID();
        District first = fixture.paint(id, "residential", fixture.rect(0, 0, 8, 8), new CompoundTag(), "");
        BlockPos inside = bed(fixture, fixture.origin.offset(3, 0, 3));
        fixture.colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(fixture.level, inside))).orElseThrow();
        LivingContent.reconcileBeds(fixture.colony, fixture.level.getServer());
        BlockPos outside = bed(fixture, fixture.origin.offset(12, 0, 3));
        fixture.colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(fixture.level, outside))).orElseThrow();
        // The tally is held here: the registry only follows tallies a plugin keeps.
        PastDay made = PastDay.tally(fixture.colony, new PastDay());
        long now = fixture.level.getGameTime();
        made.record(WorldPos.of(fixture.level, fixture.origin.offset(4, 0, 4)),
            List.of(new ItemStack(Items.WHEAT, 5)), now);
        made.record(WorldPos.of(fixture.level, fixture.origin.offset(14, 0, 4)),
            List.of(new ItemStack(Items.CARROT, 3)), now);
        helper.startSequence().thenExecute(() -> {
            var stats = DistrictStats.of(fixture.colony, first, fixture.level).orElseThrow();
            helper.assertValueEqual(stats.residents(), 1, "the resident whose bed is inside lives in the district");
            helper.assertValueEqual(beds(stats), 1, "only the bed inside the area is counted");
            helper.assertTrue(stats.facilities() >= 1, "the bed is among the district's facilities");
            helper.assertValueEqual(stats.made().get(ResourceLocation.withDefaultNamespace("wheat")), 5L,
                "what was made inside is told");
            helper.assertTrue(!stats.made().containsKey(ResourceLocation.withDefaultNamespace("carrot")),
                "what was made outside is not");
            helper.assertTrue(DistrictStats.of(fixture.colony, first, fixture.level).orElseThrow() == stats,
                "unchanged figures are answered from the cache");
            District grown = fixture.paint(id, "residential", fixture.rect(8, 0, 10, 8), new CompoundTag(), "");
            var after = DistrictStats.of(fixture.colony, grown, fixture.level).orElseThrow();
            helper.assertTrue(after != stats, "painting more reads the figures again");
            helper.assertValueEqual(beds(after), 2, "the bed now inside is counted");
            helper.assertValueEqual(after.residents(), 1, "the new bed has no sleeper");
            helper.assertValueEqual(after.made().get(ResourceLocation.withDefaultNamespace("carrot")), 3L,
                "what was made on the new paint is told");
            helper.assertTrue(made.consumeChanged(), "the tally stays held until here");
        }).thenExecute(fixture::close).thenSucceed();
    }

    private static int beds(DistrictStats.Stats stats) {
        return stats.groups().stream().filter(group -> group.kind().equals(BED))
            .mapToInt(DistrictStats.Group::count).sum();
    }

    private static BlockPos bed(DistrictGrowthGameTests.Fixture fixture, BlockPos foot) {
        var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        fixture.level.setBlockAndUpdate(foot, state.setValue(BedBlock.PART, BedPart.FOOT));
        fixture.level.setBlockAndUpdate(foot.east(), state.setValue(BedBlock.PART, BedPart.HEAD));
        return foot;
    }
}
