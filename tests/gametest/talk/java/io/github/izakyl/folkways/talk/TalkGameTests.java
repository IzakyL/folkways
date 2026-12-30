package io.github.izakyl.folkways.talk;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.talk.client.TalkAiGameTests;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_talk")
@PrefixGameTestTemplate(false)
public final class TalkGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(TalkGameTests.class);
        event.register(TalkAiGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void topicsAndVariantsAreDeterministic(GameTestHelper helper) {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var snapshot = new Residents.Snapshot(id, Component.literal("A"), List.of(), 60,
            List.of(new Residents.Reason("housing", -5), new Residents.Reason("food", 5)), List.of(),
            Optional.of(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "working")));
        helper.assertTrue(Topics.choose(snapshot).equals(new Topics.Topic("food", true)), "fixed tie order");
        var fallback = new Residents.Snapshot(id, Component.literal("A"), List.of(), 60, List.of(), List.of(),
            snapshot.doing());
        helper.assertTrue(Topics.choose(fallback).key().equals("smalltalk"), "smalltalk fallback");
        var attacked = new Residents.Snapshot(id, Component.literal("A"), List.of(), 60, snapshot.reasons(),
            List.of(new Residents.Event("attacked", -12, 23999)), snapshot.doing());
        helper.assertTrue(Topics.choose(attacked).equals(new Topics.Topic("attacked", false)),
            "recent attack takes priority");
        var oldAttack = new Residents.Snapshot(id, Component.literal("A"), List.of(), 60, snapshot.reasons(),
            List.of(new Residents.Event("attacked", -12, 24000)), snapshot.doing());
        helper.assertTrue(Topics.choose(oldAttack).equals(new Topics.Topic("food", true)), "old attack expires");
        var first = new TalkPacket.Speaker(id, 17, new Topics.Topic("food", true), Optional.empty());
        var second = new TalkPacket.Speaker(UUID.randomUUID(), 23, new Topics.Topic("housing", false),
            Optional.empty());
        var packet = new TalkPacket(id, 400, first, second);
        helper.assertTrue(TalkLines.line(packet, 0).speaker().equals(first)
            && TalkLines.line(packet, 0).key().startsWith("folkways.talk.topic.food.positive."), "first topic");
        helper.assertTrue(TalkLines.line(packet, 1).speaker().equals(second)
            && TalkLines.line(packet, 1).key().startsWith("folkways.talk.reply.positive."), "reply to first");
        helper.assertTrue(TalkLines.line(packet, 2).speaker().equals(second)
            && TalkLines.line(packet, 2).key().startsWith("folkways.talk.topic.housing.negative."), "second topic");
        helper.assertTrue(TalkLines.line(packet, 3).speaker().equals(first)
            && TalkLines.line(packet, 3).key().startsWith("folkways.talk.reply.negative."), "reply to second");
        helper.assertTrue(Topics.variant(id, 2) == Topics.variant(id, 2), "stable variant");
        helper.assertTrue(Topics.variant(id, 2) >= 0 && Topics.variant(id, 2) < 3, "variant range");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void snapshotsOnlyReachMembers(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        UUID memberId = UUID.randomUUID();
        Charters.keep(colony, Charter.founded("Talk fixture", memberId));
        var member = new ServerPlayer(level.getServer(), level, new GameProfile(memberId, "member"),
            ClientInformation.createDefault());
        var visitor = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "visitor"),
            ClientInformation.createDefault());
        UUID resident = UUID.randomUUID();
        UUID partner = UUID.randomUUID();
        var relationship = new Residents.Relationship(partner, 20, "friend", "", "",
            List.of(new Residents.Reason("chitchat", 20)),
            List.of(new Residents.SocialMemory("chitchat", 5, 100)));
        var snapshot = new Residents.Snapshot(resident, Component.literal("Café"), List.of(), 42,
            List.of(new Residents.Reason("housing", -8)), List.of(new Residents.Event("attacked", -12, 24000)),
            Optional.empty(), List.of(), List.of(), Optional.empty(), Optional.empty(), 0, Optional.empty(),
            List.of(), List.of(relationship), Optional.of(ResourceLocation.parse("test:model")));
        var other = new Residents.Snapshot(partner, Component.literal("B"), List.of(), 50, List.of(), List.of(), Optional.empty());
        var topic = new ColonyTopics.Selected(ResourceLocation.parse("test:harvest"),
            new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:wheat"), 20),
            Optional.of(Component.literal("Field")), "earlier today", true);
        try {
            var left = ResourceLocation.parse("test:left/" + resident);
            var right = ResourceLocation.parse("test:right/" + partner);
            Residents.install(left, (world, owner, id) -> Optional.of(snapshot));
            Residents.install(right, (world, owner, id) -> Optional.of(other));
            var chat = new Residents.Chat(level, colony, resident, partner, level.getGameTime() + 400,
                Optional.empty(), "deep_talk", left, right);
            var invalid = new Residents.Chat(level, colony, resident, partner, chat.expires(), Optional.empty(),
                "", right, ResourceLocation.parse("test:missing"));
            helper.assertTrue(invalid.firstSnapshot().isEmpty(), "a source cannot substitute another speaker");
            helper.assertTrue(invalid.secondSnapshot().isEmpty(), "an uninstalled source has no fallback");
            for (var player : List.of(member, visitor)) {
                var original = TalkNetwork.packet(player, colony, UUID.randomUUID(), 400,
                    chat.firstSnapshot().orElseThrow(), 17, chat.secondSnapshot().orElseThrow(), 23,
                    chat.interaction(), chat.trigger(), List.of(topic));
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                TalkPacket.CODEC.encode(buffer, original);
                var decoded = TalkPacket.CODEC.decode(buffer);
                helper.assertTrue(decoded.first().entityId() == 17 && decoded.second().entityId() == 23,
                    "entity ids survive serialization");
                boolean expected = player == member;
                helper.assertValueEqual(decoded.colonyTopics(), expected ? List.of(topic) : List.of(), "topic visibility and round trip");
                helper.assertTrue(decoded.first().snapshot().isPresent() == expected, "first snapshot visibility");
                helper.assertTrue(decoded.second().snapshot().isPresent() == expected, "second snapshot visibility");
                helper.assertTrue(decoded.first().topic().equals(new Topics.Topic("housing", false)), "public topic");
                helper.assertValueEqual(decoded.interaction(), "deep_talk", "server outcome reaches client");
                helper.assertValueEqual(TalkLines.line(decoded, 0).key(), "folkways.talk.interaction.deep_talk.1",
                    "template selected by server outcome");
                if (expected) {
                    helper.assertValueEqual(decoded.first().snapshot().orElseThrow().relationships(),
                        List.of(relationship), "opinion and memories survive serialization");
                }
                helper.assertTrue(decoded.first().additionalPersona().isPresent() == expected, "persona visibility");
                if (expected) {
                    helper.assertValueEqual(decoded.first().snapshot().orElseThrow().lookId(), snapshot.lookId(), "look round trip");
                    helper.assertValueEqual(decoded.first().additionalPersona().orElseThrow().id(),
                        ResourceLocation.parse("folkways_talk:a_both"), "selected persona round trip");
                }
                buffer.clear();
                var trigger = new Residents.Reason("attacked", -12);
                var remark = TalkNetwork.packet(player, colony, UUID.randomUUID(), 100, snapshot, 17, snapshot, 17,
                    "", Optional.of(trigger));
                TalkPacket.CODEC.encode(buffer, remark);
                var decodedRemark = TalkPacket.CODEC.decode(buffer);
                helper.assertTrue(decodedRemark.monologue(), "monologue round trip");
                helper.assertValueEqual(decodedRemark.trigger().orElseThrow(), trigger, "trigger round trip");
                helper.assertTrue(decodedRemark.first().snapshot().isPresent() == expected
                    && decodedRemark.first().additionalPersona().isPresent() == expected, "remark access boundary");
                if (expected) {
                    helper.assertTrue(decodedRemark.first().snapshot().orElseThrow().relationships().isEmpty(),
                        "no self relationships");
                }
                buffer.release();
            }
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void personasMatchBySpecificityPriorityAndId(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var look = Optional.of(ResourceLocation.parse("test:model"));
        for (var name : List.of(" Café ", "Cafe\u0301", "other")) {
            var snapshot = new Residents.Snapshot(UUID.randomUUID(), Component.literal(name), List.of(), 50,
                List.of(), List.of(), Optional.empty(), List.of(), List.of(), Optional.empty(), Optional.empty(),
                0, Optional.empty(), List.of(), List.of(), look);
            String expected = name.equals("other") ? "look" : "a_both";
            helper.assertValueEqual(Personas.match(access, snapshot).orElseThrow().id(),
                ResourceLocation.parse("folkways_talk:" + expected), "specificity, priority, id and NFC");
        }
        var nameOnly = new Residents.Snapshot(UUID.randomUUID(), Component.literal("Café"), List.of(), 50,
            List.of(), List.of(), Optional.empty());
        helper.assertValueEqual(Personas.match(access, nameOnly).orElseThrow().id(),
            ResourceLocation.parse("folkways_talk:name"), "name only");
        var other = new Residents.Snapshot(UUID.randomUUID(), Component.literal("unknown"), List.of(), 50,
            List.of(), List.of(), Optional.empty());
        helper.assertTrue(Personas.match(access, other).isEmpty(), "no match");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void snapshotIncludesLedgerMemoryAndBedroom(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var person = io.github.izakyl.folkways.vanilla.person.PersonBody.RESIDENT.get().create(level);
        var at = helper.absolutePos(new net.minecraft.core.BlockPos(3, 2, 3));
        person.setNoAi(true);
        person.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(person);
        try {
            colony.hold(io.github.izakyl.folkways.vanilla.person.PersonContent.ID,
                io.github.izakyl.folkways.core.colony.api.Claimed.Entity.of(person)).orElseThrow();
            var livingType = Class.forName("io.github.izakyl.folkways.vanilla.person.living.LivingPresence");
            var livingId = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "living");
            var living = colony.service(livingId, livingType).orElseThrow();
            var assign = livingType.getDeclaredMethod("assignMood", UUID.class);
            assign.setAccessible(true);
            var mood = assign.invoke(living, person.getUUID());
            var attack = mood.getClass().getDeclaredMethod("attacked", long.class);
            attack.setAccessible(true);
            attack.invoke(mood, level.getGameTime());
            var step = mood.getClass().getDeclaredMethod("step", long.class, int.class, int.class, int.class,
                double.class, boolean.class);
            step.setAccessible(true);
            step.invoke(mood, level.getGameTime(), 20, 1000, -8, 0.0, false);
            var chat = new Residents.Chat(level, colony, person.getUUID(), person.getUUID(), level.getGameTime() + 100);
            var snapshot = chat.firstSnapshot().orElseThrow();
            helper.assertTrue(snapshot.events().stream().anyMatch(event -> event.reason().equals("attacked")
                && event.amount() == -12), "ledger memory is present");
            helper.assertTrue(snapshot.restRate().stream().anyMatch(row -> row.toString().contains(
                "folkways.effect.source.room.bedroom")), "bedroom rest source is present");
        } finally {
            person.discard();
            colony.raze();
        }
        helper.succeed();
    }

}
