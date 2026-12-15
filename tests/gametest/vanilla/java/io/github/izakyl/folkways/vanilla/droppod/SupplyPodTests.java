package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class SupplyPodTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SupplyPodTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void landingRestocksNearbyCrewAndKeepsSurplus(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var landing = helper.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(landing.below(), Blocks.STONE.defaultBlockState());
        var archer = resident(helper, colony, landing.east(2));
        archer.pack().setItem(0, new ItemStack(Items.BOW));
        archer.pack().setItem(1, new ItemStack(Items.ARROW, 3));
        var guard = resident(helper, colony, landing.west());
        var far = resident(helper, colony, landing.east(10));

        var start = landing.above(2);
        var pod = DropPodEntity.createDocked(level, start, PodBlock.Kind.SUPPLY, "");
        Cleanup.on(helper, pod::discard);
        pod.owner(colony.id());
        pod.supplies().setItem(0, new ItemStack(Items.ARROW, 16));
        pod.supplies().setItem(1, new ItemStack(Items.BREAD, 64));
        pod.supplies().setItem(2, new ItemStack(Items.IRON_INGOT, 4));
        pod.launch(Vec3.atBottomCenterOf(start), new Vec3(0, -3, 0), WorldPos.of(level, start));
        pod.tick();
        helper.assertTrue(pod.landed() && pod.crate(colony.id()).orElseThrow() == pod.supplies(),
            "the landed pod exposes its cargo");
        helper.assertTrue(archer.pack().count(Items.ARROW) == 8 && guard.pack().count(Items.ARROW) == 0
            && pod.supplies().countItem(Items.ARROW) == 11, "only the archer's five missing arrows move");
        int meals = archer.pack().count(Items.BREAD) + guard.pack().count(Items.BREAD);
        helper.assertTrue(archer.pack().count(Items.BREAD) > 0 && guard.pack().count(Items.BREAD) > 0
            && far.pack().count(Items.BREAD) == 0 && pod.supplies().countItem(Items.BREAD) == 64 - meals,
            "only nearby residents receive rations from the pod");
        archer.pack().removeItem(1, 1);
        pod.tick();
        helper.assertTrue(pod.supplies().countItem(Items.IRON_INGOT) == 4
            && pod.supplies().countItem(Items.ARROW) == 11, "leftovers remain available without repeated transfers");
        helper.succeed();
    }

    private static ResidentEntity resident(GameTestHelper helper, Colony colony, BlockPos pos) {
        var level = helper.getLevel();
        var body = PersonBody.RESIDENT.get().create(level);
        body.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        level.addFreshEntity(body);
        Cleanup.on(helper, body::discard);
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        return body;
    }
}
