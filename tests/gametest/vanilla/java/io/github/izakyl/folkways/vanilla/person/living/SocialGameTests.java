package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class SocialGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SocialGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void memoriesAreAsymmetricAndPersist(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var living = new LivingPresence(colony);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        try {
            for (int i = 0; i < 4; i++) {
                Relationships.interact(living, level, a, b, Relationships.Interaction.CHITCHAT);
            }
            helper.assertValueEqual(Relationships.read(living, level, a, b).opinion(), 20, "friend threshold");
            helper.assertValueEqual(Relationships.read(living, level, a, b).label(), "friend", "derived friend");
            Relationships.interact(living, level, a, b, Relationships.Interaction.SLIGHT);
            helper.assertValueEqual(Relationships.read(living, level, a, b).opinion(), 12, "initiator opinion");
            helper.assertValueEqual(Relationships.read(living, level, b, a).opinion(), 0, "recipient opinion");
            Mood restored = new Mood();
            restored.load(io.github.izakyl.folkways.core.base.persist.Reader.of(living.mood(a).save()));
            helper.assertValueEqual(restored.about(b, level.getGameTime()).size(), 5, "saved about");
            helper.assertTrue(restored.about(b, level.getGameTime() + 13L * Mood.DAY).isEmpty(), "expires");
            helper.assertValueEqual(List.of(Relationships.Interaction.values()),
                List.of(Relationships.Interaction.CHITCHAT, Relationships.Interaction.DEEP_TALK,
                    Relationships.Interaction.SLIGHT), "only three interactions");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void onlyAnActualDeathIsMourned(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var living = colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
        var dying = PersonBody.RESIDENT.get().create(level);
        var peer = PersonBody.RESIDENT.get().create(level);
        Cleanup.on(helper, () -> {
            dying.discard();
            peer.discard();
            colony.raze();
        });
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        for (var person : List.of(dying, peer)) {
            person.setNoAi(true);
            person.moveTo(at.getX() + (person == peer ? 1.5 : .5), at.getY(), at.getZ() + .5);
            level.addFreshEntity(person);
            colony.hold(PersonContent.ID, Claimed.Entity.of(person)).orElseThrow();
            person.joinColony(colony.id());
        }
        peer.family(dying.id(), ResidentEntity.Family.SIBLING);
        boolean[] cancelled = {true};
        Consumer<LivingDeathEvent> rescue = event -> {
            if (event.getEntity() == dying && cancelled[0]) {
                event.setCanceled(true);
                dying.setHealth(1);
            }
        };
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, rescue);
        Cleanup.on(helper, () -> NeoForge.EVENT_BUS.unregister(rescue));
        dying.kill();
        helper.assertTrue(dying.isAlive() && living.mood(peer.id()).since(Mood.Kind.SAW_DIE) < 0,
            "a cancelled death leaves nobody mourning");
        cancelled[0] = false;
        dying.invulnerableTime = 0;
        dying.kill();
        helper.assertTrue(dying.isDeadOrDying() && living.mood(peer.id()).since(Mood.Kind.SAW_DIE) == level.getGameTime()
            && living.mood(peer.id()).about(dying.id(), level.getGameTime()).stream()
                .filter(memory -> memory.kind() == Mood.Kind.SAW_DIE).count() == 1, "the death itself is remembered once");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void familyAndFriendWorkParts(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var living = new LivingPresence(colony);
        var a = PersonBody.RESIDENT.get().create(level);
        var b = PersonBody.RESIDENT.get().create(level);
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        a.moveTo(at.getX(), at.getY(), at.getZ());
        b.moveTo(at.getX() + 1, at.getY(), at.getZ());
        level.addFreshEntity(a);
        level.addFreshEntity(b);
        a.joinColony(colony.id());
        b.joinColony(colony.id());
        try {
            var interaction = Relationships.choose(living, level, a, b);
            Relationships.interact(living, level, a.id(), b.id(), interaction);
            helper.assertTrue(!living.mood(a.id()).about(b.id(), level.getGameTime()).isEmpty()
                && !living.mood(b.id()).about(a.id(), level.getGameTime()).isEmpty(), "server interaction is bilateral");
            a.family(b.id(), ResidentEntity.Family.SIBLING);
            for (int i = 0; i < 4; i++) {
                Relationships.interact(living, level, a.id(), b.id(), Relationships.Interaction.DEEP_TALK);
            }
            var copy = PersonBody.RESIDENT.get().create(level);
            copy.load(a.saveWithoutId(new CompoundTag()));
            helper.assertValueEqual(copy.family().get(b.id()), ResidentEntity.Family.SIBLING, "family survives save");
            var trade = Vocations.required(Vocations.HAULING);
            var work = NodeSpec.of(UUID.randomUUID(), LivingContent.ID, WorkSite.at(level, at), Stances.at(level, at),
                Workload.Once.of(40)).vocation(trade).done();
            var identity = new io.github.izakyl.folkways.core.resident.api.Body.WorkIdentity(trade.id(), work.doing(), work.facility());
            a.activeWork(Optional.of(identity));
            b.activeWork(Optional.of(identity));
            helper.assertTrue(Relationships.parts(living, level, a).stream()
                .anyMatch(part -> part.source().equals("social/friend")), "friend work part");
            helper.assertTrue(io.github.izakyl.folkways.core.effect.Effects.of(Relationships.parts(living, level, a))
                .value(Stats.WORK_SPEED, trade.id()) == 1.03, "friend factor");
        } finally {
            a.discard();
            b.discard();
            colony.raze();
        }
        helper.succeed();
    }
}
