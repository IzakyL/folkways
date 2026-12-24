package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.testing.DayClock;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ConversationGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ConversationGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void conversationsDoNotInterruptWorkAndRespectAvailability(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var living = new LivingPresence(colony);
        var conversations = new Conversations(colony, living);
        var clock = DayClock.of(colony, true);
        long day = level.getDayTime();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        ResidentEntity first = PersonBody.RESIDENT.get().create(level);
        ResidentEntity second = PersonBody.RESIDENT.get().create(level);
        for (ResidentEntity person : java.util.List.of(first, second)) {
            person.setNoAi(true);
            person.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            level.addFreshEntity(person);
            colony.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            person.joinColony(colony.id());
        }
        var events = new ArrayList<Residents.Chat>();
        Consumer<Residents.Chat> listener = chat -> {
            if (chat.colony().id().equals(colony.id())) { events.add(chat); }
        };
        Residents.listen(listener);
        try {
            // Chatting is an overlay: it is allowed even in a work slot, while work continues.
            level.setDayTime(6000);
            first.setDoing(Doing.open(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "harvesting")));
            var work = first.doing();
            var idle = second.doing();
            var view = colony.view(level);
            long seed = 0;
            while (RandomSource.create(seed).nextDouble() >= 0.0075 * first.traitWeight("chat")) { seed++; }
            second.moveTo(first.getX() + 7, first.getY(), first.getZ());
            level.random.setSeed(seed);
            conversations.check(view, first);
            helper.assertTrue(events.isEmpty(), "a resident beyond six blocks cannot join");

            second.moveTo(first.getX() + 2, first.getY(), first.getZ());
            second.startSleeping(second.blockPosition());
            level.random.setSeed(seed);
            conversations.check(view, first);
            helper.assertTrue(events.isEmpty(), "a sleeping resident cannot join");
            second.stopSleeping();
            second.moveTo(first.getX() + 2, first.getY(), first.getZ());

            double beforeFirst = living.mood(first.id()).leisure;
            double beforeSecond = living.mood(second.id()).leisure;
            level.random.setSeed(seed);
            conversations.check(view, first);
            helper.assertValueEqual(events.size(), 1, "conversation announced");
            helper.assertValueEqual(events.getFirst().expires(), level.getGameTime() + 400, "conversation duration");
            helper.assertTrue(!living.mood(first.id()).about(second.id(), level.getGameTime()).isEmpty()
                && !living.mood(second.id()).about(first.id(), level.getGameTime()).isEmpty(), "bilateral relationship memory");
            helper.assertTrue(living.mood(first.id()).leisure > beforeFirst
                && living.mood(second.id()).leisure > beforeSecond, "both recover recreation immediately");
            helper.assertValueEqual(first.doing(), work, "work continues");
            helper.assertValueEqual(second.doing(), idle, "idle resident stays idle");

            level.random.setSeed(seed);
            conversations.check(view, first);
            conversations.check(view, second);
            helper.assertValueEqual(events.size(), 1, "cooldown prevents another conversation");
        } finally {
            Residents.unlisten(listener);
            level.setDayTime(day);
            clock.close();
            first.discard();
            second.discard();
            colony.raze();
        }
        helper.succeed();
    }
}
