package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class PastureShearingGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PastureShearingGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1800)
    public static void herdersShearTheWholePenWithoutAWoolStore(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var labor = new LaborFixture(colony, level);
        List<Sheep> sheep = new ArrayList<>();
        List<ResidentEntity> herders = new ArrayList<>();
        Cleanup.on(helper, () -> {
            labor.close();
            sheep.forEach(Sheep::discard);
            herders.forEach(ResidentEntity::discard);
            colony.raze();
        });
        for (int x = 0; x <= 12; x++) {
            for (int z = 0; z <= 12; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x >= 2 && x <= 10 && z >= 2 && z <= 10
                        && (x == 2 || x == 10 || z == 2 || z == 10)) {
                    // Both herders start inside. A gate lets sheep follow an idle herder out before shearing starts.
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
                }
            }
        }
        for (int x : List.of(4, 5, 7, 8)) {
            for (int z : List.of(5, 7)) {
                Sheep animal = EntityType.SHEEP.create(level);
                animal.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 1, z))));
                animal.setInvulnerable(true);
                animal.setPersistenceRequired();
                level.addFreshEntity(animal);
                sheep.add(animal);
            }
        }
        for (int x : List.of(4, 8)) {
            ResidentEntity herder = PersonBody.RESIDENT.get().create(level);
            herder.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 1, 6))));
            level.addFreshEntity(herder);
            colony.hold(PersonContent.ID, Claimed.Entity.of(herder)).orElseThrow();
            herder.joinColony(colony.id());
            for (var vocation : Vocations.all()) {
                herder.licences().trade(vocation).ifPresent(licence -> herder.licences().allow(licence, false));
            }
            herders.add(herder);
        }
        var settings = ColonySettings.empty()
            .with("animal", new ColonySettings.Value.Choice(ResourceLocation.withDefaultNamespace("sheep")))
            .with("target", new ColonySettings.Value.Count(sheep.size()))
            .with("shear", new ColonySettings.Value.Flag(true));
        var pen = ZoneDrafts.zone(level, colony, PastureContent.PASTURE,
            helper.absolutePos(new BlockPos(3, 0, 3)), helper.absolutePos(new BlockPos(9, 0, 9)), settings)
            .orElseThrow();
        helper.assertTrue(Operators.set(colony, pen.id(), true, Optional.of(
            Access.only(Set.of(herders.getFirst().id(), herders.getLast().id()), Set.of()))), "assign both herders to the pasture");
        helper.onEachTick(labor::tick);
        helper.runAfterDelay(300, () -> {
            for (ResidentEntity herder : herders) {
                var licence = herder.licences().trade(PastureContent.trade()).orElseThrow();
                herder.licences().allow(licence, true);
                herder.pack().setItem(0, new ItemStack(Items.SHEARS));
                herder.pack().setItem(1, new ItemStack(Items.WHEAT, 2));
                herder.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(
                    herder == herders.getFirst() ? 4 : 8, 1, 6))));
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(sheep.stream().allMatch(Sheep::isSheared),
            "every sheep should be sheared, but only " + sheep.stream().filter(Sheep::isSheared).count()
                + " of " + sheep.size() + " were; unsheared at " + sheep.stream()
                    .filter(animal -> !animal.isSheared())
                    .map(animal -> helper.relativePos(animal.blockPosition())).toList()));
    }
}
