import { expect, test } from "@playwright/test";
import { cameraPath } from "@izakyl/blockwright-cinema";
import { camera, defineTask, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { cinematicWorld, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";
import { BIND_COLONY, runColonyTask } from "../shared/colony/colony-tasks";
import { boardCrew, stageCrew } from "./sortie-boarding";
import { ENLIST, FOES, LANDING_LOG, WATCH } from "./sortie-landing";

// The sortie's cold open, a set of its own that shows only how a drop pod bay works: two drop pod bays side by side,
// standing alone over open plain and cut open in section. Create pistons, driven as fast as Create lets a motor turn,
// press two crew pods with their residents, a Liberate sentry pod and a supply pod down into the launch tubes; the view
// then follows the pods down to the plain, where the residents and the sentry take on the husks waiting there.

// The bays hang over open plain south of the lake, found at the start, so the pods come down on grass rather than
// into the lake or the trees.
const SEARCH = { minX: -48, maxX: 48, minZ: 40, maxZ: 150 };

/** The first spot on a grid whose drop zone under the bays is open, level grass: its middle and its ground height. */
const OPEN_GROUND = defineTask<typeof SEARCH, { x: number; z: number; y: number } | null>({
  name: "folkways.promo.sortie-section-open-ground", side: "server",
  source: javaTask({ imports: ["net.minecraft.world.level.levelgen.Heightmap", "net.minecraft.core.BlockPos"], body: `
var level = ctx.server().overworld();
var a = Args.of(ctx);
for (int cz = (int) a.integer("minZ"); cz <= a.integer("maxZ"); cz += 6) {
  for (int cx = (int) a.integer("minX"); cx <= a.integer("maxX"); cx += 6) {
    int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
    boolean open = true;
    for (int x = cx - 16; x <= cx + 16 && open; x++) for (int z = cz - 8; z <= cz + 12 && open; z++) {
      int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
      int bare = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
      var below = level.getBlockState(new BlockPos(x, bare - 1, z));
      if (top != bare || !below.getFluidState().isEmpty() || below.isAir()) open = false;
      low = Math.min(low, bare); high = Math.max(high, bare);
    }
    if (open && high - low <= 3) return Map.of("x", cx, "z", cz, "y", high);
  }
}
return null;` }),
});

type Tube = { x: number; y: number; z: number };

/** The two bays, in set coordinates: they share their middle wall, and their tubes stand along z=3. */
const BAY_LAYOUT = [
  { room: "droppod", x: -6, y: 2, z: 3, rotation: "CLOCKWISE_180" },
  { room: "droppod", x: 2, y: 2, z: 3, rotation: "CLOCKWISE_180" },
];
/** How high the bays' floor stands over the plain: low enough that the plain and the section share one frame. */
const HEIGHT = 24;

/** Fits the two drop pod bays in the standing gondola, stages a pod and a piston over each tube and lights the bay. */
const BAYS = defineTask<{ origin: number[]; layout: unknown[] }, { tubes: Tube[]; bounds: string[] }>({
  name: "folkways.promo.sortie-section-bays", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Patterns",
      "io.github.izakyl.folkways.core.build.ship.ShipAssemblies",
      "io.github.izakyl.folkways.core.build.ship.ShipAssembly",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodContent",
      "io.github.izakyl.folkways.vanilla.droppod.PodBlock",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.item.BlockItem",
      "net.minecraft.world.level.block.Block",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.LightBlock",
      "net.minecraft.world.level.block.Rotation",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
      "com.simibubi.create.AllBlocks",
      "com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var coords = args.list("origin");
var origin = new BlockPos(((Number) coords.get(0)).intValue(), ((Number) coords.get(1)).intValue(),
    ((Number) coords.get(2)).intValue());
var logic = new ShipAssemblies();
var tubes = new ArrayList<BlockPos>();
var bounds = new ArrayList<String>();
for (var raw : args.list("layout")) {
    var spec = (Map<?, ?>) raw;
    if (!"droppod".equals(spec.get("room"))) continue;
    var id = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ship_droppod");
    var knobs = Chosen.defaults(Patterns.find(id).orElseThrow().knobs()).save();
    var base = origin.offset(((Number) spec.get("x")).intValue(), ((Number) spec.get("y")).intValue(),
        ((Number) spec.get("z")).intValue());
    var room = new ShipAssembly.Room(UUID.randomUUID(), id, knobs, BlockPos.ZERO,
        Rotation.valueOf((String) spec.get("rotation")));
    var geometry = logic.geometry(room);
    for (var entry : geometry.cells().entrySet()) {
        var state = entry.getValue().state();
        if (state.is(Blocks.REDSTONE_BLOCK)) continue;
        // Give the section a double deck so the tube is flush with both the walking surface and the underside.
        var pos = base.offset(entry.getKey());
        if (state.is(DropPodContent.LAUNCHER.get())) {
            if (entry.getValue().source().labels().contains("drop_pod_launcher")) tubes.add(pos.below());
            continue;
        }
        level.setBlock(pos, state, 2);
        if (pos.getY() == base.getY() - 1) level.setBlock(pos.below(), state, 2);
    }
    for (var entry : geometry.cells().keySet()) {
        var pos = base.offset(entry);
        var state = level.getBlockState(pos);
        var shaped = Block.updateFromNeighbourShapes(state, level, pos);
        if (shaped != state) level.setBlock(pos, shaped, 2);
    }
    var box = geometry.bounds().moved(base.getX(), base.getY(), base.getZ());
    bounds.add(box.toString());
    // Light the bay evenly, as the cutaway would be lit for a drawing.
    for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
        if (level.getBlockState(pos).isAir()) {
            level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15), 2);
        }
    }
}
tubes.sort(Comparator.comparingInt(BlockPos::getX));
var out = new ArrayList<Object>();
for (int i = 0; i < tubes.size(); i++) {
    var gate = tubes.get(i);
    var tube = DropPodContent.LAUNCHER.get().defaultBlockState();
    level.setBlock(gate, tube, 2);
    tube.getBlock().setPlacedBy(level, gate, tube, null, net.minecraft.world.item.ItemStack.EMPTY);
    // Two empty crew pods, then the Liberate sentry, then a supply pod.
    var stack = i < 2 ? DropPodContent.stack(PodBlock.Kind.CREW, "")
        : i == 2 ? DropPodContent.stack(PodBlock.Kind.EMPLACEMENT, "gatling_sentry")
        : DropPodContent.stack(PodBlock.Kind.SUPPLY, "");
    var block = ((BlockItem) stack.getItem()).getBlock();
    for (int y = 2; y <= 6; y++) level.setBlock(gate.above(y), Blocks.AIR.defaultBlockState(), 2);
    var source = gate.above(2);
    var podState = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
    level.setBlockAndUpdate(source, podState);
    block.setPlacedBy(level, source, podState, null, stack);
    var piston = gate.above(4);
    level.setBlockAndUpdate(piston, AllBlocks.MECHANICAL_PISTON.getDefaultState()
        .setValue(BlockStateProperties.FACING, Direction.DOWN)
        .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, false));
    for (int k = 1; k <= 2; k++) {
        level.setBlockAndUpdate(piston.above(k), AllBlocks.PISTON_EXTENSION_POLE.getDefaultState()
            .setValue(BlockStateProperties.FACING, Direction.DOWN));
    }
    // Drive through the back of the press. The motor sits in the back wall behind the encased shaft.
    level.setBlockAndUpdate(piston.north(), AllBlocks.BRASS_ENCASED_SHAFT.getDefaultState()
        .setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
    level.setBlockAndUpdate(piston.north(2), AllBlocks.ANDESITE_ENCASED_SHAFT.getDefaultState()
        .setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
    out.add(Map.of("x", gate.getX(), "y", gate.getY(), "z", gate.getZ()));
}
return Map.of("tubes", out, "bounds", bounds);`,
  }),
});

/** Starts a tube's loading stroke with a creative motor turning as fast as Create allows, or reports what the tube holds. */
const STROKE = defineTask<Tube & { action: "start" | "probe" | "fire" },
  { loaded: boolean; passenger: boolean; cargo: string; pod: string; rpm: number }>({
  name: "folkways.promo.sortie-section-stroke", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity",
      "com.simibubi.create.AllBlocks",
      "com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity",
      "com.simibubi.create.infrastructure.config.AllConfigs",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var pos = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
var action = args.string("action");
// The motor's own limit and the server's cap on any rotation, whichever is lower: the piston's fastest stroke.
int rpm = Math.min(CreativeMotorBlockEntity.MAX_SPEED, AllConfigs.server().kinetics.maxRotationSpeed.get());
if (action.equals("start")) {
    var motor = pos.above(4).north(3);
    level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
        .setValue(BlockStateProperties.FACING, Direction.SOUTH));
    ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(rpm);
} else if (action.equals("fire")) {
    gate.fire();
}
var pod = gate.loaded() ? gate.pod().orElse(null) : null;
return Map.of("loaded", gate.loaded(), "passenger", pod != null && pod.getFirstPassenger() != null,
    "cargo", pod != null ? pod.cargo() : "", "pod", pod != null ? pod.getUUID().toString() : "", "rpm", rpm);`,
  }),
});

test("two drop pod bays in section: loaded at full stroke and fired down into a fight on the plain", async ({}, info) => {
  test.setTimeout(Math.max(info.timeout, 30 * 60_000));
  const run = take("sortie-section");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("sortie-section", { config: "blockwright.toml#promo-sortie" });
    const { server, client } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    const command = (line: string) => world.command(server, line);
    await tryCommand(server, "op " + player);
    await cinematicWorld(server);
    await command("time set 2000");
    await command("gamerule doMobSpawning false");
    await command("difficulty normal");
    await command(`item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
    const colony = String((await runColonyTask(server, BIND_COLONY, { player })).colony_id);
    // With the book put away the residents' cards stay out of the picture.
    await command(`item replace entity ${player} weapon.mainhand with minecraft:air`);
    await command("gamemode spectator " + player);
    await command(`forceload add ${SEARCH.minX - 64} ${SEARCH.minZ - 24} ${SEARCH.maxX + 64} ${SEARCH.maxZ + 24}`);
    await tick.sprint(server, 10);
    const spot = await server.run(OPEN_GROUND, SEARCH);
    if (!spot) throw new Error("No open plain for the drop");
    run.note("spot", spot);
    // The tubes stand two blocks off the set's x and three along its z, so the set's origin puts them over the
    // middle of the open ground found.
    const ORIGIN = { x: spot.x + 2, y: spot.y + HEIGHT, z: spot.z - 4 };
    await command(`tp ${player} ${ORIGIN.x} ${ORIGIN.y + 3} ${ORIGIN.z + 30}`);
    await tick.sprint(server, 10);
    await safeAction(() => screen.dismiss(client));
    const set = await server.run(BAYS, { origin: [ORIGIN.x, ORIGIN.y, ORIGIN.z], layout: BAY_LAYOUT });
    run.note("set", set);
    const tubes = set.tubes;
    if (tubes.length !== 4) throw new Error(`Expected four tubes, found ${tubes.length}`);
    const z = tubes[0].z;
    // The cut: the near half of both bays, from under the floor to over the roof, just outboard of the tubes.
    const west = tubes[0].x - 5, east = tubes[3].x + 5;
    await command(`fill ${west} ${ORIGIN.y - 3} ${z + 1} ${east} ${ORIGIN.y + 7} ${z + 8} minecraft:air`);
    // A narrow catwalk lets the crew approach the open fronts without concealing the two-block tubes.
    const deck = tubes[0].y + 1;
    await command(`fill ${tubes[0].x - 1} ${deck} ${z + 1} ${tubes[1].x + 1} ${deck} ${z + 1} minecraft:spruce_trapdoor[half=top]`);
    await tick.sprint(server, 40);
    const crew = await stageCrew(server, tubes.slice(0, 2));
    const people = crew.map(rider => rider.resident);
    // The husks wait beyond the landing spots, on grass cut short enough to see them whole.
    const line = tubes[0].x;
    for (const plant of ["short_grass", "tall_grass"]) {
      await command(`fill ${line - 12} ${spot.y - 4} ${z - 11} ${line + 14} ${spot.y + 3} ${z + 7} minecraft:air replace minecraft:${plant}`);
    }
    const foes = await server.run(FOES, {
      // The two in front fall to the residents' blades; the sturdier ones behind keep the sentry busy.
      at: [[-2, -4, 30], [-5, -7, 340], [3, -4, 30], [0, -8, 340], [4, -7, 340], [7, -8, 340]]
        .map(([x, dz, health]) => [line + x, z + dz, health]),
      face: [line + 4, z],
    });

    const middle = (tubes[0].x + tubes[3].x) / 2 + .5;
    const floor = tubes[0].y;
    const land = spot.y;
    run.note("ground", land);
    // Hold both bays through boarding and loading, then ride down after the pods in one move and stay with the fight.
    const bays = { position: { x: middle, y: floor + 3, z: z + 12 }, target: { x: middle, y: floor + 2.5, z: z + .5 }, fov: 54 };
    const ground = { position: { x: middle + 1.5, y: land + 4.2, z: z + 9 },
      target: { x: middle - 2.5, y: land + .8, z: z - 2.5 }, fov: 54 };
    const path = cameraPath([
      { at: 0, ...bays },
      { at: 5.1, ...bays, ease: "inOut" },
      { at: 7.5, ...ground },
    ], { curve: "linear" });
    const seconds = path.end;
    const poses = Array.from({ length: Math.round(seconds * 10) + 1 }, (_, i) => path.at(i / 10));
    await command(`tp ${player} ${middle} ${floor + 3} ${z + 12}`);
    await camera.hud(client, false);
    await camera.set(client, poses[0]);
    // Let the client build the set's chunks and Flywheel compile the pistons before rolling.
    await tick.freeze(server, false);
    await sleepMs(4000);
    await tick.freeze(server, true);
    await promoClip(run, client, server, "section", {
      subject: "Two drop pod bays in section over open plain: two residents walk aboard, pistons press the pods into the tubes, the view follows them down, and the residents and the sentry fight the husks where they land",
      seconds: 16,
      during: async () => {
        await camera.fly(client, { poses, durationMs: seconds * 1000 });
        const start = Date.now();
        const waitUntil = (ms: number) => sleepMs(Math.max(0, start + ms - Date.now()));
        await waitUntil(450);
        await boardCrew(server, crew);
        await waitUntil(2900);
        const started = [];
        for (const tube of tubes) {
          started.push(await server.run(STROKE, { ...tube, action: "start" }));
          await sleepMs(250);
        }
        run.note("started", started);
        await waitUntil(4900);
        const loaded = [];
        for (const tube of tubes) loaded.push(await server.run(STROKE, { ...tube, action: "probe" }));
        run.note("loaded", loaded);
        expect(loaded.map(tube => tube.loaded)).toEqual([true, true, true, true]);
        expect(loaded.map(tube => tube.passenger)).toEqual([true, true, false, false]);
        run.note("squad", await server.run(ENLIST, { colony, crew: people }));
        await server.run(WATCH, { colony, crew: people, foes, point: [line - 1, z - 5] });
        // Fire as the view starts down, so the pods run ahead of it to the ground.
        for (const [i, at] of [5900, 6200, 6500, 7300].entries()) {
          await waitUntil(at);
          run.note(`fired-${i}`, { at: (Date.now() - start) / 1000, ...await server.run(STROKE, { ...tubes[i], action: "fire" }) });
        }
        await waitUntil(15400);
        // Seconds are from the camera's start, a moment into the clip.
        const log = (await server.run(LANDING_LOG)).map(e => ({ ...e, at: (e.at - start) / 1000 }));
        run.note("fight", log);
        const deaths = log.filter(e => e.event === "death" && e.victim?.startsWith("foe"));
        run.note("deaths", deaths);
      },
    });
    await camera.reset(client);
    const fight = await server.run(LANDING_LOG);
    const hitters = new Set(fight.filter(e => e.event === "hit" && e.victim?.startsWith("foe")).map(e => e.by));
    expect(hitters.has("resident-0") && hitters.has("resident-1"), JSON.stringify([...hitters])).toBe(true);
    expect(fight.some(e => e.event === "death" && e.victim?.startsWith("foe"))).toBe(true);
    expect(fight.some(e => e.event === "death" && e.victim?.startsWith("resident"))).toBe(false);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});
