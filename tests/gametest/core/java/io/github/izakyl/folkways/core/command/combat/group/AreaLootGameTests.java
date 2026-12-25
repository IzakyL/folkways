package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.droppod.DropPodEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class AreaLootGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AreaLootGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 550)
    public static void squadRescansTheBoxAndLeavesColonyStockAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var member = resident(helper, colony, new BlockPos(4, 1, 7));
        Cleanup.on(helper, () -> {
            labor.close();
            member.mob().discard();
            colony.raze();
        });

        // Both decoys are closer to the resident than the first pickup.
        var home = helper.absolutePos(new BlockPos(4, 1, 4));
        var outside = helper.absolutePos(new BlockPos(3, 1, 7));
        var inside = helper.absolutePos(new BlockPos(10, 1, 7));
        for (var pos : List.of(home, outside, inside)) {
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        }
        var store = Containers.at(level, home).orElseThrow();
        store.setItem(0, new ItemStack(Items.GOLD_INGOT, 3));
        colony.stores(PersonContent.ID, level.dimension(), List.of(WorldPos.of(level, home)));
        var neighbor = Containers.at(level, outside).orElseThrow();
        neighbor.setItem(0, new ItemStack(Items.EMERALD, 2));
        var chest = Containers.at(level, inside).orElseThrow();
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));

        var groups = UnitGroups.of(colony);
        List<Body> squad = List.of(member);
        groups.stopSelection(squad);
        var farCorner = helper.absolutePos(new BlockPos(10, 1, 11));
        var group = groups.lootSelection(squad, farCorner, home);

        // This container did not exist when the player issued the order.
        level.setBlockAndUpdate(farCorner, Blocks.BARREL.defaultBlockState());
        var barrel = Containers.at(level, farCorner).orElseThrow();
        barrel.setItem(0, new ItemStack(Items.QUARTZ, 4));
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertTrue(chest.isEmpty() && barrel.isEmpty(), "both containers in the box were emptied");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "chest loot is in the packs");
                helper.assertValueEqual(packed(squad, Items.QUARTZ), 4, "new barrel loot is in the packs");
                helper.assertValueEqual(neighbor.countItem(Items.EMERALD), 2, "chest outside the box was untouched");
                helper.assertValueEqual(store.countItem(Items.GOLD_INGOT), 3, "colony store inside the box was untouched");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void squadSkipsAnUnreachableChestAndKeepsLooting(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var member = resident(helper, colony, new BlockPos(4, 1, 7));
        Cleanup.on(helper, () -> {
            labor.close();
            member.mob().discard();
            colony.raze();
        });

        // The nearest chest has a valid footing beside it, six blocks above the floor with no way up.
        for (var pos : BlockPos.betweenClosed(4, 1, 3, 5, 6, 3)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var top = helper.absolutePos(new BlockPos(4, 7, 3));
        var floor = helper.absolutePos(new BlockPos(13, 1, 7));
        var spawner = helper.absolutePos(new BlockPos(13, 1, 12));
        level.setBlockAndUpdate(top, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(floor, Blocks.BARREL.defaultBlockState());
        var chest = Containers.at(level, top).orElseThrow();
        chest.setItem(0, new ItemStack(Items.EMERALD, 2));
        var barrel = Containers.at(level, floor).orElseThrow();
        barrel.setItem(0, new ItemStack(Items.DIAMOND, 5));

        var groups = UnitGroups.of(colony);
        var squad = List.of(member);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, top, spawner);
        level.setBlockAndUpdate(spawner, Blocks.SPAWNER.defaultBlockState());
        var command = group.commandId();
        helper.assertTrue(group.pointRoute().getFirst().cell().closerThan(floor, 3),
            "the carrier discards the unreachable pillar before setting out");
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(),
                "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertValueEqual(group.commandId(), command, "the same loot order continued");
                helper.assertValueEqual(chest.countItem(Items.EMERALD), 2, "the unreachable chest was untouched");
                helper.assertTrue(barrel.isEmpty(), "the reachable barrel was emptied");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "barrel loot is in the packs");
                helper.assertTrue(level.isEmptyBlock(spawner), "the spawner was mined");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void automaticPickupAvoidsAOneWayDrop(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 20, 2, 20)) {
            if (pos.getY() == 0 || pos.getX() < 6 || pos.getX() > 14 || pos.getZ() < 6 || pos.getZ() > 14) {
                helper.setBlock(pos, Blocks.STONE);
            }
        }
        var member = resident(helper, colony, new BlockPos(4, 3, 10));
        Cleanup.on(helper, () -> {
            labor.close();
            member.mob().discard();
            colony.raze();
        });

        // A two-block drop is walkable going in. The carrier cannot climb the walls to get back out.
        var pit = helper.absolutePos(new BlockPos(10, 1, 10));
        var rim = helper.absolutePos(new BlockPos(4, 3, 19));
        for (var at : List.of(pit, rim)) {
            level.setBlockAndUpdate(at, Blocks.BARREL.defaultBlockState());
            Containers.at(level, at).orElseThrow().setItem(0, new ItemStack(Items.DIAMOND, 5));
        }
        helper.onEachTick(labor::tick);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            var route = member.mob().getNavigation().createPath(Set.of(pit.west()), 0);
            helper.assertTrue(route != null && route.canReach(), "the pit has a walkable entrance");
            UnitGroups.of(colony).lootSelection(List.of(member), pit, rim);
        }).thenWaitUntil(() -> helper.assertTrue(UnitGroups.of(colony).ofResident(member.id()).orElseThrow().routeComplete(),
            "the carrier finishes searching the area")).thenExecute(() -> {
            helper.assertTrue(Containers.at(level, rim).orElseThrow().isEmpty(), "the accessible barrel was emptied");
            helper.assertValueEqual(Containers.at(level, pit).orElseThrow().countItem(Items.DIAMOND), 5,
                "the automatic order skips the trap");
            helper.assertValueEqual(member.pack().countItem(Items.DIAMOND), 5, "only the rim loot was taken");
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void blockedLooterLeavesItsBarrelForAnotherMember(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var trapped = resident(helper, colony, new BlockPos(4, 1, 13));
        // Both members prefer the southern barrel. Only one should claim it at a time.
        var free = resident(helper, colony, new BlockPos(8, 1, 10));
        var squad = List.of(trapped, free);
        Cleanup.on(helper, () -> {
            labor.close();
            squad.forEach(member -> member.mob().discard());
            colony.raze();
        });

        var north = helper.absolutePos(new BlockPos(11, 1, 3));
        var south = helper.absolutePos(new BlockPos(13, 1, 12));
        for (var pos : List.of(north, south)) {
            level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            Containers.at(level, pos).orElseThrow().setItem(0, new ItemStack(Items.DIAMOND, 5));
        }
        var groups = UnitGroups.of(colony);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, north, south);
        var destinations = group.destinations();
        helper.assertTrue(destinations.get(trapped.id()).cell().closerThan(south, 3),
            "the trapped member starts toward the southern barrel");
        helper.assertTrue(destinations.get(free.id()).cell().closerThan(north, 3),
            "the other member heads straight for the northern barrel");
        // A collapse after dispatch blocks only the first carrier.
        for (var pos : BlockPos.betweenClosed(3, 1, 12, 5, 3, 14)) {
            if (pos.getY() == 3 || pos.getX() != 4 || pos.getZ() != 13) helper.setBlock(pos, Blocks.STONE);
        }
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "both assignments finished"))
            .thenExecute(() -> {
                helper.assertValueEqual(free.pack().countItem(Items.DIAMOND), 10,
                    "the free member collected both loads, including the failed assignment");
                helper.assertValueEqual(trapped.pack().countItem(Items.DIAMOND), 0,
                    "the trapped member received no remote loot");
                for (var pos : List.of(north, south)) {
                    helper.assertTrue(Containers.at(level, pos).orElseThrow().isEmpty(), "the barrel was emptied");
                }
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 550)
    public static void squadMinesOnlyUnclaimedSpawnersInTheBox(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var member = resident(helper, colony, new BlockPos(4, 1, 7));
        Cleanup.on(helper, () -> {
            labor.close();
            member.mob().discard();
            colony.raze();
        });

        var outside = helper.absolutePos(new BlockPos(3, 1, 7));
        var claimed = helper.absolutePos(new BlockPos(4, 1, 4));
        var first = helper.absolutePos(new BlockPos(10, 1, 7));
        var last = helper.absolutePos(new BlockPos(10, 1, 11));
        var trial = helper.absolutePos(new BlockPos(6, 1, 5));
        for (var pos : List.of(outside, claimed, first, last)) {
            level.setBlockAndUpdate(pos, Blocks.SPAWNER.defaultBlockState());
        }
        level.setBlockAndUpdate(trial, Blocks.TRIAL_SPAWNER.defaultBlockState());
        colony.hold(PersonContent.ID, new Claimed.Block(WorldPos.of(level, claimed))).orElseThrow();

        var groups = UnitGroups.of(colony);
        var squad = List.of(member);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, claimed, last);
        helper.assertTrue(level.getBlockState(first).is(Blocks.SPAWNER), "planning does not break spawners");
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes mining"))
            .thenExecute(() -> {
                helper.assertTrue(level.isEmptyBlock(first) && level.isEmptyBlock(last), "both spawners were mined");
                helper.assertTrue(level.getBlockState(outside).is(Blocks.SPAWNER), "outside spawner was untouched");
                helper.assertTrue(level.getBlockState(claimed).is(Blocks.SPAWNER), "claimed spawner was untouched");
                helper.assertTrue(level.getBlockState(trial).is(Blocks.TRIAL_SPAWNER), "trial spawner was untouched");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 550)
    public static void threeResidentsLootAWalledYard(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        for (var pos : BlockPos.betweenClosed(4, 1, 7, 10, 3, 13)) {
            int x = pos.getX();
            int z = pos.getZ();
            if (x == 4 || x == 10 || z == 13 || z == 7 && (x < 6 || x > 8)) {
                helper.setBlock(pos, Blocks.STONE);
            }
        }
        // Raise the chest one block so its lid beats every floor cell by distance alone.
        helper.setBlock(new BlockPos(7, 1, 12), Blocks.STONE);
        var at = helper.absolutePos(new BlockPos(7, 2, 12));
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        var chest = Containers.at(level, at).orElseThrow();
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));

        var squad = List.of(
            resident(helper, colony, new BlockPos(7, 1, 5)),
            resident(helper, colony, new BlockPos(5, 1, 5)),
            resident(helper, colony, new BlockPos(7, 1, 3)));
        Cleanup.on(helper, () -> {
            labor.close();
            squad.forEach(member -> member.mob().discard());
            colony.raze();
        });

        var groups = UnitGroups.of(colony);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, helper.absolutePos(new BlockPos(4, 1, 7)),
            helper.absolutePos(new BlockPos(10, 3, 13)));
        helper.assertValueEqual(group.pointRoute().getFirst().cell().getY(), at.getY() - 1,
            "the squad approaches from the yard floor");
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertTrue(chest.isEmpty(), "the yard chest was emptied");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "all loot is in the packs");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void squadLeavesFurnitureToLootBothYardChests(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(5, 0, 0, 17, 0, 23)) {
            helper.setBlock(pos, Blocks.GRASS_BLOCK);
        }
        var yard = new BlockPos(8, 0, 16);
        for (int x : List.of(0, 6)) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(yard.offset(x, 1, z), z == 3 ? Blocks.SPRUCE_SLAB : Blocks.SPRUCE_LOG);
                if (z < 2 || z > 4) helper.setBlock(yard.offset(x, 2, z), Blocks.SPRUCE_LOG);
            }
            helper.setBlock(yard.offset(x, 3, 0), Blocks.SPRUCE_LOG);
        }
        for (int x = 0; x < 7; x++) {
            helper.setBlock(yard.offset(x, 1, 6), Blocks.SPRUCE_LOG);
            if (x != 2 && x != 3) helper.setBlock(yard.offset(x, 2, 6), Blocks.SPRUCE_LOG);
            if (x != 4) helper.setBlock(yard.offset(x, 4, 0), Blocks.SPRUCE_LOG);
        }
        helper.setBlock(yard.offset(1, 3, 0), Blocks.RED_WOOL);
        helper.setBlock(yard.offset(2, 3, 0), Blocks.RED_WOOL);
        helper.setBlock(yard.offset(1, 2, 0), Blocks.RED_WOOL);
        helper.setBlock(yard.offset(5, 2, 5), Blocks.COBWEB);
        for (int x : List.of(1, 5)) {
            helper.setBlock(yard.offset(x, 1, 4), Blocks.BARREL);
            helper.setBlock(yard.offset(x, 1, 2), Blocks.CHEST);
        }
        var left = Containers.at(level, helper.absolutePos(yard.offset(1, 1, 2))).orElseThrow();
        var right = Containers.at(level, helper.absolutePos(yard.offset(5, 1, 2))).orElseThrow();
        left.setItem(0, new ItemStack(Items.DIAMOND, 5));
        right.setItem(0, new ItemStack(Items.GOLD_INGOT, 17));

        // One member starts atop a barrel. Neither chest requires the team to assemble on it.
        var squad = List.of(
            resident(helper, colony, yard.offset(4, 1, 5)),
            resident(helper, colony, yard.offset(1, 2, 4)),
            resident(helper, colony, yard.offset(4, 1, 3)));
        Cleanup.on(helper, () -> {
            labor.close();
            squad.forEach(member -> member.mob().discard());
            colony.raze();
        });

        var groups = UnitGroups.of(colony);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, helper.absolutePos(yard), helper.absolutePos(yard.offset(6, 4, 6)));
        for (var member : squad.subList(0, 2)) {
            helper.assertValueEqual(group.destinations().get(member.id()).cell().getY(),
                helper.absolutePos(yard.above()).getY(), "each chest is approached from the yard floor");
        }
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting the yard"))
            .thenExecute(() -> {
                helper.assertTrue(left.isEmpty() && right.isEmpty(), "both yard chests were emptied");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "left chest loot is in the packs");
                helper.assertValueEqual(packed(squad, Items.GOLD_INGOT), 17, "right chest loot is in the packs");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 550)
    public static void fullPacksStopCollectionButNotMining(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var squad = List.of(
            resident(helper, colony, new BlockPos(4, 1, 7)),
            resident(helper, colony, new BlockPos(4, 1, 9)));
        Cleanup.on(helper, () -> {
            labor.close();
            squad.forEach(member -> member.mob().discard());
            colony.raze();
        });
        // Leave one empty cell per member and no room for bread in the others.
        for (var member : squad) {
            var pack = member.pack();
            for (int slot = 0; slot < pack.ownCells() - 1; slot++) {
                pack.setItem(slot, new ItemStack(Items.BREAD, 64));
            }
        }
        int provisions = packed(squad, Items.BREAD);
        var at = helper.absolutePos(new BlockPos(10, 1, 7));
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        var chest = Containers.at(level, at).orElseThrow();
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
        chest.setItem(1, new ItemStack(Items.GOLD_INGOT, 3));
        chest.setItem(2, new ItemStack(Items.BREAD, 4));

        var groups = UnitGroups.of(colony);
        groups.stopSelection(squad);
        var spawner = helper.absolutePos(new BlockPos(13, 1, 11));
        var group = groups.lootSelection(squad, at, spawner);
        // Further scans must discover both threats even as the carriers fill their packs.
        level.setBlockAndUpdate(spawner, Blocks.SPAWNER.defaultBlockState());
        level.setBlockAndUpdate(spawner.west(2), Blocks.SPAWNER.defaultBlockState());
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes mining with full packs"))
            .thenExecute(() -> {
                helper.assertValueEqual(group.endReason(), UnitGroup.EndReason.PACKS_FULL, "the squad reports full packs");
                helper.assertTrue(group.commandId().isEmpty(), "the loot order ended");
                helper.assertTrue(level.isEmptyBlock(spawner.west(2)), "the nearer spawner was mined");
                helper.assertTrue(level.isEmptyBlock(spawner), "full packs did not stop the squad mining");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "one pack took the diamonds");
                helper.assertValueEqual(packed(squad, Items.GOLD_INGOT), 3, "the other pack took the gold");
                helper.assertValueEqual(packed(squad, Items.BREAD), provisions, "provisions stayed untouched");
                helper.assertTrue(chest.getItem(0).isEmpty() && chest.getItem(1).isEmpty(), "both stacks were taken");
                helper.assertValueEqual(chest.getItem(2).getCount(), 4, "the bread stayed in its slot");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void lootStacksWithWhatThePackHolds(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var member = resident(helper, colony, new BlockPos(4, 1, 7));
        Cleanup.on(helper, () -> {
            labor.close();
            member.mob().discard();
            colony.raze();
        });
        // Half a stack of supplies in every cell but the last.
        var pack = member.pack();
        int last = pack.ownCells() - 1;
        for (int slot = 0; slot < last; slot++) {
            pack.setItem(slot, new ItemStack(Items.IRON_INGOT, 32));
        }
        var near = helper.absolutePos(new BlockPos(8, 1, 7));
        var far = helper.absolutePos(new BlockPos(12, 1, 7));
        for (var at : List.of(near, far)) {
            level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            Containers.at(level, at).orElseThrow().setItem(0, new ItemStack(Items.IRON_INGOT, 20));
        }
        Containers.at(level, far).orElseThrow().setItem(1, new ItemStack(Items.IRON_INGOT, 10));

        var groups = UnitGroups.of(colony);
        var squad = List.of(member);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, near, far);
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertValueEqual(pack.countItem(Items.IRON_INGOT), last * 32 + 50, "all three finds were taken");
                helper.assertTrue(pack.getItem(last).isEmpty(), "they top up the stacks already carried");
                helper.assertTrue(group.endReason() != UnitGroup.EndReason.PACKS_FULL,
                    "a growing stack with nothing left behind is not a full pack");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 550)
    public static void nearbySupplyPodAndStoreReceiveNoLoot(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 0, 15)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        var member = resident(helper, colony, new BlockPos(4, 1, 7));
        var pod = supplyCrate(helper, colony, new BlockPos(9, 3, 9));
        Cleanup.on(helper, () -> {
            labor.close();
            pod.discard();
            member.mob().discard();
            colony.raze();
        });
        var home = helper.absolutePos(new BlockPos(7, 1, 4));
        level.setBlockAndUpdate(home, Blocks.BARREL.defaultBlockState());
        var store = Containers.at(level, home).orElseThrow();
        colony.stores(PersonContent.ID, level.dimension(), List.of(WorldPos.of(level, home)));
        var at = helper.absolutePos(new BlockPos(10, 1, 7));
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        var chest = Containers.at(level, at).orElseThrow();
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));

        var groups = UnitGroups.of(colony);
        var squad = List.of(member);
        groups.stopSelection(squad);
        var group = groups.lootSelection(squad, home, helper.absolutePos(new BlockPos(10, 1, 10)));
        helper.onEachTick(labor::tick);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(group.routeComplete(), "the squad finishes looting"))
            .thenExecute(() -> {
                helper.assertTrue(chest.isEmpty(), "the chest was emptied");
                helper.assertValueEqual(packed(squad, Items.DIAMOND), 5, "all loot stayed in the pack");
                helper.assertTrue(pod.isAlive() && pod.supplies().isEmpty(), "the landed pod received nothing");
                helper.assertTrue(store.isEmpty(), "the colony store received nothing");
            })
            .thenSucceed();
    }

    private static int packed(List<Body> squad, Item item) {
        return squad.stream().mapToInt(member -> member.pack().countItem(item)).sum();
    }

    private static Body resident(GameTestHelper helper, Colony colony, BlockPos pos) {
        var level = helper.getLevel();
        var member = PersonBody.RESIDENT.get().create(level);
        member.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(pos)));
        helper.assertTrue(level.addFreshEntity(member), "resident spawned");
        colony.hold(PersonContent.ID, Claimed.Entity.of(member)).orElseThrow();
        member.joinColony(colony.id());
        colony.entered(member);
        return member;
    }

    private static DropPodEntity supplyCrate(GameTestHelper helper, Colony colony, BlockPos pos) {
        var level = helper.getLevel();
        var start = helper.absolutePos(pos);
        var pod = DropPodEntity.createDocked(level, start, PodBlock.Kind.SUPPLY, "");
        pod.owner(colony.id());
        pod.launch(Vec3.atBottomCenterOf(start), new Vec3(0, -3, 0), WorldPos.of(level, start));
        pod.tick();
        helper.assertTrue(pod.landed() && pod.supplies().isEmpty(), "empty supply crate landed");
        return pod;
    }
}
