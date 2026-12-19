package io.github.izakyl.folkways.core;

import java.util.List;
import java.util.function.Predicate;
import net.minecraftforge.common.ForgeConfigSpec;

public final class FolkwaysConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final Predicate<Object> HASTE_STEP = value ->
        value instanceof Number step && step.doubleValue() > 0.0D && step.doubleValue() <= 16.0D;

    private static final ForgeConfigSpec.EnumValue<Mode> MODE;

    private static final ForgeConfigSpec.ConfigValue<List<? extends Number>> ASCETIC_APPETITE;

    private static final ForgeConfigSpec.IntValue HAUL_REACH_TICKS;
    private static final ForgeConfigSpec.IntValue PLAN_HORIZON_TICKS;
    private static final ForgeConfigSpec.IntValue PLAN_HORIZON_DEPTH;

    private static final ForgeConfigSpec.IntValue TRAVEL_CEILING_MICROS;
    private static final ForgeConfigSpec.DoubleValue FAST_WALK_MULTIPLIER;

    private static final ForgeConfigSpec.IntValue SOLVE_THREADS;

    private static final ForgeConfigSpec.BooleanValue LOG_PLAN_HEARTBEAT;
    private static final ForgeConfigSpec.IntValue HEARTBEAT_CYCLES;

    private static final ForgeConfigSpec.IntValue SCRIPT_ALLOCATION_MIB;
    private static final ForgeConfigSpec.IntValue SCRIPT_CUMULATIVE_MIB;

    private static final ForgeConfigSpec.IntValue MAX_BUILD_CELLS;
    private static final ForgeConfigSpec.BooleanValue SIMPLE_CONSTRUCTION;
    private static final ForgeConfigSpec.LongValue MAX_BLUEPRINT_VOLUME;
    private static final ForgeConfigSpec.IntValue DRAW_SECONDS;
    private static final ForgeConfigSpec.ConfigValue<List<? extends Number>> BUILDING_HASTE;

    private static final ForgeConfigSpec.IntValue SURFACE_SMOOTHING_RADIUS;
    private static final ForgeConfigSpec.DoubleValue SURFACE_CURVATURE_DEGREES;


    public static final ForgeConfigSpec.EnumValue<BuildingScripts> BUILDING_SCRIPTS;

    public static final ForgeConfigSpec SPEC;

    static {

        BUILDER.push("planning");
        MODE = BUILDER
            .comment("How the engine shares out its work.",
                "DEFAULT solves plans on worker threads and gives working out where residents can walk a",
                "time budget per tick that grows and backs off with the server's load; a way nobody has",
                "worked out yet waits until it has been.",
                "SINGLE_THREAD does everything on the server thread and works a way out the moment it is",
                "asked, so every question gets a yes or a no and a run comes out the same twice. Ticks",
                "cost what they cost: meant for tests and for measuring, not for a busy server.")
            .defineEnum("mode", Mode.DEFAULT);
        SOLVE_THREADS = BUILDER
            .comment("How many threads plan in DEFAULT mode. Each colony weaves its plan on one and lays its",
                "routes on another, side by side, so two keep one colony's stages apart; more serve more",
                "colonies at once. 0 picks a quarter of the machine's cores, at least two and at most",
                "four; the server thread wants the rest. SINGLE_THREAD mode ignores it.")
            .defineInRange("solveThreads", 0, 0, 32);
        BUILDER.pop();

        BUILDER.push("perks");
        BUILDING_HASTE = BUILDER
            .comment("What one rank of the builder's quick hands does to the time a placement takes, read",
                "as a multiplier on the base wind-up: the first entry is rank 1, the second rank 2, and so",
                "on. Below 1 is faster, above 1 slower, and a rank past the end of the list counts as no",
                "change at all. Shorten the list to cap how far the perk carries.")
            .<Number>defineList("buildingHaste", List.of(1.0D / 1.1D, 1.0D / 1.2D, 1.0D / 1.35D), HASTE_STEP);
        ASCETIC_APPETITE = BUILDER
            .comment("What one rank of ascetic does to how fast a resident tires, as a multiplier on the",
                "vanilla exhaustion rate. Below 1 means a smaller appetite and fewer meals; above 1 means",
                "a hungrier resident. One entry per rank, and a rank past the end of the list counts as no",
                "change at all.")
            .<Number>defineList("asceticAppetite", List.of(0.90D, 0.80D, 0.70D), HASTE_STEP);
        BUILDER.pop();

        BUILDER.push("labor");
        HAUL_REACH_TICKS = BUILDER
            .comment("Wind-up, in ticks, for a hauler reaching into a container, handing a stack over or",
                "giving goods to a resident who asked for them. The hauler's quick hands scale it. This is",
                "the cost of the exchange itself; walking there is counted separately.")
            .defineInRange("haulReachTicks", 20, 0, 1_200);
        PLAN_HORIZON_TICKS = BUILDER
            .comment("How far ahead, in ticks, the schedule hands out work. Work that could start no sooner",
                "than this is left unassigned until a later plan, when whoever is free by then can take it:",
                "the colony plans again every few seconds, so a route laid further out only ties a resident",
                "to work they would wait on. Work that finishes something a resident has already begun is",
                "laid whatever its start. A resident with fewer than planHorizonDepth pieces of work on their",
                "route is handed work however far off it starts.")
            .defineInRange("planHorizonTicks", 3_000, 200, 1_000_000);
        PLAN_HORIZON_DEPTH = BUILDER
            .comment("How many pieces of work a resident's route holds before planHorizonTicks cuts it: work",
                "is left for a later plan only when it starts past the horizon and the route it would join is",
                "this deep already. A resident short of work - one walking far out to a works - is never left",
                "idle for the horizon's sake.")
            .defineInRange("planHorizonDepth", 8, 0, 10_000);
        BUILDER.pop();

        BUILDER.push("navigation");
        FAST_WALK_MULTIPLIER = BUILDER
            .comment("Walking speed multiplier on blocks tagged folkways_core:fast_walk.")
            .defineInRange("fastWalkMultiplier", 1.3D, 1.0D, 4.0D);
        TRAVEL_CEILING_MICROS = BUILDER
            .comment("Microseconds per tick the whole server may spend working out where residents can",
                "walk and observe, shared between colonies and dimensions. At most half of the time",
                "remaining before the next tick is granted, up to this ceiling.",
                "SINGLE_THREAD mode ignores it: there every question is worked out when it is asked.")
            .defineInRange("travelCeilingMicros", 8_000, 500, 40_000);
        BUILDER.pop();

        BUILDER.push("diagnostics");
        LOG_PLAN_HEARTBEAT = BUILDER
            .comment("Write the per-colony planning and pathfinding heartbeat to the server log. One line",
                "per colony per heartbeat, plus two server-wide lines. Turn it off on a busy server that",
                "does not need the readout; the counters are drained either way, so turning it back on",
                "reports the window since then rather than everything since start.")
            .define("logPlanHeartbeat", true);
        HEARTBEAT_CYCLES = BUILDER
            .comment("Heartbeats come once every this many twenty-tick cycles of simulation.")
            .defineInRange("heartbeatCycles", 10, 1, 600);
        BUILDER.pop();

        BUILDER.push("scripts");
        SCRIPT_ALLOCATION_MIB = BUILDER
            .comment("Per-run pre-allocation budget for guarded Starlark operations, in MiB.")
            .defineInRange("allocationMiB", 64, 1, 512);
        SCRIPT_CUMULATIVE_MIB = BUILDER
            .comment("Per-run cumulative JVM thread allocation limit for scripts and drafts, in MiB.",
                "Folkways Java builtins are excluded. Starlark callbacks from them still count.")
            .defineInRange("cumulativeAllocationMiB", 256, 1, 2048);
        BUILDER.pop();

        BUILDER.push("blueprints");
        SIMPLE_CONSTRUCTION = BUILDER
            .comment("Builders stop upon entering their work area and build in place without access scaffolds.",
                "Materials, tools and work time are unchanged. Read while the work runs; not stored in orders.")
            .define("simpleConstruction", false);
        MAX_BUILD_CELLS = BUILDER
            .comment("Most cells one blueprint or drawn pattern may set, including cells it digs out.",
                "Also caps draft scans and sampled voxel layers, including overlapping layers.")
            .defineInRange("maxBuildCells", 262_144, 1, 4_194_304);
        MAX_BLUEPRINT_VOLUME = BUILDER
            .comment("Maximum bounding-box volume in cells for a blueprint or finished draft.",
                "Bounds the volume walked before occupied cells are counted.")
            .defineInRange("maxBlueprintVolume", 33_554_432L, 1L, 1_073_741_824L);
        DRAW_SECONDS = BUILDER
            .comment("Longest one pattern may take to draw, in seconds, before it is stopped and refused.",
                "Includes both Starlark evaluation and native fitting.")
            .defineInRange("drawSeconds", 30, 1, 3_600);
        BUILDER.pop();

        BUILDER.push("districts");
        SURFACE_SMOOTHING_RADIUS = BUILDER.defineInRange("surfaceSmoothingRadius", 3, 1, 8);
        SURFACE_CURVATURE_DEGREES = BUILDER.defineInRange("surfaceCurvatureDegrees", 30.0D, 0.0D, 180.0D);
        BUILDER.pop();

        BUILDER.push("buildings");
        BUILDING_SCRIPTS = BUILDER.comment("Which building scripts may run: all, server data packs only, or off.")
            .defineEnum("scripts", BuildingScripts.ALL);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private FolkwaysConfig() {
    }

    public enum BuildingScripts {
        ALL, SERVER, OFF
    }

    public static BuildingScripts buildingScripts() {
        return read(BUILDING_SCRIPTS);
    }

    public enum Mode {
        DEFAULT,
        SINGLE_THREAD
    }

    public static Mode mode() {
        return read(MODE);
    }

    public static int solveThreads() {
        int asked = read(SOLVE_THREADS);
        return asked > 0 ? asked
            : net.minecraft.util.Mth.clamp(Runtime.getRuntime().availableProcessors() / 4, 2, 4);
    }

    public static List<? extends Number> asceticAppetite() {
        return read(ASCETIC_APPETITE);
    }

    public static int haulReachTicks() {
        return read(HAUL_REACH_TICKS);
    }

    public static int planHorizonDepth() {
        return read(PLAN_HORIZON_DEPTH);
    }

    public static int planHorizonTicks() {
        return read(PLAN_HORIZON_TICKS);
    }

    public static double fastWalkMultiplier() {
        return read(FAST_WALK_MULTIPLIER);
    }

    public static long travelCeilingMicros() {
        return read(TRAVEL_CEILING_MICROS);
    }

    public static boolean logPlanHeartbeat() {
        return read(LOG_PLAN_HEARTBEAT);
    }

    public static int heartbeatCycles() {
        return read(HEARTBEAT_CYCLES);
    }

    public static long scriptAllocationBytes() {
        return read(SCRIPT_ALLOCATION_MIB) * 1_048_576L;
    }

    public static long scriptCumulativeAllocationBytes() {
        return read(SCRIPT_CUMULATIVE_MIB) * 1_048_576L;
    }

    public static int maxBuildCells() {
        return read(MAX_BUILD_CELLS);
    }

    public static boolean simpleConstruction() {
        return read(SIMPLE_CONSTRUCTION);
    }

    public static long maxBlueprintVolume() {
        return read(MAX_BLUEPRINT_VOLUME);
    }

    public static int drawSeconds() {
        return read(DRAW_SECONDS);
    }

    public static List<? extends Number> buildingHaste() {
        return read(BUILDING_HASTE);
    }

    public static int surfaceSmoothingRadius() {
        return read(SURFACE_SMOOTHING_RADIUS);
    }

    public static double surfaceCurvatureDegrees() {
        return read(SURFACE_CURVATURE_DEGREES);
    }

    private static <T> T read(ForgeConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
