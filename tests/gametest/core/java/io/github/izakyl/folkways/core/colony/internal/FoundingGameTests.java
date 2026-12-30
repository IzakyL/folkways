package io.github.izakyl.folkways.core.colony.internal;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.upgrade.DataVersion;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Founding;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.CharterRefusal;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.runtime.ShiftScene;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FoundingGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FoundingGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aColonyFoundedForNobodyIsReloadedAndFoundedByItsFirstMember(GameTestHelper helper)
            throws ReflectiveOperationException {
        var server = helper.getLevel().getServer();
        var original = ColonyRegistry.get(server);
        Colony named = Founding.found(server, "  Landing  ", Optional.empty());
        Colony unnamed = Founding.found(server, "", Optional.empty());
        CompoundTag saved = new CompoundTag();
        var rows = new ListTag();
        for (Colony colony : List.of(named, unnamed)) {
            rows.add(original.find(colony.id()).orElseThrow().save(new CompoundTag()));
        }
        saved.put("colonies", rows);
        saved.putInt("schemaVersion", DataVersion.CURRENT);
        saved.put("razed", new ListTag());
        named.raze();
        unnamed.raze();

        var loaded = ColonyRegistry.load(saved);
        var field = server.overworld().getDataStorage().getClass().getDeclaredField("cache");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var cache = (Map<String, SavedData>) field.get(server.overworld().getDataStorage());
        cache.put("folkways_colonies", loaded);
        try {
            ColonyRuntime.opened(server);
            Colony colony = Colonies.of(server, named.id()).orElseThrow();
            Charter nobodys = Charters.of(server, colony);
            helper.assertValueEqual(nobodys, Charter.founded("Landing", Optional.empty()), "the reloaded charter");
            helper.assertValueEqual(Charters.title(server, nobodys), Component.literal("Landing"), "its title");
            helper.assertValueEqual(
                Charters.title(server, Charters.of(server, Colonies.of(server, unnamed.id()).orElseThrow())),
                Component.translatable("folkways.panel.title"), "the title with neither name nor founder");

            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            helper.assertTrue(!Charters.founder(server, colony, first), "nobody holds the founder's rights");
            helper.assertTrue(Founding.admit(server, colony, first), "the first player is admitted offline");
            helper.assertTrue(Founding.admit(server, colony, second), "so is the next");
            Charter kept = Charters.of(server, colony);
            helper.assertTrue(kept.founder(first) && kept.members().equals(List.of(first, second)),
                "the first member is the founder, the next only a member");
            helper.assertTrue(Founding.admit(server, colony, second) && Founding.admit(server, colony, first)
                && Charters.of(server, colony).equals(kept), "admitting a member again changes nothing");
            helper.assertValueEqual(Charters.dismiss(server, colony, second, first),
                Optional.of(CharterRefusal.FOUNDER_ONLY), "a later member has no founder's rights");
            helper.assertValueEqual(Charters.dismiss(server, colony, first, second), Optional.empty(),
                "the first member has");
        } finally {
            loaded.raze(server, named.id());
            loaded.raze(server, unnamed.id());
            cache.put("folkways_colonies", original);
            ColonyRegistry.initialize(server);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void namesFollowTheBooksRules(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        int before = Colonies.all(server).size();
        try {
            Founding.found(server, "x".repeat(Charter.MAX_NAME + 1), Optional.empty());
            helper.fail("a name too long for the book was taken");
        } catch (IllegalArgumentException expected) {
            helper.assertValueEqual(Colonies.all(server).size(), before, "colonies after a refused name");
        }
        UUID founder = UUID.randomUUID();
        Colony colony = Founding.found(server, "x".repeat(Charter.MAX_NAME), Optional.of(founder));
        try {
            helper.assertTrue(Charters.founder(server, colony, founder) && Charters.member(server, colony, founder),
                "a given founder keeps the colony from the start");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anOnlinePlayerActsForTheirFirstColonyAndKeepsIt(GameTestHelper helper)
            throws ReflectiveOperationException {
        var server = helper.getLevel().getServer();
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "settler"));
        var field = PlayerList.class.getDeclaredField("playersByUUID");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var online = (Map<UUID, ServerPlayer>) field.get(server.getPlayerList());
        Colony first = Founding.found(server, "First", Optional.empty());
        Colony second = Founding.found(server, "Second", Optional.empty());
        online.put(player.getUUID(), player);
        try {
            helper.assertTrue(CurrentColony.of(player).isEmpty(), "the player starts with no colony");
            helper.assertTrue(Founding.admit(server, second, player.getUUID()), "the player joins");
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(second.id()), "the colony acted for");
            helper.assertTrue(!Founding.switchTo(player, first.id()), "a non-member cannot switch");
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(second.id()), "a refusal keeps the choice");
            helper.assertTrue(Founding.admit(server, first, player.getUUID()), "a member elsewhere joins too");
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(second.id()), "the colony still acted for");
            helper.assertTrue(Charters.joined(server, player.getUUID()).size() == 2, "the player keeps both");
            helper.assertTrue(Founding.switchTo(player, first.id()), "the player chooses another colony");
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(first.id()), "the new choice");
            helper.assertTrue(Founding.switchTo(player, first.id()), "choosing the same colony again succeeds");
            first.raze();
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(second.id()), "the remaining colony");
            helper.assertTrue(!Founding.switchTo(player, first.id()), "an ended colony cannot be chosen");
            helper.assertValueEqual(CurrentColony.id(player), Optional.of(second.id()), "the player still acts for it");
            second.raze();
            helper.assertTrue(CurrentColony.id(player).isEmpty(), "the last colony ended");
            helper.assertTrue(!Founding.admit(server, second, UUID.randomUUID()), "an ended colony admits nobody");
        } finally {
            online.remove(player.getUUID());
            first.raze();
            second.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aColonyHandedToATeamAdmitsNobody(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        Colony colony = Founding.found(server, "Party", Optional.of(owner));
        try {
            Charters.keep(colony, Charters.written(colony).keptBy(Optional.of(UUID.randomUUID())));
            Charter kept = Charters.written(colony);
            helper.assertTrue(!Founding.admit(server, colony, UUID.randomUUID()), "the team says who is in it");
            helper.assertTrue(Founding.admit(server, colony, owner), "a member is still a member");
            helper.assertValueEqual(Charters.written(colony), kept, "the charter");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void anEnrolledPersonIsBoundAndWorks(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        var person = PersonBody.RESIDENT.get().create(scene.level);
        scene.place(person, 3);
        var claim = Founding.enroll(scene.colony, person).orElseThrow();
        helper.assertValueEqual(claim.owner(), PersonContent.ID, "whom the person is held for");
        helper.assertValueEqual(person.colonyId(), Optional.of(scene.colony.id()), "the person's colony");
        helper.assertTrue(Founding.enroll(scene.colony, person).isEmpty(), "nobody is enrolled twice");
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(person.getUUID()),
                "the work done" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void onlyALoadedUnheldResidentIsEnrolled(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        Colony colony = Founding.found(server, "Ours", Optional.empty());
        Colony other = Founding.found(server, "Theirs", Optional.empty());
        var unplaced = PersonBody.RESIDENT.get().create(level);
        var faraway = PersonBody.RESIDENT.get().create(level);
        var person = PersonBody.RESIDENT.get().create(level);
        var pig = EntityType.PIG.create(level);
        try {
            helper.assertTrue(Founding.enroll(colony, unplaced).isEmpty(), "not in the level yet");
            BlockPos unloaded = helper.absolutePos(BlockPos.ZERO).offset(100_000, 0, 0);
            faraway.moveTo(unloaded.getBottomCenter());
            level.addFreshEntity(faraway);
            helper.assertTrue(level.getEntity(faraway.getUUID()) == null, "the far chunk is not loaded");
            helper.assertTrue(Founding.enroll(colony, faraway).isEmpty(), "in a chunk nobody loaded");
            BlockPos here = helper.absolutePos(new BlockPos(1, 2, 1));
            pig.moveTo(here.getBottomCenter());
            level.addFreshEntity(pig);
            helper.assertTrue(Founding.enroll(colony, pig).isEmpty(), "not a resident");
            helper.assertTrue(colony.claims().isEmpty() && Bodies.colonyOf(faraway).isEmpty(),
                "a refusal leaves nothing behind");

            person.moveTo(here.getBottomCenter());
            level.addFreshEntity(person);
            helper.assertTrue(Founding.enroll(other, person).isPresent(), "a loaded resident joins");
            helper.assertTrue(Founding.enroll(colony, person).isEmpty() && colony.claims().isEmpty(),
                "one held elsewhere stays there");
            helper.assertValueEqual(person.colonyId(), Optional.of(other.id()), "the person's colony");
        } finally {
            for (var mob : List.of(unplaced, faraway, person, pig)) {
                mob.discard();
            }
            colony.raze();
            other.raze();
        }
        helper.assertTrue(Founding.enroll(colony, person).isEmpty(), "an ended colony takes nobody in");
        helper.succeed();
    }
}
