import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

/** The box, in deck coordinates, that the airship assembles from. */
export const BOUNDS = { min: [-45, -3, -17], max: [45, 36, 17] };

/**
 * The sortie's rigid airship, in deck coordinates: +x is the bow and the gondola floor is y=0. A streamlined envelope
 * of ten gas cells rides above a gondola that hangs under its keel. The rooms fill the gondola's middle between a
 * stern crew deck and a bridge, and the burners, nacelles and thruster pods take their drives from the helm.
 */
export const SORTIE_SCENE = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.sortie-zeppelin",
  side: "server",
  timeoutMs: 30_000,
  source: javaTask({
    imports: [
      "dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.Container",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
      "net.minecraft.world.level.block.*",
      "net.minecraft.world.level.block.state.BlockState",
      "net.minecraft.world.level.block.state.properties.*",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var o = (Map<?, ?>) args.value("origin");
var base = new BlockPos(((Number) o.get("x")).intValue(), ((Number) o.get("y")).intValue(), ((Number) o.get("z")).intValue());
SubLevelPhysicsSystem.require(level).setPaused(true);
var placed = new ArrayList<BlockPos>();
java.util.function.BiConsumer<BlockPos, BlockState> put = (p, s) -> { level.setBlock(p, s, 3); placed.add(p.immutable()); };
class Draw {
    void at(int x, int y, int z, BlockState s) { put.accept(base.offset(x, y, z), s); }
    void at(int x, int y, int z, String id) { at(x, y, z, state(id)); }
    void at(int x, int y, int z, Block b) { at(x, y, z, b.defaultBlockState()); }
    /** A face-connected run of cells from one point to another, so a strut stays one piece. */
    void bar(int x0, int y0, int z0, int x1, int y1, int z1, String id) {
        int x = x0, y = y0, z = z0;
        at(x, y, z, id);
        while (x != x1 || y != y1 || z != z1) {
            int dx = x1 - x, dy = y1 - y, dz = z1 - z;
            if (Math.abs(dy) >= Math.abs(dx) && Math.abs(dy) >= Math.abs(dz)) y += Integer.signum(dy);
            else if (Math.abs(dz) >= Math.abs(dx)) z += Integer.signum(dz);
            else x += Integer.signum(dx);
            at(x, y, z, id);
        }
    }
}
var d = new Draw();

// The envelope: a white skin with grey ring frames every eight blocks, a grey spine and waterline girder, and grey
// caps at nose and tail.
for (int x = (int) TAIL; x <= NOSE; x++) {
    double r = radius(x);
    if (r <= 0) continue;
    int reach = (int) Math.ceil(r) + 1;
    for (int y = AXIS - reach; y <= AXIS + reach; y++) for (int z = -reach; z <= reach; z++) {
        if (!inside(x, y, z)) continue;
        // Transverse bulkheads part the gas cells; the two midship cells are also split down the centre line, so
        // the helm can trim the roll by heating one side more than the other.
        boolean bulkhead = Math.floorMod(x, 9) == 0 && Math.abs(x) <= 27 || z == 0 && Math.abs(x) < 9;
        boolean shell = bulkhead || !inside(x + 1, y, z) || !inside(x - 1, y, z) || !inside(x, y + 1, z)
            || !inside(x, y - 1, z) || !inside(x, y, z + 1) || !inside(x, y, z - 1);
        if (!shell) continue;
        int dy = y - AXIS;
        boolean surface = !inside(x, y, z + (z >= 0 ? 1 : -1)) || !inside(x, y + (dy >= 0 ? 1 : -1), z)
            || !inside(x + 1, y, z) || !inside(x - 1, y, z);
        String skin = "aeronautics:white_envelope";
        if (surface && (Math.floorMod(x, 8) == 2 || dy == 0 || z == 0 && dy > 0)) skin = "aeronautics:light_gray_envelope";
        if (x >= NOSE - 1 || x <= TAIL + 1) skin = "aeronautics:light_gray_envelope";
        d.at(x, y, z, skin);
    }
}
// Four cruciform fins at the stern, each a fixed fin with a grey control surface behind it.
for (int x = (int) TAIL; x <= -28; x++) {
    double r = Math.max(0, radius(x));
    double span = Math.min(Math.min(4.5, (-28 - x) * .5), (x - TAIL) + 2.5);
    if (span <= 0) continue;
    for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
        for (int k = 0; k <= (int) Math.ceil(r + span); k++) {
            int y = AXIS + dir[0] * k, z = dir[1] * k;
            if (inside(x, y, z) || k > r + span) continue;
            d.at(x, y, z, x <= TAIL + 2 || k > r + span - 1 ? "aeronautics:light_gray_envelope"
                : "aeronautics:white_envelope");
        }
    }
}
// The keel: an iron girder along the envelope's underside, deepening into a fairing over the gondola.
for (int x = (int) TAIL + 2; x <= NOSE - 2; x++) {
    int bottom = bottom(x);
    if (bottom > AXIS) continue;
    boolean over = x >= -22 && x <= 14;
    for (int z = -1; z <= 1; z++) {
        for (int y = over ? 6 : bottom - 1; y < bottom; y++) {
            if (inside(x, y, z)) continue;
            d.at(x, y, z, "create:industrial_iron_block");
        }
    }
}

// The gondola: a floor at deck height, a flat roof at y=5 and walls round its edge. The rooms take its middle.
int STERN = -22, BOW = 14;
for (int x = STERN; x <= BOW; x++) {
    int half = half(x);
    for (int z = -half; z <= half; z++) {
        boolean edge = Math.abs(z) == half || x == STERN || x == BOW || Math.abs(z) > half(x - 1) || Math.abs(z) > half(x + 1);
        d.at(x, 0, z, edge ? "minecraft:waxed_cut_copper" : "minecraft:spruce_planks");
        d.at(x, 5, z, edge ? "create:industrial_iron_block" : "minecraft:dark_oak_planks");
        if (!edge) continue;
        boolean bridge = x >= 7;
        boolean post = Math.floorMod(x, 4) == 0 && Math.abs(z) == half || x == STERN || x == BOW && Math.abs(z) == half;
        for (int y = 1; y <= 4; y++) {
            String block;
            if (y == 4) block = "minecraft:waxed_cut_copper";
            else if (post) block = "create:industrial_iron_block";
            else if (y == 1) block = bridge ? "create:brass_casing" : "create:industrial_iron_block";
            else block = bridge ? "create:framed_glass" : "create:industrial_iron_window";
            d.at(x, y, z, block);
        }
    }
}
// A stepped keel under the floor, clear of the bays' hatches, tubes and winch basket outboard of it.
for (int x = STERN + 1; x <= BOW - 1; x++) {
    for (int z = -3; z <= 5; z++) {
        if (Math.abs(z - 1) > half(x) - 4) continue;
        boolean inner = z >= -1 && z <= 3 && x > STERN + 2 && x < BOW - 2;
        d.at(x, -1, z, z == -3 || z == 5 ? "minecraft:waxed_cut_copper" : "minecraft:dark_oak_planks");
        if (inner) d.at(x, -2, z, z == 2 || z == 0 ? "minecraft:dark_oak_planks" : "create:industrial_iron_block");
    }
}
// A bulkhead between the crew deck and the rooms, open onto the keel corridor.
for (int z = -8; z <= 8; z++) for (int y = 1; y <= 4; y++) {
    if (z >= 0 && z <= 2 && y <= 3) continue;
    d.at(-11, y, z, y == 4 ? "minecraft:waxed_cut_copper" : "minecraft:dark_oak_planks");
}
// Lamps along the corridor ceiling.
for (int x = -20; x <= 12; x += 4) d.at(x, 4, 1, state("minecraft:lantern").setValue(LanternBlock.HANGING, true));

// The nacelles: an iron body behind each motor, hung on an iron outrigger from the gondola roof and a strut to the
// envelope. The helm fits the motor, clutch and propeller at the axis.
for (int[] n : new int[][] {{6, 1}, {-10, -1}}) for (int side : new int[] {-1, 1}) {
    int ax = n[0], dir = n[1], y = 8, z = 13 * side;
    for (int i = 0; i <= 4; i++) {
        int x = ax - dir * (i + 1);
        boolean tail = i == 4;
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if (tail && (dy != 0 || dz != 0)) continue;
            if (Math.abs(dy) + Math.abs(dz) == 2) continue;
            String block = dy == 1 && dz == 0 ? "minecraft:waxed_cut_copper" : i == 1 && dz == -side && dy == 0
                ? "create:framed_glass" : "create:industrial_iron_block";
            d.at(x, y + dy, z + dz, block);
        }
    }
    // Collars round the motor and clutch, with the terminal's cell under the clutch left free.
    for (int k = 0; k <= 1; k++) {
        int x = ax + dir * k;
        d.at(x, y + 1, z, "create:brass_casing");
        d.at(x, y, z - 1, "create:brass_casing");
        d.at(x, y, z + 1, "create:brass_casing");
        if (k == 0) d.at(x, y - 1, z, "create:brass_casing");
    }
    for (int x : new int[] {ax - dir, ax - dir * 3}) {
        d.bar(x, 5, 8 * side, x, 7, 12 * side, "create:industrial_iron_block");
        d.bar(x, 9, 12 * side, x, 12, 10 * side, "create:industrial_iron_block");
    }
}
// Thruster pods on short pylons under the keel at bow and stern. The bow pod rides high, above the gun's line of
// fire.
for (int[] pod : new int[][] {{34, 6}, {-27, 4}}) {
    int x = pod[0], y = pod[1];
    for (int yy = y; yy < bottom(x) - 1; yy++) d.at(x, yy, 0, "create:industrial_iron_block");
    d.at(x, y - 1, 0, "minecraft:waxed_cut_copper");
    d.at(x - 1, y, 0, "create:industrial_iron_block");
    d.at(x + 1, y, 0, "create:industrial_iron_block");
}

// The crew deck aft: bunks to starboard, a galley and workshop to port.
var members = new ArrayList<Map<String, Integer>>();
java.util.function.Consumer<BlockPos> member = p -> members.add(Map.of("x", p.getX(), "y", p.getY(), "z", p.getZ()));
Block[] beds = {Blocks.RED_BED, Blocks.WHITE_BED, Blocks.YELLOW_BED, Blocks.LIGHT_BLUE_BED};
int bunk = 0;
for (int x : new int[] {-13, -16}) for (int z = 4; z <= 7; z++) {
    var bed = beds[bunk++ % beds.length].defaultBlockState().setValue(BedBlock.FACING, Direction.WEST);
    var foot = base.offset(x, 1, z);
    put.accept(foot, bed);
    put.accept(foot.west(), bed.setValue(BedBlock.PART, BedPart.HEAD));
    member.accept(foot);
}
d.at(-18, 1, 7, "minecraft:barrel");
d.at(-18, 1, 6, "minecraft:barrel");
d.at(-18, 2, 7, "minecraft:barrel");
var supplyAt = base.offset(-17, 1, -7);
put.accept(supplyAt, facing(Blocks.CHEST, Direction.SOUTH)); member.accept(supplyAt);
d.at(-18, 1, -7, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
d.at(-16, 1, -7, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
var tableAt = base.offset(-15, 1, -7); d.at(-15, 1, -7, Blocks.CRAFTING_TABLE); member.accept(tableAt);
var benchAt = base.offset(-14, 1, -7); d.at(-14, 1, -7, Blocks.CRAFTING_TABLE); member.accept(benchAt);
d.at(-13, 1, -7, Blocks.FLETCHING_TABLE);
var smokerAt = base.offset(-12, 1, -7); put.accept(smokerAt, facing(Blocks.SMOKER, Direction.SOUTH)); member.accept(smokerAt);
var kitchenAt = base.offset(-12, 1, -6); put.accept(kitchenAt, facing(Blocks.CHEST, Direction.WEST)); member.accept(kitchenAt);
var breadAt = base.offset(-12, 1, -5); put.accept(breadAt, facing(Blocks.CHEST, Direction.WEST)); member.accept(breadAt);
var planksAt = base.offset(-20, 1, -3); put.accept(planksAt, facing(Blocks.CHEST, Direction.EAST)); member.accept(planksAt);
var partsAt = base.offset(-20, 1, -2); put.accept(partsAt, facing(Blocks.CHEST, Direction.EAST)); member.accept(partsAt);
d.at(-20, 1, -4, Blocks.GRINDSTONE);
put.accept(base.offset(-20, 1, 2), facing(Blocks.BLAST_FURNACE, Direction.EAST));
d.at(-20, 1, 3, Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.NORTH));
d.at(-20, 1, 0, Blocks.CARTOGRAPHY_TABLE);
// The bridge forward: a chart table and lockers under the wrap-round glass. The helm fits the typewriter.
d.at(9, 1, 5, Blocks.CARTOGRAPHY_TABLE);
d.at(10, 1, 5, Blocks.LECTERN);
d.at(12, 1, 6, "create:brass_casing");
d.at(12, 1, 7, "create:brass_casing");
d.at(12, 2, 7, "minecraft:lantern");

var supply = (Container) level.getBlockEntity(supplyAt);
for (int i = 0; i < 8; i++) supply.setItem(i, new ItemStack(Items.OAK_LOG, 64));
supply.setItem(8, new ItemStack(Items.BEEF, 64)); supply.setItem(9, new ItemStack(Items.COAL, 64));
supply.setItem(10, new ItemStack(Items.WHEAT_SEEDS, 64)); supply.setItem(11, new ItemStack(Items.WHEAT_SEEDS, 64));
((Container) level.getBlockEntity(smokerAt)).setItem(1, new ItemStack(Items.COAL, 64));
for (int i = 0; i < 6; i++) ((Container) level.getBlockEntity(breadAt)).setItem(i, new ItemStack(Items.BREAD, 64));
return Sync.stamp(Map.of("ok", true, "members", members, "blocks", placed.size()));
`,
    members: `
static final int AXIS = 17;
static final double R = 11, MID = 6, NOSE = 44, TAIL = -44;

/** The envelope's radius at x: a full bow, a short parallel body and a long tapering tail. */
static double radius(double x) {
    if (x > NOSE || x < TAIL) return -1;
    if (x >= MID) {
        double t = Math.max(0, ((x - MID) / (NOSE - MID + .5) - .15) / .85);
        return R * Math.sqrt(Math.max(0, 1 - t * t));
    }
    double t = Math.max(0, ((MID - x) / (MID - TAIL + .5) - .2) / .8);
    return R * Math.max(0, 1 - t * t);
}

static boolean inside(int x, int y, int z) {
    double r = radius(x);
    double dy = y - AXIS;
    return r > 0 && dy * dy + (double) z * z <= r * r;
}

/** The lowest envelope cell on the centre line at x. */
static int bottom(int x) {
    for (int y = 0; y <= AXIS; y++) if (inside(x, y, 0)) return y;
    return AXIS + 1;
}

/** The gondola's half width: full amidships, drawn in at the stern. */
static int half(int x) {
    if (x < -22 || x > 14) return -1;
    return x >= -18 ? 8 : 8 + (x + 18);
}

static BlockState state(String id) {
    var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    if (block == Blocks.AIR) throw new IllegalStateException("Missing block " + id);
    return block.defaultBlockState();
}

static BlockState facing(Block block, Direction dir) {
    return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
}
`,
  }),
});
