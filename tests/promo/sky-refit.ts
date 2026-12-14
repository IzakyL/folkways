// Alternate fittings for the sortie. All dimensions are relative to the common airship deck.
// Keep the helm at (-14,6,0), the bow lockers and the five starboard boarding lanes clear.
export const REFIT = `
class Refit {
    final Block bronze = modded("createbigcannons:bronze_block", Blocks.WAXED_COPPER_BLOCK);
    final Block iron = modded("createbigcannons:cast_iron_block", Blocks.POLISHED_BLACKSTONE);
    final Block trim = modded("create:brass_casing", Blocks.BAMBOO_PLANKS);
    final Block glass = modded("create:industrial_iron_window", Blocks.LIGHT_BLUE_STAINED_GLASS);
    final Block blue = Blocks.WAXED_OXIDIZED_CUT_COPPER;
    final Block red = Blocks.RED_WOOL;
    final Block ivory = Blocks.SMOOTH_SANDSTONE;
    final Block lamp = Blocks.OCHRE_FROGLIGHT;

    void place(int x, int y, int z, Block block) {
        set.accept(base.offset(x, y, z), block);
    }

    void cap(int x, int y, int z, Direction toward) {
        put.accept(base.offset(x, y, z), facing(Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS, toward));
    }

    void hull() {
        for (int x = -22; x <= 26; x++) {
            for (int depth = 0; depth <= 6; depth++) {
                int half = hw.applyAsInt(x, depth);
                if (half < 0) continue;
                int inner = Math.max(0, Math.min(half, hw.applyAsInt(x + 1, depth) + 1));
                for (int z = inner; z <= half; z++) {
                    boolean rib = Math.floorMod(x, 6) == 0;
                    boolean port = depth == 2 && x % 4 == 0 && Math.abs(x) < 18;
                    Block belt = switch (depth) {
                        case 0 -> rib ? trim : blue;
                        case 1 -> rib ? bronze : ivory;
                        case 2 -> port ? glass : iron;
                        case 3 -> rib ? bronze : red;
                        case 4 -> blue;
                        default -> rib ? Blocks.DARK_OAK_PLANKS : Blocks.STRIPPED_SPRUCE_WOOD;
                    };
                    for (int side : new int[]{-1, 1}) place(x, -depth, z * side, belt);
                }
            }
        }
        // An ivory inlay runs the length of the catwalk. Copper arrows lead to the boarding lanes.
        for (int x = -12; x <= 16; x++) {
            place(x, 0, -3, x % 4 == 0 ? lamp : Blocks.STRIPPED_BIRCH_WOOD);
            place(x, 0, 1, x % 4 == 0 ? trim : Blocks.STRIPPED_BIRCH_WOOD);
            if (x % 5 == 0) {
                place(x, 0, -1, ivory);
                place(x - 1, 0, -2, ivory);
                place(x - 1, 0, 0, ivory);
            }
        }
        for (int x = -6; x <= 8; x++) {
            place(x, 0, 7, Math.floorMod(x, 3) == 1 ? Blocks.WAXED_CUT_COPPER : iron);
            if (Math.floorMod(x, 3) == 1) place(x, 0, 8, lamp);
        }
    }

    void bridge() {
        // Wrapping glass gallery aft, with an open forward balcony for the pilot.
        for (int x = -22; x <= -13; x++) {
            for (int side : new int[]{-1, 1}) {
                int z = side * 7;
                boolean beam = Math.floorMod(x, 3) == 2 || x == -22 || x == -13;
                place(x, 1, z, blue);
                for (int y = 2; y <= 3; y++) place(x, y, z, beam ? trim : glass);
                place(x, 4, z, ivory);
                place(x, 5, z, blue);
                cap(x, 4, z + side, side > 0 ? Direction.NORTH : Direction.SOUTH);
                if (beam) {
                    place(x, 3, z + side, bronze);
                    place(x, 2, z + side, lamp);
                }
            }
        }
        for (int x = -22; x <= -17; x++) {
            for (int z = -5; z <= 5; z++) {
                boolean edge = Math.abs(z) == 5 || x == -22 || x == -17;
                boolean post = Math.abs(z) == 5 && (x == -22 || x == -17);
                if (edge && (x != -17 || Math.abs(z) > 1)) {
                    place(x, 6, z, post ? bronze : ivory);
                    for (int y = 7; y <= 8; y++) place(x, y, z, post ? trim : glass);
                }
                place(x, 9, z, edge ? blue : Math.abs(z) <= 1 ? glass : Blocks.WAXED_WEATHERED_CUT_COPPER);
            }
        }
        for (int side : new int[]{-1, 1}) {
            for (int x = -22; x <= -17; x++) cap(x, 9, side * 6, side > 0 ? Direction.NORTH : Direction.SOUTH);
            place(-21, 7, side * 4, lamp);
            place(-21, 6, side * 4, trim);
            place(-14, 6, side * 3, bronze);
            place(-14, 7, side * 3, Blocks.LANTERN);
            // A pair of swept fins behind the bridge.
            for (int i = 0; i <= 5; i++) {
                int x = -20 - i;
                int bottom = i < 3 ? 5 : i + 2;
                int z = side * 7;
                for (int y = bottom; y <= Math.min(9, 6 + i); y++) {
                    place(x, y, z, y == bottom ? blue : i == 3 ? ivory : red);
                }
            }
        }
        for (int z = -6; z <= 6; z++) {
            if (Math.abs(z) <= 1) continue;
            place(-13, 4, z, ivory);
            place(-13, 5, z, blue);
            if (Math.abs(z) == 2) place(-13, 3, z, lamp);
        }
    }

    void workshop() {
        // Open trusses and glazed roof lights above the existing workbenches and galley.
        for (int x = -11; x <= 9; x++) {
            for (int z = -7; z <= -4; z++) {
                place(x, z == -7 ? 5 : 4, z, Blocks.AIR);
                if (z == -4) cap(x, 4, z, Direction.NORTH);
                else if (z == -7) cap(x, 4, z, Direction.SOUTH);
                else place(x, 5, z, (x + 11) % 5 == 0 ? bronze : glass);
            }
            if ((x + 11) % 5 == 0) {
                for (int y = 1; y <= 3; y++) place(x, y, -4, y == 3 ? lamp : trim);
                for (int z = -6; z <= -5; z++) place(x, 4, z, iron);
            }
        }
        // Twin red funnels. Campfires stay open to the sky, with smoke emerging above the black collars.
        for (int x : new int[]{-8, 6}) {
            for (int y = 5; y <= 9; y++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (Math.abs(dx) + Math.abs(dz) > 1 && y != 5) continue;
                        Block band = y == 5 ? bronze : y == 7 ? ivory : y == 9 ? iron : red;
                        place(x + dx, y, -6 + dz, band);
                    }
                }
            }
            place(x, 9, -6, Blocks.CAMPFIRE);
        }
        // Two independently driven gear trains. Face their working sides toward the starboard platform.
        for (int sign : new int[]{-1, 1}) {
            int x = sign * 7;
            for (int dx = -2; dx <= 2; dx++) {
                place(x + dx, 1, 3, blue);
                place(x + dx, 1, 4, Math.abs(dx) == 2 ? trim : iron);
                place(x + dx, 2, 3, trim);
                place(x + dx, 3, 3, Blocks.STRIPPED_DARK_OAK_WOOD);
                place(x + dx, 4, 3, Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB);
            }
            place(x + 2 * sign, 3, 4, lamp);
            place(x + 2 * sign, 2, 4, bronze);
            place(x + 3 * sign, 1, 3, Blocks.BARREL);
            place(x + 3 * sign, 2, 3, Blocks.BARREL);
            put.accept(base.offset(x, 2, 3), pointing(motor, Direction.SOUTH));
            put.accept(base.offset(x, 2, 4), modded("create:large_cogwheel", Blocks.AIR)
                .defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
            for (int i = 1; i <= 2; i++) {
                put.accept(base.offset(x - sign * i, 3, 4), modded("create:cogwheel", Blocks.AIR)
                    .defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
            }
        }
    }

    // Non-interactive miniature for the match cut. Only coloured building blocks.
    void sculpture() {
        for (int x = 19; x <= 23; x++) {
            for (int z = -2; z <= 2; z++) {
                if (z == 2 || Math.abs(x - 21) + Math.abs(z) > 3) continue;
                place(x, 3, z, iron);
                place(x, 4, z, blue);
                place(x, 5, z, Math.abs(z) == 2 ? trim : ivory);
                if (Math.abs(x - 21) + Math.abs(z) < 3) place(x, 6, z, blue);
            }
        }
        for (int x : new int[]{20, 22}) {
            for (int z = 2; z <= 8; z++) place(x, 5, z, z == 3 || z == 7 ? bronze : iron);
            place(x, 6, 1, lamp);
        }
    }

    void bow() {
        for (int side : new int[]{-1, 1}) {
            for (int x = 18; x <= 26; x++) {
                int w = hw.applyAsInt(x, 0);
                for (int z = Math.max(2, hw.applyAsInt(x + 1, 0) + 1); z < w; z++) {
                    place(x, 2, side * z, ivory);
                }
                place(x, 2, side * w, blue);
                place(x, 1, side * w, x % 3 == 0 ? trim : red);
            }
            for (int x = 19; x <= 22; x++) {
                place(x, 3, side * 4, x == 19 ? trim : iron);
                place(x, 4, side * 4, x == 19 ? lamp : bronze);
            }
            place(19, 5, side * 4, side > 0 ? Blocks.LIME_STAINED_GLASS : Blocks.RED_STAINED_GLASS);
            place(19, 6, side * 4, Blocks.LIGHTNING_ROD);
            for (int i = 0; i <= 5; i++) {
                int x = 29 - i;
                int y = 3 + i / 2;
                int z = (1 + i) * side;
                place(x, y, z, blue);
                place(x, y, z - side, ivory);
                place(x - 1, y, z, red);
                if (i % 2 == 0 && i > 0) place(x, y - 1, z - side, trim);
            }
        }
        // Keel rises to meet a brass-capped bowsprit and its navigation lamp.
        for (int x = 26; x <= 33; x++) {
            int y = 2 + (x - 26) / 3;
            place(x, y, 0, x % 3 == 0 ? trim : blue);
            place(x, y - 1, 0, bronze);
        }
        place(34, 4, 0, lamp);
        put.accept(base.offset(35, 4, 0), pointing(Blocks.LIGHTNING_ROD, Direction.EAST));
    }
}
var refit = new Refit();
refit.hull();
refit.bridge();
refit.workshop();
refit.bow();
refit.sculpture();
`;
