package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FacilityVectorTests {
    private static final Map<WorldPos, Value> TARGETS = new HashMap<>();

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FacilityVectorTests.class);
        Controls.register(ResourceLocation.parse("folkways_core:test_vector"), Controls.SPECIFIC,
            (level, at) -> TARGETS.containsKey(at) ? List.of(new Aim(at)) : List.of());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void groundPickWritesTheSignalAndShowsItsWorldReading(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "facility_vector"));
        BlockPos cell = helper.absolutePos(new BlockPos(2, 2, 2));
        WorldPos anchor = WorldPos.of(level, cell);
        level.setBlockAndUpdate(cell, Blocks.GOLD_BLOCK.defaultBlockState());
        TARGETS.put(anchor, Value.of(0, 0, 0));
        var labor = new LaborFixture(colony, level);
        var operator = PersonBody.RESIDENT.get().create(level);
        level.setBlockAndUpdate(cell.west().below(), Blocks.STONE.defaultBlockState());
        operator.moveTo(cell.west().getBottomCenter());
        operator.setOnGround(true);
        level.addFreshEntity(operator);
        colony.hold(PersonBody.ID, Claimed.Entity.of(operator)).orElseThrow();
        operator.joinColony(colony.id());
        colony.entered(operator);
        helper.onEachTick(labor::tick);
        Cleanup.on(helper, () -> {
            labor.close();
            operator.discard();
            TARGETS.remove(anchor);
            colony.raze();
        });
        var services = DefinedFacilities.of(colony).orElseThrow();
        var xyz = List.of(cell.getX(), cell.getY(), cell.getZ());
        var preview = services.preview("Test vector", Optional.of(Map.of("name", "Test vector",
            "extent", DefinitionCodec.extent(FacilityExtent.blocks(List.of(anchor))), "anchor", xyz,
            "controls", Map.of("aim", Map.of("part", "aim", "offset", List.of(0, 0, 0))),
            "routines", Map.of("aim", Map.of("use", "folkways_core:move_to", "with", Map.of("drive", "aim"))),
            "triggers", Map.of("aim", Map.of("kind", "manual", "routine", "aim")),
            "ui", Map.of("card", Map.of("control", List.of(Map.of("target", "aim", "pick", "ground")))))));
        helper.assertTrue(services.apply(preview).isEmpty(), "the facility is defined: " + preview.problems());

        BlockPos point = helper.absolutePos(new BlockPos(4, 1, 3));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!FacilityOrders.units(player, colony).isEmpty(),
            "waiting for the facility to appear in Control")).thenExecute(() -> {
            helper.assertTrue(Facilities.colonyAt(level, anchor).filter(colony.id()::equals).isPresent(),
                "the facility belongs to the colony that defined it");
            var unit = FacilityOrders.units(player, colony).getFirst();
            var element = unit.facility().orElseThrow().card().elements().getFirst();
            helper.assertTrue(element instanceof Card.Element.Target target && target.pick() == Card.Pick.GROUND,
                "the card offers a ground pick");
            var order = new Vehicles.Order(Vehicles.Action.STOP, List.of(WorldPos.of(level, point)), -1,
                Optional.empty(), Optional.empty());
            var request = new UnitRequest(0, colony.id(), unit.id(), UnitRequest.Operation.FACILITY_TARGET,
                List.of(), -1, 0, order, "aim", WeaponRules.DEFAULT, Optional.empty());
            var result = FacilityOrders.apply(player, colony, request);
            helper.assertTrue(result.accepted(), "the card accepts the picked point: " + result);
        }).thenWaitUntil(() -> {
            var unit = FacilityOrders.units(player, colony).getFirst();
            helper.assertValueEqual(TARGETS.get(anchor), Value.of(point.getX(), point.getY(), point.getZ()),
                "the native signal received world coordinates");
            var status = FacilityOrders.status(level.getServer(), colony, unit.id()).orElseThrow();
            helper.assertValueEqual(status.overlays(),
                List.of(new Operating.Overlay.Path(List.of(Vec3.atLowerCornerOf(point)), true)),
                "only the world point reading gets a marker");
        }).thenSucceed();
    }

    private record Aim(WorldPos anchor) implements Signal {
        @Override
        public String part() {
            return "aim";
        }

        @Override
        public SignalType type() {
            return SignalType.BLOCK_POSITION;
        }

        @Override
        public Write write(ServerLevel level, Mob writer, Value value) {
            if (writer == null) {
                return Write.REFUSED;
            }
            TARGETS.put(anchor, value);
            return Write.WRITTEN;
        }

        @Override
        public Map<String, Reading> readings() {
            return Map.of("aim", Reading.worldPoint(level -> Optional.of(TARGETS.get(anchor))),
                "direction", level -> Optional.of(Value.of(1, 0, 0)));
        }
    }
}
