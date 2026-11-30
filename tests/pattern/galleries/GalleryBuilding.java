    // Shared nested task source, inserted by galleryTask before it compiles each gallery.
    static final class GalleryBuilding {
        private static final int SLOPE_Z = -512;
        private static final int TERRAIN_BOTTOM = -12;

        static void slope(net.minecraft.server.level.ServerLevel level, int minX, int minZ,
                int maxX, int maxZ, int baseY) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    int ground = baseY + (x - minX) / 3 + (z >= minZ + (maxZ - minZ) * 2 / 3 ? 3 : 0);
                    for (int y = TERRAIN_BOTTOM; y <= 45; y++) {
                        level.setBlock(new BlockPos(x, y, z),
                            (y < ground ? Blocks.STONE : y == ground ? Blocks.GRASS_BLOCK : Blocks.AIR)
                                .defaultBlockState(), 2);
                    }
                }
            }
        }

        static Map<String, Object> drawSlope(net.minecraft.server.level.ServerLevel level,
                io.github.izakyl.folkways.core.build.draft.Pattern pattern,
                io.github.izakyl.folkways.core.front.api.Settings settings) {
            slope(level, -24, SLOPE_Z - 24, 24, SLOPE_Z + 24, -8);
            var hint = new Hint.Zone(new BlockPos(-12, 1, SLOPE_Z - 12),
                new BlockPos(12, 1, SLOPE_Z + 12));
            var drawn = pattern.drawOn(new Commission(hint, settings, World.of(level), Direction.NORTH, 7L));
            if (!(drawn instanceof Drawn.Ready ready)) {
                return Map.of("refused", drawn.toString());
            }
            for (var cell : ready.draft().cells()) {
                level.setBlock(ready.corner().offset(cell.offset()), cell.state(), 2);
            }
            var size = ready.draft().extent().size();
            return Map.of("corner", List.of(ready.corner().getX(), ready.corner().getY(), ready.corner().getZ()),
                "size", List.of(size.getX(), size.getY(), size.getZ()), "cells", ready.draft().cells().size(),
                "errors", checkSlope(level, ready));
        }

        private static boolean standable(net.minecraft.server.level.ServerLevel level, BlockPos at) {
            return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
        }

        static List<String> checkSlope(net.minecraft.server.level.ServerLevel level, Drawn.Ready ready) {
            var errors = new java.util.ArrayList<String>();
            var bases = new java.util.HashMap<BlockPos, Integer>();
            var floors = new java.util.HashMap<BlockPos, Integer>();
            var doors = new java.util.ArrayList<BlockPos>();
            var baseSurfaces = new java.util.HashMap<BlockPos, Integer>();
            var floorParts = new java.util.HashMap<String, java.util.Set<Integer>>();
            int gardenY = ready.draft().cells().stream()
                .filter(cell -> !cell.state().isAir() && cell.source().role().equals("garden"))
                .mapToInt(cell -> ready.corner().getY() + cell.offset().getY()).min().orElse(Integer.MIN_VALUE);
            boolean raisedDeck = ready.draft().cells().stream().anyMatch(cell -> cell.source().role().equals("pile"));
            for (var cell : ready.draft().cells()) {
                if (cell.state().isAir()) {
                    continue;
                }
                var at = ready.corner().offset(cell.offset());
                var column = new BlockPos(at.getX(), 0, at.getZ());
                String role = cell.source().role();
                if (role.equals("floor") || role.equals("deck")) {
                    floors.merge(column, at.getY(), Math::min);
                    floorParts.computeIfAbsent(cell.source().path(), ignored -> new java.util.HashSet<>())
                        .add(at.getY());
                }
                boolean base = role.equals("base") || role.equals("raised_base")
                    || (role.equals("garden") && at.getY() == gardenY);
                if (base) {
                    baseSurfaces.merge(column, at.getY(), Math::max);
                }
                // Stilt buildings intentionally have an open undercroft; their piles are the foundation.
                if (role.equals("footing") || role.equals("pile") || role.equals("step_support")
                        || (!raisedDeck && (base || role.equals("threshold") || role.equals("entry_step")
                            || role.equals("street_paving")))) {
                    bases.merge(column, at.getY(), Math::max);
                }
                if (cell.state().getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                        && cell.state().getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
                    doors.add(at);
                }
            }
            if (floors.isEmpty()) {
                // Doorless wells and the patterned stave-house base have no separate floor part.
                floors.putAll(baseSurfaces);
            }
            int floorY = floors.values().stream().mapToInt(Integer::intValue).min().orElse(Integer.MIN_VALUE);
            if (!raisedDeck) {
                floors.forEach((column, y) -> {
                    if (y < floorY + 4) {
                        bases.merge(column, y, Math::max);
                    }
                });
            }
            if (bases.isEmpty()) {
                errors.add("No foundation columns");
            }
            int gaps = 0;
            for (var base : bases.entrySet()) {
                var at = base.getKey().above(base.getValue());
                for (int y = at.getY(); y >= TERRAIN_BOTTOM; y--) {
                    var below = new BlockPos(at.getX(), y, at.getZ());
                    if (!standable(level, below)) {
                        if (gaps++ < 5) {
                            errors.add("Unsupported foundation at " + at + ": gap at " + below);
                        }
                        break;
                    }
                }
            }
            if (gaps > 5) {
                errors.add("Unsupported foundation columns: " + gaps);
            }
            if (floors.isEmpty()) {
                errors.add("No ground floor cells");
            } else {
                // Each ground-floor part must be flat, including cells in parts with an upper storey.
                boolean unevenPart = floorParts.values().stream()
                    .anyMatch(ys -> ys.contains(floorY) && ys.size() > 1);
                var groundDoors = doors.stream().filter(at -> at.getY() == floorY + 1).toList();
                if (unevenPart || floors.values().stream().anyMatch(y -> y != floorY && y < floorY + 4)) {
                    errors.add("Ground floor is not level: " + new java.util.TreeSet<>(floors.values()));
                }
                if (!doors.isEmpty() && groundDoors.isEmpty()) {
                    errors.add("No ground-floor door at floor y=" + floorY);
                }
            }
            int doorY = doors.stream().mapToInt(BlockPos::getY).min().orElse(Integer.MIN_VALUE);
            for (var door : doors) {
                if (door.getY() != doorY) {
                    continue;
                }
                if (!standable(level, door.below())) {
                    errors.add("Door at " + door + " has no threshold");
                }
                var outside = door.relative(level.getBlockState(door)
                    .getValue(net.minecraft.world.level.block.DoorBlock.FACING));
                boolean accessible = false;
                for (int step = -1; step <= 1; step++) {
                    var feet = outside.above(step);
                    if (standable(level, feet.below()) && level.getBlockState(feet).isAir()
                            && level.getBlockState(feet.above()).isAir()) {
                        accessible = true;
                        break;
                    }
                }
                if (!accessible) {
                    errors.add("Door at " + door + " has no standable entry within one block at " + outside);
                }
            }
            return errors;
        }

        static void check(net.minecraft.server.level.ServerLevel level,
                io.github.izakyl.folkways.core.build.draft.Pattern pattern,
                io.github.izakyl.folkways.core.front.api.Settings settings,
                io.github.izakyl.folkways.core.build.draft.Drawn.Ready ready, boolean ledger) {
            complete(level, pattern, settings, ready, ledger, false, false);
        }

        static int checkDining(net.minecraft.server.level.ServerLevel level,
                io.github.izakyl.folkways.core.build.draft.Pattern pattern,
                io.github.izakyl.folkways.core.front.api.Settings settings,
                io.github.izakyl.folkways.core.build.draft.Drawn.Ready ready, boolean cookery) {
            return complete(level, pattern, settings, ready, true, cookery, true);
        }

        private static int complete(net.minecraft.server.level.ServerLevel level,
                io.github.izakyl.folkways.core.build.draft.Pattern pattern,
                io.github.izakyl.folkways.core.front.api.Settings settings,
                io.github.izakyl.folkways.core.build.draft.Drawn.Ready ready, boolean ledger, boolean cookery, boolean commission) {
            var colony = io.github.izakyl.folkways.core.colony.api.Colonies.mint(level.getServer());
            try {
                if (commission) {
                    var blueprint = io.github.izakyl.folkways.core.build.StructureNbt.toBlueprint(
                        io.github.izakyl.folkways.core.build.draft.DraftTemplate.of(ready,
                            net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion()),
                        level.registryAccess(), java.util.UUID.randomUUID(), "Gallery", level.getGameTime(),
                        io.github.izakyl.folkways.core.build.StructureNbt.AirMeaning.EXCAVATE, 1000000).orElseThrow();
                    if (!blueprint.missing().equals(ready.missing())
                            || (!cookery && blueprint.unloaded().isEmpty())
                            || !io.github.izakyl.folkways.core.build.BuildOrders.fileOnce(colony, level,
                                blueprint.confirm(level),
                                io.github.izakyl.folkways.core.world.api.WorldPos.of(level, ready.corner()))) {
                        throw new AssertionError("Tavern drawing could not be commissioned with its missing cells");
                    }
                }
                var building = new io.github.izakyl.folkways.core.build.Building(java.util.UUID.randomUUID(),
                    "pattern:" + pattern.id(),
                    io.github.izakyl.folkways.core.build.draft.Chosen.of(pattern.knobs(), settings).save(),
                    "Gallery", io.github.izakyl.folkways.core.world.api.WorldPos.of(level, ready.corner()),
                    net.minecraft.core.Direction.NORTH,
                    ready.draft().cells().stream().map(cell -> ready.corner().offset(cell.offset())).toList(),
                    io.github.izakyl.folkways.core.build.Marks.of(ready.draft()).moved(ready.corner()),
                    level.getGameTime());
                io.github.izakyl.folkways.core.build.Buildings.completed(colony, building);
                var record = io.github.izakyl.folkways.core.build.Buildings.all(colony).stream()
                    .filter(one -> one.id().equals(building.id())).findFirst().orElseThrow();
                if (!record.problems().isEmpty() || (ledger && record.ledger().isEmpty())) {
                    throw new AssertionError(pattern.id() + ": problems=" + record.problems()
                        + ", ledger=" + record.ledger());
                }
                if (cookery) {
                    return recognized(level, colony);
                }
                return 0;
            } finally {
                colony.raze();
            }
        }

        private static int recognized(net.minecraft.server.level.ServerLevel level,
                io.github.izakyl.folkways.core.colony.api.Colony colony) {
            try {
                Class<?> living = Class.forName("io.github.izakyl.folkways.vanilla.person.living.LivingPresence");
                var livingConstructor = living.getDeclaredConstructor(
                    io.github.izakyl.folkways.core.colony.api.Colony.class);
                livingConstructor.setAccessible(true);
                Class<?> dining = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Dining");
                var constructor = dining.getDeclaredConstructor(
                    io.github.izakyl.folkways.core.colony.api.Colony.class, living);
                constructor.setAccessible(true);
                var instance = constructor.newInstance(colony, livingConstructor.newInstance(colony));
                var refresh = dining.getDeclaredMethod("refresh", net.minecraft.server.MinecraftServer.class);
                refresh.setAccessible(true);
                var field = dining.getDeclaredField("tables");
                field.setAccessible(true);
                var clear = dining.getDeclaredMethod("clear");
                clear.setAccessible(true);
                try {
                    refresh.invoke(instance, level.getServer());
                    int count = ((java.util.List<?>) field.get(instance)).size();
                    if (count == 0) {
                        throw new AssertionError("No dining tables recognized in the registered hall");
                    }
                    return count;
                } finally {
                    clear.invoke(instance);
                }
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
    }
