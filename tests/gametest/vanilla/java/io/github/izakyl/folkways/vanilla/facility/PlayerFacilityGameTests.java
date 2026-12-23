package io.github.izakyl.folkways.vanilla.facility;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.CardCodec;
import io.github.izakyl.folkways.core.facility.api.CardPlaces;
import io.github.izakyl.folkways.core.facility.api.Contribution;
import io.github.izakyl.folkways.core.facility.api.FacilityDefinition;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.Prefabs;
import io.github.izakyl.folkways.core.facility.api.Rig;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.vanilla.fixture.facility.FacilityGateFixture;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class PlayerFacilityGameTests {

    private static final String NAME = "North gate";

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PlayerFacilityGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void playerGateReplacesAndRestoresPrefab(GameTestHelper helper) {
        var fixture = new FacilityGateFixture(helper);
        Cleanup.on(helper, fixture::close);
        DefinedFacilities service = DefinedFacilities.of(fixture.colony).orElseThrow();
        BlockPos station = fixture.lever.at().cell().north();
        fixture.level.setBlockAndUpdate(station, Blocks.CRAFTING_TABLE.defaultBlockState());
        var data = definition(fixture);
        data.put("extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", fixture.level.dimension().location().toString()),
            "min", pos(station), "max", pos(fixture.door.cell().above())))));
        data.put("anchor", pos(fixture.lever.at().cell()));
        FacilityDefinition facility = FacilityDefinition.fromData(UUID.randomUUID(), data);
        var found = service.discover(fixture.level, facility.extent());
        helper.assertTrue(found.controls().stream().anyMatch(candidate ->
            candidate.position().equals(fixture.lever)
                && candidate.kind().equals(new Rig.Signalled(SignalType.BOOL))
                && candidate.reading().equals(Optional.of(Value.of(false)))), "the lever is a readable candidate");
        helper.assertTrue(found.prefabs().size() == 1 && found.overlaps().isEmpty(), "one prefab would be covered");

        helper.assertTrue(facility.projections(fixture.level, Map.of("0", Value.of(true))).stream()
            .filter(Contribution.Hop.class::isInstance).count() == 4,
            "a single column without axes offers crossings along both axes");
        BlockPos door = fixture.door.cell();
        data.put("projections", List.of(Map.of("gate", Map.of("cells", List.of(pos(door), pos(door.above())),
            "axes", List.of("x"), "open_when", Map.of("lever", true)))));
        var preview = service.preview(NAME, Optional.of(data));
        helper.assertTrue(preview.problems().isEmpty() && preview.covered().size() == 1,
            "valid gate preview: " + preview.problems());
        helper.assertTrue(service.apply(preview).isEmpty(), "gate installed");
        helper.assertTrue(Prefabs.at(fixture.level, station).isEmpty(), "prefab is hidden");
        helper.assertTrue(Passages.published(fixture.level, fixture.colony.id()).isEmpty(),
            "the closed player gate publishes no hops");
        fixture.powerLever();
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(fixture.route() instanceof Faring.Yes yes
                && yes.by().legs().stream().anyMatch(leg -> leg.hop().isPresent()), "the route uses the open gate");
            var removal = service.preview(NAME, Optional.empty());
            helper.assertTrue(removal.restored().size() == 1 && service.apply(removal).isEmpty(), "gate deleted");
            helper.assertTrue(Prefabs.at(fixture.level, station).isPresent(), "prefab restored");
            helper.assertTrue(Passages.published(fixture.level, fixture.colony.id()).isEmpty(),
                "deleting the player gate removes both directed hops");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void manualAndEnabledScheduleSubmitResidentWork(GameTestHelper helper) {
        var fixture = new FacilityGateFixture(helper);
        startLabor(helper, fixture);
        DefinedFacilities service = DefinedFacilities.of(fixture.colony).orElseThrow();
        long closeAt = fixture.level.getDayTime() + 250;
        Map<String, Object> data = definition(fixture);
        data.put("triggers", Map.of("open", Map.of("kind", "manual", "routine", "open"),
            "night", schedule("close", closeAt, true)));
        helper.assertTrue(service.apply(service.preview(NAME, Optional.of(data))).isEmpty(), "scheduled facility added");
        helper.assertTrue(service.run(NAME, "open", Map.of("lever", Value.of(true))).isEmpty(), "manual run accepted");
        long[] reopenAt = {0};
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(done(service, "open") && fixture.open(), "manual open is pending");
        }).thenWaitUntil(() -> {
            helper.assertTrue(done(service, "close") && !fixture.open(), "scheduled close is pending");
        }).thenExecute(() -> {
            // Resident work can finish after a second prearranged schedule has already fired.
            // Start the disabled-trigger observation from the completed close.
            reopenAt[0] = fixture.level.getDayTime() + 2;
            data.put("triggers", Map.of("open", Map.of("kind", "manual", "routine", "open"),
                "night", schedule("close", closeAt, true), "reopen", schedule("open", reopenAt[0], false)));
            helper.assertTrue(service.apply(service.preview(NAME, Optional.of(data))).isEmpty(),
                "disabled reopening schedule installed");
        }).thenWaitUntil(() -> {
            helper.assertTrue(fixture.level.getDayTime() > reopenAt[0], "waiting past the disabled schedule");
        }).thenExecute(() -> {
            helper.assertTrue(service.running(NAME).isEmpty() && done(service, "close") && !fixture.open(),
                "the disabled trigger did not submit work or reopen the gate");
        }).thenSucceed();
    }

    private static void startLabor(GameTestHelper helper, FacilityGateFixture fixture) {
        ResidentEntity resident = (ResidentEntity) fixture.body.mob();
        fixture.colony.hold(PersonBody.ID, Claimed.Entity.of(resident)).orElseThrow();
        resident.joinColony(fixture.colony.id());
        fixture.colony.entered(resident);
        LaborFixture labor = new LaborFixture(fixture.colony, fixture.level);
        Cleanup.on(helper, () -> {
            labor.close();
            fixture.close();
        });
        helper.onEachTick(labor::tick);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 400)
    public static void residentDropsTntFromVanillaDispenser(GameTestHelper helper) {
        var fixture = new FacilityGateFixture(helper);
        startLabor(helper, fixture);
        var level = fixture.level;
        BlockPos button = fixture.lever.at().cell();
        BlockPos dispenser = button.below();
        level.setBlockAndUpdate(dispenser.below(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN));
        level.setBlockAndUpdate(button, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
        var inventory = (DispenserBlockEntity) level.getBlockEntity(dispenser);
        inventory.setItem(0, new ItemStack(Items.TNT, 2));

        var service = DefinedFacilities.of(fixture.colony).orElseThrow();
        var extent = new FacilityExtent(fixture.door.realm(), dispenser, button);
        String name = "Drop TNT";
        var data = Map.<String, Object>of("name", name, "anchor", pos(button),
            "extent", io.github.izakyl.folkways.core.facility.api.DefinitionCodec.extent(extent),
            "controls", Map.of("release", Map.of("part", "button", "offset", List.of(0, 0, 0))),
            "routines", Map.of("drop", Map.of("use", "folkways_core:write_all",
                "with", Map.of("release", Map.of("pulse", true)))),
            "triggers", Map.of("drop", Map.of("kind", "manual", "routine", "drop")));
        var problems = service.apply(service.preview(name, Optional.of(data)));
        helper.assertTrue(problems.isEmpty(), "dispenser facility installed: " + problems);
        helper.assertTrue(service.run(name, "drop", Map.of()).isEmpty(), "release order accepted");
        helper.assertTrue(inventory.getItem(0).getCount() == 2, "the order waits for a resident");
        helper.succeedWhen(() -> {
            var dropped = level.getEntitiesOfClass(PrimedTnt.class, new AABB(dispenser.below()).inflate(.5));
            helper.assertTrue(dropped.size() == 1, "waiting for the dispenser to drop one primed TNT");
            dropped.forEach(PrimedTnt::discard);
            helper.assertTrue(inventory.getItem(0).getCount() == 1, "the dispenser spent one TNT");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void invalidDefinitionsPointToTheProblem(GameTestHelper helper) {
        try (var fixture = new FacilityGateFixture(helper)) {
            DefinedFacilities service = DefinedFacilities.of(fixture.colony).orElseThrow();
            var data = definition(fixture);
            data.put("ui", Map.of("card", Map.of("build", List.of(Map.of("readout", "missing", "as", "text")))));
            rejected(helper, service, NAME, data, "ui.card.build[0].readout");
            data = definition(fixture);
            data.put("routines", Map.of("open",
                Map.of("use", "folkways_core:write_all", "with", Map.of("lever", 4))));
            rejected(helper, service, NAME, data, "routines.open.with.lever");
            data = definition(fixture);
            data.put("controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(-20, 0, 0))));
            rejected(helper, service, NAME, data, "controls.lever.offset");
            data = definition(fixture);
            data.put("projections", List.of(Map.of("gate", Map.of(
                "cells", List.of(pos(fixture.door.cell())), "axes", List.of("y"),
                "open_when", Map.of("lever", true)))));
            rejected(helper, service, NAME, data, "projections[0].gate.axes");
            data = definition(fixture);
            helper.assertTrue(service.apply(service.preview(NAME, Optional.of(data))).isEmpty(), "first gate added");
            data.put("name", "Other gate");
            rejected(helper, service, "Other gate", data, "extent");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void cardSidesRoundTrip(GameTestHelper helper) {
        try (var fixture = new FacilityGateFixture(helper)) {
            var data = definition(fixture);
            var lines = Map.of("lines", true);
            var heading = Map.of("heading", "Settings");
            var flag = Map.of("flag", "enabled", "default", false);
            var choice = Map.of("choice", "crop", "options", List.of("wheat"));
            var number = Map.of("number", "amount", "min", 0.0, "max", 4.0, "step", 1.0);
            var items = Map.of("items", "filters");
            var note = Map.of("note", "A note");
            var rows = Map.of("rows", "entries");
            var manual = Map.of("heading", "Operate");
            var target = Map.of("target", "open", "pick", "pos", "through_liquids", false);
            var button = Map.of("button", "open");
            var toggle = Map.of("toggle", "open");
            var run = Map.of("choice", "action", "options", List.of("on"), "run", "open");
            var readout = Map.of("readout", "lever", "as", "light");
            var expected = Map.of("build", List.of(heading, flag, choice, number, items, note, rows),
                "control", List.of(lines, manual, target, button, toggle, run, readout));
            data.put("ui", Map.of("card", expected));
            var facility = FacilityDefinition.fromData(UUID.randomUUID(), data);
            var card = facility.card();
            helper.assertTrue(card.build().size() == 7 && card.control().size() == 7,
                "both sides retain their declared elements: " + card);
            var saved = castMap(facility.data().get("ui"));
            helper.assertTrue(expected.equals(saved.get("card")), "declared sides round-trip: " + saved);
            var combined = new java.util.ArrayList<>(card.build());
            combined.addAll(card.control());
            helper.assertTrue(card.elements().equals(combined), "global indices follow build then control");
            helper.assertTrue(card.elements(Card.Side.CONTROL, Card.Face.CONTROL).stream()
                .map(Card.IndexedElement::index).toList().equals(List.of(8, 9, 10, 11, 12)),
                "control heading and controls retain global indices");
            helper.assertTrue(card.elements(Card.Side.BUILD, Card.Face.INFO).stream()
                .map(Card.IndexedElement::index).toList().equals(List.of(5, 6)), "build info retains global indices");
            helper.assertTrue(card.elements(Card.Side.BUILD, Card.Face.CONTROL).stream()
                .map(Card.IndexedElement::index).toList().equals(List.of(0, 1, 2, 3, 4)), "build control indices");
            helper.assertTrue(card.elements(Card.Side.CONTROL, Card.Face.INFO).stream()
                .map(Card.IndexedElement::index).toList().equals(List.of(7, 13)), "control info indices");
            helper.assertTrue(FacilityDefinition.load(facility.save()).orElseThrow().card().equals(card),
                "object form round-trips through the saved definition");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                CardCodec.write(buffer, card);
                helper.assertTrue(CardCodec.read(buffer).equals(card) && buffer.readableBytes() == 0,
                    "both sides survive the card packet");
            } finally {
                buffer.release();
            }
            data.put("ui", Map.of("card", Map.of("build", List.of(button), "control", List.of(flag))));
            var explicit = FacilityDefinition.fromData(UUID.randomUUID(), data);
            helper.assertTrue(explicit.card().build().getFirst() instanceof Card.Element.Button
                && explicit.card().control().getFirst() instanceof Card.Element.Flag,
                "elements may be declared on either side");
            helper.assertTrue(FacilityDefinition.fromData(explicit.id(), explicit.data()).card().equals(explicit.card()),
                "explicit sides round-trip");
            var service = DefinedFacilities.of(fixture.colony).orElseThrow();
            data.put("ui", Map.of("card", Map.of("control", List.of(Map.of("readout", "missing", "as", "text")))));
            rejected(helper, service, NAME, data, "ui.card.control[0].readout");
        }
        helper.succeed();
    }

    private static void rejected(GameTestHelper helper, DefinedFacilities service, String name, Map<String, Object> data,
                                 String path) {
        var preview = service.preview(name, Optional.of(data));
        helper.assertTrue(preview.problems().stream().anyMatch(problem -> problem.path().equals(path)),
            "expected " + path + " in " + preview.problems());
        helper.assertFalse(service.apply(preview).isEmpty(), "invalid preview cannot be applied");
    }

    private static boolean done(DefinedFacilities service, String routine) {
        return service.read(NAME).orElseThrow().recent()
            .filter(result -> result.routine().equals(routine) && result.ending().equals("done")).isPresent();
    }

    private static Map<String, Object> schedule(String routine, long time, boolean enabled) {
        return Map.of("kind", "schedule", "routine", routine, "dayTime", Math.floorMod(time, 24000),
            "enabled", enabled);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void declaredCardPlacesSurviveSavingAndStandWhereDeclared(GameTestHelper helper) {
        var fixture = new FacilityGateFixture(helper);
        Cleanup.on(helper, fixture::close);
        var data = definition(fixture);
        FacilityDefinition guessed = FacilityDefinition.fromData(UUID.randomUUID(), data);
        BlockPos lever = fixture.lever.at().cell();
        BlockPos top = fixture.door.cell().above();
        Vec3 onTop = new Vec3((Math.min(lever.getX(), top.getX()) + Math.max(lever.getX(), top.getX()) + 1) / 2.0D,
            top.getY() + 1.6D, (Math.min(lever.getZ(), top.getZ()) + Math.max(lever.getZ(), top.getZ()) + 1) / 2.0D);
        helper.assertTrue(guessed.card().places().equals(Card.Places.ON_TOP)
            && guessed.save().equals(FacilityDefinition.load(guessed.save()).orElseThrow().save()),
            "a card that says nothing of its places keeps saying nothing");
        helper.assertTrue(CardPlaces.control(fixture.level, guessed).equals(Optional.of(onTop))
            && CardPlaces.info(fixture.level, guessed).equals(Optional.of(onTop)),
            "both cards stand just over the middle of the body: " + CardPlaces.control(fixture.level, guessed));

        Map<String, Object> ui = new LinkedHashMap<>(castMap(data.get("ui")));
        ui.put("places", Map.of("control", List.of(4.0, 2.5, 0.5)));
        data.put("ui", ui);
        FacilityDefinition declared = FacilityDefinition.fromData(UUID.randomUUID(), data);
        FacilityDefinition loaded = FacilityDefinition.load(declared.save()).orElseThrow();
        helper.assertTrue(loaded.card().places().equals(new Card.Places(Optional.empty(),
            Optional.of(new Vec3(4.0, 2.5, 0.5)))), "declared places survive saving: " + loaded.card().places());
        Vec3 corner = Vec3.atLowerCornerOf(declared.anchor().block(fixture.level));
        helper.assertTrue(CardPlaces.control(fixture.level, loaded).equals(Optional.of(corner.add(4.0, 2.5, 0.5)))
            && CardPlaces.info(fixture.level, loaded).equals(Optional.of(onTop)),
            "the declared card stands where it said, the other on top");
        ui.put("places", Map.of("build_info", List.of(1, 2, 3), "build_control", List.of(4, 5, 6),
            "control_info", List.of(7, 8, 9), "control_control", List.of(10, 11, 12)));
        FacilityDefinition four = FacilityDefinition.fromData(UUID.randomUUID(), data);
        four = FacilityDefinition.load(four.save()).orElseThrow();
        int x = 1;
        for (Card.Side side : Card.Side.values()) {
            for (Card.Face face : Card.Face.values()) {
                helper.assertValueEqual(CardPlaces.at(fixture.level, four, side, face),
                    Optional.of(corner.add(x, x + 1, x + 2)), side + "/" + face);
                x += 3;
            }
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> definition(FacilityGateFixture fixture) {
        BlockPos door = fixture.door.cell();
        BlockPos lever = fixture.lever.at().cell();
        var extent = new FacilityExtent(fixture.door.realm(), lever, door.above());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", NAME);
        data.put("extent", io.github.izakyl.folkways.core.facility.api.DefinitionCodec.extent(extent));
        data.put("controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(0, 0, 0))));
        data.put("routines", Map.of("open", Map.of("use", "folkways_core:write_all", "with", Map.of("lever", true)),
            "close", Map.of("use", "folkways_core:write_all", "with", Map.of("lever", false))));
        data.put("triggers", Map.of("open", Map.of("kind", "manual", "routine", "open")));
        data.put("ui", Map.of("card", Map.of("control", List.of(Map.of("button", "open"),
            Map.of("readout", "lever", "as", "light")))));
        data.put("projections", List.of(Map.of("gate", Map.of("cells", List.of(pos(door), pos(door.above())),
            "open_when", Map.of("lever", true)))));
        return data;
    }

    private static List<Integer> pos(BlockPos pos) {
        return List.of(pos.getX(), pos.getY(), pos.getZ());
    }
}
