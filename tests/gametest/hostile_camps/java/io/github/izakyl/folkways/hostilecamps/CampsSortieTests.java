package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import io.github.izakyl.folkways.core.testing.Cleanup;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysHostileCampsMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysHostileCampsMod.ID)
@PrefixGameTestTemplate(false)
public final class CampsSortieTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(CampsSortieTests.class);
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void landingCallsReinforcementsUntilClearedAndLooted(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        var level = helper.getLevel();
        var camp = fixture.camp;
        BlockPos landing = camp.core.west(12);
        io.github.izakyl.folkways.core.combat.api.CampSites.landed(level, landing);
        helper.assertTrue(camp.status == CampsData.Status.ALERT, "landing near the shelter raises the alarm");
        fixture.director.check(1);
        fixture.director.check(1);
        var area = new AABB(camp.core).inflate(16);
        helper.assertTrue(level.getEntitiesOfClass(Zombie.class, area).size() == 1,
            "an alert camp sends a defender and rate limits the next wave");
        fixture.now += 200;
        fixture.director.check(200);
        helper.assertTrue(level.getEntitiesOfClass(Zombie.class, area).size() == 2,
            "the alarm continues to bring reinforcements");

        level.setBlock(camp.spawners.getFirst(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        fixture.director.check(1);
        fixture.now += 200;
        fixture.director.check(200);
        helper.assertTrue(camp.status == CampsData.Status.CLEARED
            && level.getEntitiesOfClass(Zombie.class, area).size() == 2, "clearing stops reinforcements");
        BlockPos loot = camp.chests.getFirst();
        helper.assertTrue(io.github.izakyl.folkways.core.combat.api.CampSites.chests(level, landing)
            .equals(List.of(loot)), "the cleared camp still offers its loot to the squad");
        var chest = (RandomizableContainerBlockEntity) level.getBlockEntity(loot);
        helper.assertTrue(chest.getLootTable() != null, "checking for loot leaves unopened chests alone");
        chest.unpackLootTable(null);
        chest.clearContent();
        fixture.finish(helper);
        helper.assertTrue(level.getBlockState(camp.core).is(Blocks.GRASS_BLOCK),
            "the shelter's inlaid floor returns to turf");
        helper.succeed();
    }

    @GameTest(template = "director_platform", skyAccess = true)
    public static void damageRaisesAlarmAndExpiredLootDoesNotSpill(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        var level = helper.getLevel();
        var camp = fixture.camp;
        level.setBlock(camp.core, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(camp.status == CampsData.Status.ALERT, "a damaged structure alerts the camp");
        level.setBlock(camp.core, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        var chest = (RandomizableContainerBlockEntity) level.getBlockEntity(camp.chests.getFirst());
        chest.setLootTable(null);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        fixture.director.clear(camp);
        fixture.director.check(1);
        helper.assertTrue(!chest.isEmpty(), "remaining loot holds off decay");
        fixture.now += 12000;
        fixture.finish(helper);
        helper.assertTrue(level.getBlockState(camp.core).is(Blocks.COBBLESTONE),
            "a player's replacement block survives decay");
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(camp.core).inflate(12),
            item -> item.getItem().is(Items.DIAMOND)).isEmpty(), "expired loot does not spill");
        helper.succeed();
    }

    private static final class Fixture implements CampDirector.Environment {
        final CampsData data;
        final CampsData.Camp camp;
        final CampDirector director;
        final RandomSource random = RandomSource.create(913);
        long now = 100;

        Fixture(GameTestHelper helper) {
            var level = helper.getLevel();
            var rule = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            boolean spawning = rule.get();
            rule.set(true, level.getServer());
            Cleanup.on(helper, () -> rule.set(spawning, level.getServer()));
            var colony = ColonyGround.found(level);
            Cleanup.on(helper, colony::raze);
            for (BlockPos pos : BlockPos.betweenClosed(24, 7, 24, 30, 7, 30)) {
                level.setBlock(helper.absolutePos(pos), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            var id = ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID, "test/small");
            var definition = CampDefinitions.all().get(id);
            var module = CampModule.load(level, definition.draw(0, random).getFirst());
            var site = CampSites.find(level, helper.absolutePos(new BlockPos(24, 9, 24)), module,
                Rotation.NONE, Mirror.NONE, 0, random).orElseThrow();
            data = CampsData.of(level.getServer());
            director = new CampDirector(level.getServer(), data, CampsConfig.current(), Map.of(id, definition), this);
            camp = new CampsData.Camp(UUID.randomUUID(), id, colony.id(), level.dimension(), site.origin(), now);
            director.place(level, camp, module, site, definition);
            data.camps.put(camp.id, camp);
            Cleanup.on(helper, () -> {
                if (data.camps.remove(camp.id) != null) {
                    camp.watch.close();
                }
                data.cooldowns.remove(camp.colony);
            });
        }

        void finish(GameTestHelper helper) {
            for (int i = 0; i < 5 && data.camps.containsKey(camp.id); i++) {
                director.check(1);
            }
            helper.assertTrue(!data.camps.containsKey(camp.id)
                && helper.getLevel().getBlockState(camp.chests.getFirst()).isAir(),
                "decay removes both the camp and its chest");
        }

        @Override
        public boolean active(ServerLevel level, UUID colony) {
            return camp.colony.equals(colony);
        }

        @Override
        public long time(MinecraftServer server) {
            return now;
        }

        @Override
        public RandomSource random(ServerLevel level) {
            return random;
        }
    }
}
