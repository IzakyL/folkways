import { defineTask, javaTask, tick, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../shared/colony/colony-founding";

type Ship = { colony: string; structure: string };

/** Fit the drives while the hull is held at its assembly pose. Give the bearings time to assemble their sails. */
export async function stageHelm(server: MinecraftServer, colony: string, origin: Vec, structure: string) {
  const linked = await server.run(INSTALL, { colony, structure, origin: [origin.x, origin.y, origin.z] });
  if (linked !== 12) throw new Error(`Expected twelve helm terminals, found ${linked}`);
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
if (!Shipyards.reserve(level, ship.id(), deck.offset(-22, -8, -22), new BlockPos(45, 16, 45))) {
    throw new IllegalStateException("No room for the outboard drives");
}
var terminals = new ArrayList<BlockPos>();

// The pilot models gravity and thrust. Remove passive lift and the free-running stern screws.
var levitite = state("aeronautics:levitite").getBlock();
for (int x = -20; x <= 20; x++) for (int z = -4; z <= 4; z++) for (int y = -8; y <= -7; y++) {
    var at = deck.offset(x, y, z);
    if (level.getBlockState(at).is(levitite)) {
        level.setBlockAndUpdate(at, Blocks.DARK_OAK_PLANKS.defaultBlockState());
    }
}
for (int sign : new int[] {-1, 1}) {
    level.removeBlock(deck.offset(-23, -3, 4 * sign), false);
    level.setBlockAndUpdate(deck.offset(-22, -3, 4 * sign), Blocks.STRIPPED_BIRCH_WOOD.defaultBlockState());
}

// Four timber booms with a vertical lift rotor and two independent steering propellers on each.
for (int fore : new int[] {-1, 1}) for (int side : new int[] {-1, 1}) {
    for (int x = 11; x <= 18; x++) for (int z = 5; z <= 16; z++) {
        if ((z < 11 && (x < 14 || x > 16)) || (z >= 14 && x != 15)) continue;
        boolean band = z == 9 || z == 13 || z == 16;
        var beam = band ? Blocks.WAXED_CUT_COPPER : Blocks.STRIPPED_DARK_OAK_WOOD;
        level.setBlockAndUpdate(deck.offset(fore * x, -2, side * z), beam.defaultBlockState());
    }
    var lift = deck.offset(15 * fore, -1, 16 * side);
    terminals.add(drive(level, lift, Direction.UP, 5, -90));
    terminals.add(drive(level, deck.offset(17 * fore, -3, side * 12),
        fore > 0 ? Direction.EAST : Direction.WEST, 2, 96));
    terminals.add(drive(level, deck.offset(12 * fore, -3, side * 12),
        side > 0 ? Direction.SOUTH : Direction.NORTH, 2, 96));
}

var helm = deck.offset(-14, 6, 0);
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
            : r2 <= 2 ? "create:yellow_sail" : vane ? "create:cyan_sail" : "create:white_sail";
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
var drives = new ArrayList<Object>();
for (var link : links.accepted()) {
    if (level.getBlockEntity(link.effector().block(level)) instanceof PropellerBearingBlockEntity prop) {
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
return Map.of("facility", ship.id().toString(), "drives", drives, "rejected", links.rejected().toString(),
    "staffed", crew.staffed(level), "operating", service.runtime(ship.id()).orElseThrow().operating(),
    "recent", service.recent(ship.name()).toString(), "mass", Shipyards.mass(level, realm.structure()).toString());
`,
  }),
});
