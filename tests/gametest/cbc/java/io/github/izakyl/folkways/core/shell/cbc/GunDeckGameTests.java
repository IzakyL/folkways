package io.github.izakyl.folkways.core.shell.cbc;

import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.Marks;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.shell.cbc.mixin.CannonMountAccess;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class GunDeckGameTests {
    private static final ResourceLocation GUN_DECK = ResourceLocation.parse("folkways_vanilla:gun_deck");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GunDeckGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 300)
    public static void magazineFeedsReadyRack(GameTestHelper helper) {
        MagazineHoist.deliverRound(helper);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void directorAimsLoadsAndFires(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(4, 2, 4));
        var mount = CbcGameTests.crankDrivenBronzeMount(level, base);
        var director = base.south().west();
        var station = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("folkways_vanilla:gun_director"));
        level.setBlockAndUpdate(director, station.defaultBlockState());
        level.setBlockAndUpdate(base.south(), Blocks.BARREL.defaultBlockState());
        var rack = (Container) level.getBlockEntity(base.south());
        // Inventory order must not dictate the order of deposits.
        rack.setItem(0, new ItemStack(CbcGameTests.block("powder_charge")));
        rack.setItem(1, new ItemStack(CbcGameTests.block("solid_shot")));
        level.setBlockAndUpdate(base.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());

        var gunner = PersonBody.RESIDENT.get().create(level);
        level.setBlockAndUpdate(director.south().below(), Blocks.STONE.defaultBlockState());
        gunner.moveTo(director.south().getBottomCenter());
        helper.assertTrue(level.addFreshEntity(gunner), "gunner at director");
        Cleanup.on(helper, gunner::discard);
        var anchor = WorldPos.of(level, director);
        var point = base.above(2).getCenter().add(16, 0, 4);
        var target = Value.of(point.x, point.y, point.z);
        helper.startSequence().thenExecuteAfter(5, () -> {
            var aim = part(level, anchor, "aim");
            helper.assertTrue(aim.valid(level), "director found the assembled mount");
            helper.assertTrue(aim.write(level, null, target) == Signal.Write.REFUSED, "aim requires a gunner");
            helper.assertTrue(aim.write(level, gunner, target) == Signal.Write.WRITTEN, "accepted a world point");
        }).thenWaitUntil(() -> {
            helper.assertTrue(CbcCrankAim.reached(mount).isPresent(), "both hand cranks reached the commanded angles");
            var angles = (CannonMountAccess) mount;
            double turn = Mth.wrapDegrees(angles.folkwaysYaw() - mount.getContraption().getInitialYaw());
            helper.assertTrue(Math.abs(turn - Math.toDegrees(Math.atan2(4, 16))) < .1 && angles.folkwaysPitch() > 0,
                "mount turned towards the world point and elevated the bore");
            helper.assertTrue(read(level, anchor, "busy").equals(Value.of(false)), "director ready after aiming");
        }).thenExecute(() -> {
            helper.assertTrue(read(level, anchor, "aim").equals(target), "director retained the world point");
            helper.assertTrue(read(level, anchor, "reach") instanceof Value.Real reach && reach.value() > 16,
                "default round reaches the target");
            helper.assertTrue(read(level, anchor, "ammo").equals(Value.of(1)), "only the projectile counts as ammo");
            helper.assertTrue(read(level, anchor, "loaded").equals(Value.of(false)), "starts unloaded");
            helper.assertTrue(part(level, anchor, "fire").write(level, gunner, Value.PULSE) == Signal.Write.WRITTEN,
                "one pulse from the gunner starts the loading cycle");
            helper.assertTrue(read(level, anchor, "busy").equals(Value.of(true)), "busy while loading");
        }).thenWaitUntil(() -> {
            var rounds = level.getEntitiesOfClass(AbstractBigCannonProjectile.class, new AABB(base).inflate(12));
            helper.assertTrue(rounds.size() == 1, "one native CBC projectile launched");
            rounds.getFirst().discard();
        }).thenExecute(() -> {
            helper.assertTrue(rack.isEmpty(), "the shot and charge came from the ready rack");
            helper.assertTrue(read(level, anchor, "ammo").equals(Value.of(0)), "no ammunition left");
            helper.assertTrue(read(level, anchor, "loaded").equals(Value.of(false)), "the shot emptied the bore");
            mount.disassemble();
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aimFailsOnceTheMountStopsShort(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(4, 2, 4));
        CbcGameTests.crankDrivenBronzeMount(level, base);
        var director = base.south().west();
        level.setBlockAndUpdate(director, BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse("folkways_vanilla:gun_director")).defaultBlockState());
        level.setBlockAndUpdate(base.south(), Blocks.BARREL.defaultBlockState());
        var rack = (Container) level.getBlockEntity(base.south());
        rack.setItem(0, new ItemStack(CbcGameTests.block("powder_charge")));
        rack.setItem(1, new ItemStack(CbcGameTests.block("solid_shot")));
        level.setBlockAndUpdate(base.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        var gunner = EntityType.VILLAGER.create(level);
        gunner.moveTo(director.getCenter());
        var anchor = WorldPos.of(level, director);
        var point = base.above(2).getCenter().add(16, 0, 8);
        var settled = new AtomicReference<Signal.Write>();
        helper.startSequence().thenExecuteAfter(5, () -> helper.assertTrue(part(level, anchor, "aim").press(level, gunner,
            Value.of(point.x, point.y, point.z), settled::set) == Signal.Write.WRITTEN, "took the order"))
        .thenExecuteAfter(2, () -> BlockPos.betweenClosedStream(new AABB(base).inflate(6))
            .filter(at -> level.getBlockState(at).is(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:hand_crank"))))
            .map(BlockPos::immutable).toList().forEach(at -> level.removeBlock(at, false)))
        .thenWaitUntil(() -> helper.assertTrue(settled.get() == Signal.Write.REFUSED, "gave the order up"))
        .thenExecute(() -> helper.assertTrue(read(level, anchor, "busy").equals(Value.of(false)), "free for the next"))
        .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void cardIsNamedForTheGunNotItsConsole(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(4, 2, 4));
        CbcGameTests.crankDrivenBronzeMount(level, base);
        var director = base.south().west();
        level.setBlockAndUpdate(director, BuiltInRegistries.BLOCK.get(
            ResourceLocation.parse("folkways_vanilla:gun_director")).defaultBlockState());
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        Buildings.completed(colony, new Building(UUID.randomUUID(), "pattern:folkways_vanilla:test/gun_deck",
            new CompoundTag(), "Gun deck", WorldPos.of(level, director), Direction.NORTH, List.of(director),
            new Marks(Map.of("label:gun_deck", List.of(director))), level.getGameTime()));
        var facilities = DefinedFacilities.of(colony).orElseThrow();
        helper.succeedWhen(() -> {
            helper.assertTrue(!facilities.list().isEmpty(), "gun card available");
            var id = facilities.facilities().iterator().next().id();
            helper.assertValueEqual(facilities.runtime(id).orElseThrow().title(),
                Component.translatable("block.folkways_vanilla.gun_director.facility"), "card title");
        });
    }

    private static Signal part(ServerLevel level, WorldPos anchor, String part) {
        return Controls.signals(level, anchor, GUN_DECK).stream()
            .filter(signal -> signal.part().equals(part)).findFirst().orElseThrow();
    }

    private static Value read(ServerLevel level, WorldPos anchor, String name) {
        return part(level, anchor, "fire").readings().get(name).read(level).orElseThrow();
    }
}
