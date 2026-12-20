import { defineTask, javaTask, tick, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../shared/colony/colony-founding";

type Ship = { colony: string; structure: string };

/** Fit the drives while the hull is held at its assembly pose. Give the bearings time to assemble their sails. */
export async function stageHelm(server: MinecraftServer, colony: string, origin: Vec, structure: string) {
  const linked = await server.run(INSTALL, { colony, structure, origin: [origin.x, origin.y, origin.z] });
  if (linked !== 18) throw new Error(`Expected eighteen helm terminals, found ${linked}`);
  await tick.sprint(server, 30);
  return server.run(INSPECT, { colony, structure, board: true });
}

export function inspectHelm(server: MinecraftServer, colony: string, structure: string) {
  return server.run(INSPECT, { colony, structure, board: false });
}

const imports = [
  "io.github.izakyl.folkways.core.colony.api.Colonies",
  "io.github.izakyl.folkways.core.shell.create.control.Typewriter",
  "io.github.izakyl.folkways.core.world.api.WorldSpaces",
  "io.github.izakyl.folkways.core.world.api.Shipyards",
  "net.minecraft.core.BlockPos",
];

const INSTALL = defineTask<Ship & { origin: number[] }, number>({
  name: "folkways.promo.sky-helm-install", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: [
      ...imports,
      "io.github.izakyl.folkways.core.build.Building",
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.Marks",
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.shell.create.control.ControlHub",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "io.github.izakyl.folkways.vanilla.person.PersonContent",
      "com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity",
      "com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour",
      "dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity",
      "net.minecraft.core.Direction",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.nbt.CompoundTag",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.server.level.ServerLevel",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.state.BlockState",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var coords = args.list("origin");
var world = new BlockPos(((Number) coords.get(0)).intValue(), ((Number) coords.get(1)).intValue(),
    ((Number) coords.get(2)).intValue());
var deck = ship.storage(BlockPos.containing(ship.toLocal(world.getCenter())));
if (!Shipyards.reserve(level, ship.id(), deck.offset(-46, -4, -18), new BlockPos(92, 42, 36))) {
    throw new IllegalStateException("No room for the drives");
}
var terminals = new ArrayList<BlockPos>();

// A burner under each gas cell, standing in the envelope's floor. They straddle the hull's centre of mass along and
// across it, so the helm can trim the hull level by throttling them. The terminal hangs under each burner, on the
// gondola roof or in the keel girder.
for (int[] cell : new int[][] {{-31, 1}, {-22, 0}, {-13, 1}, {-4, -2}, {-4, 2}, {4, -2}, {4, 2}, {13, 0}, {22, 1}, {31, 0}}) {
    int x = cell[0], z = cell[1], y = 6;
    while (y < 28 && !BuiltInRegistries.BLOCK.getKey(level.getBlockState(deck.offset(x, y, z)).getBlock()).getPath().endsWith("_envelope")) y++;
    var burner = deck.offset(x, y, z);
    level.setBlockAndUpdate(burner, state("aeronautics:adjustable_burner"));
    // Each burner fills as much of its cell as the burner allows, so the cells carry the hull.
    var hot = (HotAirBurnerBlockEntity) level.getBlockEntity(burner);
    hot.getBehaviour(ScrollValueBehaviour.TYPE).setValue(Integer.MAX_VALUE);
    var terminal = burner.below();
    level.setBlockAndUpdate(terminal, ControlHub.TERMINAL.get().defaultBlockState()
        .setValue(BlockStateProperties.FACING, Direction.DOWN));
    terminals.add(terminal);
}
// Fore nacelles pull and aft nacelles push. Thruster pods at bow and stern turn the hull and slide it sideways.
for (int side : new int[] {-1, 1}) {
    terminals.add(drive(level, deck.offset(6, 8, 13 * side), Direction.EAST, 3, 96));
    terminals.add(drive(level, deck.offset(-10, 8, 13 * side), Direction.WEST, 3, 96));
}
for (int[] pod : new int[][] {{34, 6}, {-27, 4}}) {
    terminals.add(drive(level, deck.offset(pod[0], pod[1], 1), Direction.SOUTH, 2, 96));
    terminals.add(drive(level, deck.offset(pod[0], pod[1], -1), Direction.NORTH, 2, 96));
}

var helm = deck.offset(11, 1, -4);
level.setBlockAndUpdate(helm, ControlHub.TYPEWRITER.get().defaultBlockState()
    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
level.setBlockAndUpdate(helm.west(), state("create:brown_seat"));
var marked = terminals.stream().map(ship::local).toList();
var marks = new Marks(Map.of("label:helm", List.of(ship.local(helm)), "label:terminal", marked));
var cells = new ArrayList<>(marked);
cells.add(ship.local(helm));
cells.add(ship.local(helm.west()));
Buildings.completed(colony, new Building(UUID.randomUUID(), "blueprint:sky_ship", new CompoundTag(),
    "云帆号", WorldPos.of(level, helm), Direction.EAST, cells, marks, level.getGameTime()));
var pilot = PersonBody.RESIDENT.get().create(level);
pilot.setPos(ship.toWorld(Vec3.atBottomCenterOf(ship.local(helm.west(2)))).add(0, .02, 0));
pilot.setOnGround(true);
if (!level.addFreshEntity(pilot)) throw new IllegalStateException("Pilot spawn failed");
colony.hold(PersonContent.ID, Claimed.Entity.of(pilot)).orElseThrow();
pilot.joinColony(colony.id());
colony.entered(pilot);
return ((Typewriter) level.getBlockEntity(helm)).points().size();
`,
    members: `
static BlockState state(String id) {
    var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    if (block == Blocks.AIR) throw new IllegalStateException("Missing block " + id);
    return block.defaultBlockState();
}

static BlockPos drive(ServerLevel level, BlockPos at, Direction axis, int radius, int rpm) {
    var clutch = at.relative(axis);
    var bearing = clutch.relative(axis);
    var hub = bearing.relative(axis);
    var out = axis == Direction.UP ? Direction.EAST : Direction.DOWN;
    var terminal = clutch.relative(out);
    var across = axis == Direction.UP ? Direction.SOUTH : axis.getClockWise();
    if (level.getBlockEntity(at) instanceof CreativeMotorBlockEntity existing) {
        existing.generatedSpeed.setValue(rpm);
        return terminal;
    }
    level.setBlockAndUpdate(clutch, state("create:clutch").setValue(BlockStateProperties.AXIS, axis.getAxis()));
    level.setBlockAndUpdate(terminal, ControlHub.TERMINAL.get().defaultBlockState()
        .setValue(BlockStateProperties.FACING, out));
    level.setBlockAndUpdate(bearing, state("aeronautics:propeller_bearing").setValue(BlockStateProperties.FACING, axis));
    level.setBlockAndUpdate(hub, state("create:andesite_casing"));
    for (int i = -radius; i <= radius; i++) for (int j = -radius; j <= radius; j++) {
        int r2 = i * i + j * j;
        if (r2 == 0 || r2 > radius * (radius + 1)) continue;
        // Alternating sweeps make the rotors readable while spinning, even from directly above.
        boolean vane = Math.abs(i) > Math.abs(j) ? i * j >= 0 : i * j < 0;
        String sail = r2 >= radius * radius ? "create:red_sail"
            : r2 <= 2 ? "create:gray_sail" : vane ? "create:brown_sail" : "create:light_gray_sail";
        level.setBlockAndUpdate(hub.relative(out, i).relative(across, j),
            state(sail).setValue(BlockStateProperties.FACING, axis));
    }
    level.setBlockAndUpdate(at, state("create:creative_motor").setValue(BlockStateProperties.FACING, axis));
    var motor = (CreativeMotorBlockEntity) level.getBlockEntity(at);
    if (motor == null) throw new IllegalStateException("Missing motor at " + at + ": " + level.getBlockState(at));
    motor.generatedSpeed.setValue(rpm);
    return terminal;
}
`,
  }),
});

const INSPECT = defineTask<Ship & { board: boolean }, Record<string, unknown>>({
  name: "folkways.promo.sky-helm-inspect", side: "server",
  source: javaTask({
    imports: [
      ...imports,
      "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
      "io.github.izakyl.folkways.core.facility.api.linkage.Linkage",
      "io.github.izakyl.folkways.core.world.api.Realm",
      "dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlockEntity",
      "dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon",
      "dev.ryanhcode.sable.api.sublevel.SubLevelContainer",
      "dev.ryanhcode.sable.sublevel.ServerSubLevel",
      "dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData",
      "dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var realm = new Realm.Frame(UUID.fromString(args.string("structure")));
var service = DefinedFacilities.of(colony).orElseThrow();
var ship = service.facilities().stream()
    .filter(f -> f.anchor().realm().equals(realm) && f.name().startsWith("airship_")).findFirst().orElseThrow();
var helm = (Typewriter) level.getBlockEntity(ship.anchor().block(level));
var links = Linkage.analyze(level, helm.points());
var sub = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(realm.structure());
double lift = 0;
var drives = new ArrayList<Object>();
for (var link : links.accepted()) {
    var part = level.getBlockEntity(link.effector().block(level));
    if (part instanceof HotAirBurnerBlockEntity burner && burner.getBalloon() instanceof ServerBalloon balloon) {
        var centre = sub.logicalPose().transformPosition(new org.joml.Vector3d(
            balloon.getCenter().x, balloon.getCenter().y, balloon.getCenter().z));
        lift += balloon.getTotalLift() * DimensionPhysicsData.getAirPressure(level, centre);
    }
    if (part instanceof PropellerBearingBlockEntity prop) {
        // getSpeed() reads zero while the recording is paused, even on a powered shaft.
        drives.add(Map.of("direction", prop.getBlockDirection().toString(), "rpm", prop.getTheoreticalSpeed(),
            "running", prop.isRunning(), "sails", prop.totalSailPower, "stress", prop.isOverStressed(),
            "thrust", prop.getThrust()));
    }
}
var crew = service.crew(ship.id()).orElseThrow();
if (Boolean.TRUE.equals(args.value("board"))) {
    crew.releaseIdle(false);
    crew.board(level).ifPresent(reason -> { throw new IllegalStateException(reason); });
}
var recent = service.recent(ship.name());
var result = new LinkedHashMap<String, Object>();
result.put("liftRatio", lift / sub.getMassTracker().getMass());
result.put("orderTick", recent.map(r -> r.time()).orElse(-1L));
result.put("orderName", recent.map(r -> r.routine()).orElse(""));
result.put("orderEnd", recent.map(r -> r.ending()).orElse(""));
result.putAll(Map.of("facility", ship.id().toString(), "drives", drives, "rejected", links.rejected().toString(),
    "staffed", crew.staffed(level), "operating", service.runtime(ship.id()).orElseThrow().operating(),
    "recent", recent.toString(), "mass", Shipyards.mass(level, realm.structure()).toString()));
return result;
`,
  }),
});
