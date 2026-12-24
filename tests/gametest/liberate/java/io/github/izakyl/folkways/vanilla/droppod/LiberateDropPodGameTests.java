package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import io.github.izakyl.folkways.core.testing.Cleanup;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class LiberateDropPodGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LiberateDropPodGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void stratagemIconsResolve(GameTestHelper helper) {
        var mod = ModList.get().getModFileById("createliberate").getFile();
        for (String id : List.of("gatling_sentry", "apw1")) {
            var expected = ResourceLocation.fromNamespaceAndPath("createliberate", "item/stratagem_" + id + "_icon");
            helper.assertTrue(LiberatePayload.icon(id).filter(expected::equals).isPresent(),
                "icon resolves for " + id);
            helper.assertTrue(Files.isRegularFile(mod.findResource("assets", expected.getNamespace(),
                "textures", expected.getPath() + ".png")), "icon exists for " + id);
        }
        helper.assertTrue(LiberatePayload.icon("not_a_stratagem").isEmpty(), "unknown stratagem has no icon");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void categoriesCannotBeMixed(GameTestHelper helper) {
        ItemStack card = new ItemStack(BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("createliberate", "stratagem_gatling_sentry")));
        helper.assertTrue(!LiberatePayload.matching(card, PodBlock.Kind.EMPLACEMENT).isEmpty(), "defensive card is accepted");
        helper.assertTrue(LiberatePayload.matching(card, PodBlock.Kind.CREW).isEmpty(), "crew pod does not accept defensive cards");
        helper.assertTrue(LiberatePayload.matching(card, PodBlock.Kind.SUPPLY).isEmpty(), "supply pod does not accept defensive cards");
        ItemStack support = new ItemStack(BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("createliberate", "stratagem_apw1")));
        ItemStack orbital = new ItemStack(BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("createliberate", "stratagem_orbital_120mm_he_barrage")));
        for (PodBlock.Kind kind : PodBlock.Kind.values()) {
            helper.assertTrue(LiberatePayload.matching(orbital, kind).isEmpty(), "no pod carries an orbital strike: " + kind);
            helper.assertTrue(LiberatePayload.matching(support, kind).isEmpty(), "no pod carries support weapons: " + kind);
        }
        helper.assertTrue(!DropPodContent.stack(PodBlock.Kind.EMPLACEMENT, "").isEmpty(), "optional pod registered");
        helper.succeed();
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 60)
    public static void defensiveEffectStartsAtThePod(GameTestHelper helper) {
        launch(helper, PodBlock.Kind.EMPLACEMENT, "stratagem_gatling_sentry");
    }

    private static void launch(GameTestHelper helper, PodBlock.Kind kind, String permission) {
        var level = helper.getLevel();
        BlockPos position = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlockAndUpdate(position.below(), Blocks.STONE.defaultBlockState());
        var tube = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(position, tube);
        level.setBlockAndUpdate(position.above(), tube.setValue(DropPodLauncher.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        var card = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("createliberate", permission)));
        String id = LiberatePayload.matching(card, kind);
        helper.assertTrue(!id.isEmpty(), "permission matches " + kind + ": " + permission);
        ItemStack stack = DropPodContent.stack(kind, id);
        PodBlock block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(position.above(2), block.defaultBlockState());
        block.setPlacedBy(level, position.above(2), block.defaultBlockState(), null, stack);
        var pod = DropPodEntity.at(level, position.above(2)).orElseThrow();
        Cleanup.on(helper, pod::discard);
        LauncherBlockEntity gate = (LauncherBlockEntity) level.getBlockEntity(position);
        for (int i = 0; i < 2; i++) {
            BlockPos source = position.above(2 + i);
            PodBlockEntity data = (PodBlockEntity) level.getBlockEntity(source);
            LauncherBlockEntity slot = (LauncherBlockEntity) level.getBlockEntity(position.above(i));
            helper.assertTrue(slot.load(new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(
                source, level.getBlockState(source), data.saveWithoutMetadata(level.registryAccess()))), "loaded pod half");
            level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
        }
        AABB region = new AABB(position).inflate(5, 110, 5);
        helper.assertTrue(effects(level, region).isEmpty(), "no effect until launch and landing");
        gate.fire();
        helper.assertTrue(effects(level, region).isEmpty(), "no effect while in flight");
        helper.runAtTickTime(10, () -> {
            var effects = effects(level, region);
            Cleanup.on(helper, () -> effects.forEach(Entity::discard));
            helper.assertTrue(effects.stream().noneMatch(entity -> entity.getClass().getSimpleName().contains("Beacon")),
                "no beacon was created");
            var hellpods = effects.stream().filter(entity -> entity.getClass().getSimpleName().equals("HellpodEntity")).toList();
            helper.assertTrue(hellpods.size() == 1, "exactly one HellpodEntity: " + hellpods);
            helper.assertTrue(hellpods.getFirst().position().subtract(pod.position()).horizontalDistance() <= .25,
                "HellpodEntity is at the landing point");
            helper.assertTrue(pod.isRemoved(), "original pod was discarded after handover");
            helper.succeed();
        });
    }

    private static List<Entity> effects(net.minecraft.server.level.ServerLevel level, AABB region) {
        return level.getEntitiesOfClass(Entity.class, region, entity ->
            BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("createliberate"));
    }
}
