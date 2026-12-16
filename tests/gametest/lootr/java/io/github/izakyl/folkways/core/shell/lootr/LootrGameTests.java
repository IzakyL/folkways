package io.github.izakyl.folkways.core.shell.lootr;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class LootrGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LootrGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 450)
    public static void onlyTheOrderingPlayerLosesTheirLoot(GameTestHelper helper) {
        var level = helper.getLevel();
        var issuer = player(helper, "issuer");
        var other = player(helper, "other");
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        var member = PersonBody.RESIDENT.get().create(level);
        Cleanup.on(helper, () -> {
            labor.close();
            member.discard();
            colony.raze();
        });
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        member.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 7))));
        helper.assertTrue(level.addFreshEntity(member), "resident spawned");
        colony.hold(PersonContent.ID, Claimed.Entity.of(member)).orElseThrow();
        member.joinColony(colony.id());
        colony.entered(member);

        var at = helper.absolutePos(new BlockPos(10, 1, 7));
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("lootr:lootr_chest"));
        level.setBlockAndUpdate(at, block.defaultBlockState());
        var chest = (ILootrBlockEntity) level.getBlockEntity(at);
        chest.setLootTableInternal(ResourceKey.create(Registries.LOOT_TABLE,
            ResourceLocation.parse("folkways_core:lootr_test")), 1L);
        var data = LootrAPI.getData(chest);
        helper.assertValueEqual(LootrAPI.getInventory(chest, other).countItem(Items.DIAMOND), 1, "other player's loot");

        var groups = UnitGroups.of(colony);
        List<Body> squad = List.of(member);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, at, at, issuer.getUUID());
        helper.assertTrue(data.getInventory(issuer) == null, "planning does not roll the issuer's loot");
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertTrue(level.getBlockEntity(at) == chest, "the chest stays in place");
                helper.assertValueEqual(member.pack().countItem(Items.DIAMOND), 1, "one copy in the pack");
                helper.assertTrue(data.getInventory(issuer).isEmpty(), "issuer's copy is empty");
                helper.assertTrue(data.hasVisualOpened(issuer) && data.hasServerOpened(issuer), "issuer opened the chest");
                helper.assertValueEqual(data.getInventory(other).countItem(Items.DIAMOND), 1, "other copy is intact");
                helper.assertFalse(data.hasVisualOpened(other), "other player did not open the chest");
            })
            .thenSucceed();
    }

    // Lootr skips generation for FakePlayers and for players without a connection.
    @SuppressWarnings("unchecked")
    private static ServerPlayer player(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), player,
            CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {
                // No client is attached to receive Lootr’s lid animation.
            }
        };
        try {
            var field = PlayerList.class.getDeclaredField("playersByUUID");
            field.setAccessible(true);
            var players = (Map<UUID, ServerPlayer>) field.get(server.getPlayerList());
            players.put(player.getUUID(), player);
            Cleanup.on(helper, () -> players.remove(player.getUUID()));
        } catch (ReflectiveOperationException unavailable) {
            throw new IllegalStateException(unavailable);
        }
        return player;
    }
}
