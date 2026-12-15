package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.GhostRecipes;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.front.api.ZoneRing;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyPath;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviewPacket;
import io.github.izakyl.folkways.core.front.engine.net.Placards;
import io.github.izakyl.folkways.core.front.engine.net.RequestColonyOverviewPacket;
import io.github.izakyl.folkways.core.front.engine.net.ZoneSnapshot;
import io.github.izakyl.folkways.core.front.ui.UiRegistrations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ColonyHighlightState {
    private static final int REQUEST_INTERVAL_TICKS = 40;
    private static final double OUTLINE_RANGE = 160.0D;
    private static final double FILL_RANGE = 128.0D;
    private static final float ZONE_FILL = 0.12F;
    private static final double CARD_RANGE = 128.0D;
    private static final float CARD_SCALE = 0.025F;
    /**
     * From above, how much a card grows for each block it stands from the camera at the least, so its words stay as
     * tall as a resident's card's near the camera, about eight pixels of the interface, however far it is pulled back.
     */
    private static final float SCALE_PER_BLOCK = 0.0029F;
    private static final double CARD_HEAD_ROOM = 0.6D;
    private static final double PATH_HEAD_ROOM = 1.8D;
    private static final double PLACARD_RANGE = 160.0D;
    static final float[] PLACARD_RGB = {0.98F, 0.74F, 0.30F};
    private static final float PLACARD_FILL = 0.30F;
    static final float RIBBON_FILL = 0.45F;
    private static final double RIBBON_HEIGHT = 0.12D;
    private static final double MEMBER_RANGE = 48.0D;
    private static final double MEMBER_RANGE_SQR = MEMBER_RANGE * MEMBER_RANGE;
    private static final long PING_WINDOW_MS = 5000L;
    private static final float SATURATION = 0.62F;
    private static final float VALUE = 0.92F;

    private static List<Ghost> owedGhosts = List.of();
    private static final GhostRenderer OWED = new GhostRenderer();
    private static final List<BlockPos> MEMBERS = new ArrayList<>();
    private static final List<ZoneSnapshot> ZONES = new ArrayList<>();
    private static final Map<UUID, List<Line>> NOTES = new HashMap<>();
    /** What each thing's card says while it is worked, from above in control mode. */
    private static final Map<UUID, List<Line>> CONTROL_NOTES = new HashMap<>();
    /** The facilities whose cards say what is wrong with them, which are worn in the player's own eyes too. */
    private static final java.util.Set<UUID> WARNS = new java.util.HashSet<>();
    private static final Map<UUID, BlockPos> SITES = new HashMap<>();
    /** Where a facility's card stands from its site's lower corner, when the facility says so. */
    private static final Map<UUID, Vec3> STANDS = new HashMap<>();
    private static final Map<UUID, Vec3> CONTROL_STANDS = new HashMap<>();
    /** The building or ship each facility stands in, whose readings fold into one card from above. */
    private static final Map<UUID, Placards.Group> GROUPS = new HashMap<>();
    private static final List<Placard> PLACARDS = new ArrayList<>();
    // How many zone outlines the last world frame drew, read by what checks the overlays reach the screen.
    private static int outlinesDrawn;
    private static UUID activeColonyId;
    private static int requestCooldown;
    private static boolean recipesNeeded = true;
    private static final long CONFLICTS_MS = 60_000L;
    private static List<BlockPos> conflicts = List.of();
    private static long conflictsUntilMs;
    private static BlockPos pinged;
    private static long pingUntilMs;

    static {
    }

    private ColonyHighlightState() {
    }

    public static void handleColonyOverview(ColonyOverviewPacket packet) {
        recipesNeeded = false;
        PathSelection.overview(packet.paths());
        MEMBERS.clear();
        MEMBERS.addAll(packet.members());
        ZONES.clear();
        ZONES.addAll(packet.zones());
        Level level = Minecraft.getInstance().level;
        if (level != null) {
            owedGhosts = packet.ghosts();
            GhostRecipes.accept(packet.recipes(),
                packet.placards().stream().map(Placard::id).toList());
            OWED.show(level, GhostRecipes.show(level, owedGhosts));
        }
        NOTES.clear();
        CONTROL_NOTES.clear();
        WARNS.clear();
        SITES.clear();
        STANDS.clear();
        CONTROL_STANDS.clear();
        GROUPS.clear();
        packet.notes().forEach(note -> {
            note.group().ifPresent(group -> GROUPS.put(note.id(), group));
            NOTES.put(note.id(), note.build());
            CONTROL_NOTES.put(note.id(), note.control());
            if (note.warns()) {
                WARNS.add(note.id());
            }
            SITES.put(note.id(), note.site());
            note.at().ifPresent(at -> STANDS.put(note.id(), at.subtract(Vec3.atLowerCornerOf(note.site()))));
            note.controlAt().ifPresent(at -> CONTROL_STANDS.put(note.id(),
                at.subtract(Vec3.atLowerCornerOf(note.site()))));
        });
        PLACARDS.clear();
        PLACARDS.addAll(packet.placards());
    }

    /**
     * Marks in red what a shape being handed over would affect, while its inspector lists them; an empty list clears
     * them. They fade on their own after a while, should the inspector go without saying so.
     */
    public static void conflicts(List<BlockPos> at) {
        conflicts = List.copyOf(at);
        conflictsUntilMs = Util.getMillis() + CONFLICTS_MS;
    }

    private static List<BlockPos> conflicts() {
        return Util.getMillis() <= conflictsUntilMs ? conflicts : List.of();
    }

    public static void pingBlock(BlockPos pos) {
        pinged = pos.immutable();
        pingUntilMs = Util.getMillis() + PING_WINDOW_MS;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null && minecraft.player != null) {
            minecraft.player.closeContainer();
        }
        Overhead.lookAt(Vec3.atCenterOf(pos));
    }

    // The blocks the colony held when the server last told, each by the cell it is held under.
    public static List<BlockPos> members() {
        return List.copyOf(MEMBERS);
    }

    public static List<ZoneSnapshot> zones() {
        return List.copyOf(ZONES);
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            reset();
            return;
        }

        UUID colonyId = shownColonyId(minecraft.player);
        if (colonyId == null) {
            reset();
            return;
        }

        if (!colonyId.equals(activeColonyId)) {
            activeColonyId = colonyId;
            MEMBERS.clear();
            ZONES.clear();
            PathSelection.overview(List.of());
            OWED.clear();
            owedGhosts = List.of();
            GhostRecipes.clear();
            NOTES.clear();
            SITES.clear();
            STANDS.clear();
            CONTROL_STANDS.clear();
            PLACARDS.clear();
            recipesNeeded = true;
            requestCooldown = 0;
        }

        OWED.show(minecraft.level, GhostRecipes.show(minecraft.level, owedGhosts));
        if (requestCooldown <= 0 && minecraft.getConnection() != null) {
            requestCooldown = REQUEST_INTERVAL_TICKS;
            PacketDistributor.sendToServer(new RequestColonyOverviewPacket(colonyId, recipesNeeded,
                GhostRecipes.unavailable()));
        } else {
            requestCooldown--;
        }
    }

    /** Queues the colony's cards, ahead of {@link #render}: they go down before the fills that would hide them. */
    public static void queueCards(RenderLevelStageEvent event) {
        Minecraft minecraft = shown(event);
        if (minecraft != null) {
            queueCards(minecraft, event.getCamera().getPosition(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }

    // The fills write depth: a card drawn after them behind a zone's face failed the depth test and was gone, or
    // cut in half where it crossed the face. Drawn after the cards, a face only tints what it stands in front of.
    public static void render(RenderLevelStageEvent event) {
        Minecraft minecraft = shown(event);
        if (minecraft == null) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Level level = minecraft.level;

        boolean works = Layer.WORKS.shown();
        if (works) {
            OWED.drawModels(level, camera, partialTick);
        }

        VertexConsumer fills = ModeOverlays.vertices(
            buffers.getBuffer(RenderType.debugFilledBox()), OverheadTools.BUILD);
        drawZoneFills(level, poseStack, fills, camera, partialTick);
        drawPlacardFills(level, poseStack, fills, camera, partialTick);
        if (works) {
            OWED.drawFills(level, poseStack, fills, partialTick);
        }
        buffers.endBatch(RenderType.debugFilledBox());

        VertexConsumer lines = ModeOverlays.vertices(
            buffers.getBuffer(RenderType.lines()), OverheadTools.BUILD);
        // The blocks the colony holds are what the book's point toggles: they are marked only with it in hand.
        if (heldColonyId(minecraft.player) != null && (!Overhead.on() || Lens.general())) {
            drawMemberBoxes(level, poseStack, lines, camera, partialTick);
        }
        drawZoneOutlines(level, poseStack, lines, camera, partialTick);
        drawPlacardOutlines(level, poseStack, lines, camera, partialTick);
        if (works) {
            OWED.drawOutlines(level, poseStack, lines, partialTick);
        }
        for (BlockPos conflict : !Overhead.on() || Lens.general() ? conflicts() : List.<BlockPos>of()) {
            Placed.at(level, conflict, partialTick).enter(poseStack);
            LevelRenderer.renderLineBox(poseStack, lines, new AABB(BlockPos.ZERO).inflate(0.08D),
                1.0F, 0.25F, 0.2F, 1.0F);
            poseStack.popPose();
        }
        BlockPos pointed = pingedBlock();
        if (pointed != null && (!Overhead.on() || Lens.general())) {
            Placed.at(level, pointed, partialTick).enter(poseStack);
            LevelRenderer.renderLineBox(poseStack, lines, new AABB(BlockPos.ZERO).inflate(0.05D),
                1.0F, 1.0F, 1.0F, 1.0F);
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.lines());

        poseStack.popPose();
        buffers.endBatch();
    }

    public static int outlinesDrawn() {
        return outlinesDrawn;
    }

    private static Minecraft shown(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            // A frame that draws nothing of the colony draws no outlines either.
            outlinesDrawn = 0;
        }
        // The districts lens draws only its own markings: the colony's zones, placards and cards stay hidden under it.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
            || (Overhead.on() && Lens.shows(io.github.izakyl.folkways.core.build.district.DistrictContent.TOOL))
            || (MEMBERS.isEmpty() && ZONES.isEmpty() && OWED.isEmpty() && PLACARDS.isEmpty()
                && NOTES.isEmpty() && pingedBlock() == null && conflicts().isEmpty())) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || shownColonyId(minecraft.player) == null) {
            return null;
        }
        return minecraft;
    }

    private static void drawZoneFills(Level level, PoseStack poseStack, VertexConsumer fills, Vec3 viewer,
            float partialTick) {
        for (ZoneSnapshot zone : ZONES) {
            if (!Layer.zone(zone.delegation()) || !ZoneSelection.highlighted(zone.id())) {
                continue;
            }
            Placed placed = Placed.at(level, zone.min(), partialTick);
            AABB box = localBoxOf(zone);
            if (Math.sqrt(placed.point(box.getCenter()).distanceToSqr(viewer)) > FILL_RANGE) {
                continue;
            }
            float[] rgb = shaded(colorOf(zone), zone.id());
            placed.enter(poseStack);
            // Only the ground a zone stands on is tinted, and only the zone aimed at or picked: a box filled to
            // its top hung a pane in front of every building the colony holds.
            double floor = box.minY + groundLift(level, zone);
            LevelRenderer.addChainedFilledBoxVertices(poseStack, fills, box.minX - 0.02D, floor + 0.01D,
                box.minZ - 0.02D, box.maxX + 0.02D, floor + 0.03D, box.maxZ + 0.02D,
                rgb[0], rgb[1], rgb[2], ZONE_FILL);
            poseStack.popPose();
        }
    }

    private static void drawMemberBoxes(Level level, PoseStack poseStack, VertexConsumer lines,
            Vec3 viewer, float partialTick) {
        for (BlockPos pos : MEMBERS) {
            Placed placed = Placed.at(level, pos, partialTick);
            if (placed.centre().distanceToSqr(viewer) > MEMBER_RANGE_SQR) {
                continue;
            }
            placed.enter(poseStack);
            LevelRenderer.renderLineBox(poseStack, lines,
                memberBox(level, pos).move(-pos.getX(), -pos.getY(), -pos.getZ()).inflate(0.02D),
                0.30F, 0.60F, 0.95F, 1.0F);
            poseStack.popPose();
        }
    }

    private static AABB memberBox(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return UiRegistrations.partner(level, pos, state)
            .map(other -> shapeBox(level, state, pos).minmax(shapeBox(level, level.getBlockState(other), other)))
            .orElseGet(() -> new AABB(pos));
    }

    private static AABB shapeBox(BlockGetter level, BlockState state, BlockPos pos) {
        VoxelShape shape = state.getShape(level, pos);
        return shape.isEmpty()
            ? new AABB(pos)
            : shape.bounds().move(pos.getX(), pos.getY(), pos.getZ());
    }

    private static void drawZoneOutlines(Level level, PoseStack poseStack, VertexConsumer lines, Vec3 viewer,
            float partialTick) {
        outlinesDrawn = 0;
        for (ZoneSnapshot zone : ZONES) {
            if (!Layer.zone(zone.delegation())) {
                continue;
            }
            Placed placed = Placed.at(level, zone.min(), partialTick);
            AABB box = localBoxOf(zone);
            double distance = Math.sqrt(placed.point(box.getCenter()).distanceToSqr(viewer));
            if (distance > OUTLINE_RANGE) {
                continue;
            }
            float[] rgb = shaded(colorOf(zone), zone.id());
            float alpha = (float) Math.max(0.35D, 1.0D - distance / OUTLINE_RANGE);
            placed.enter(poseStack);
            boolean highlighted = ZoneSelection.highlighted(zone.id());
            if (highlighted) {
                LevelRenderer.renderLineBox(poseStack, lines, box.inflate(0.02D),
                    rgb[0], rgb[1], rgb[2], alpha);
            } else {
                footprint(poseStack, lines, box.inflate(0.02D, 0.0D, 0.02D), groundLift(level, zone), rgb, alpha);
            }
            outlinesDrawn++;
            if (highlighted) {
                for (ZoneRing ring : zone.rings()) {
                    drawRing(poseStack, lines, ring, zone.min(), rgb);
                }
            }
            poseStack.popPose();
        }
    }

    /**
     * How far over a zone's lowest row the ground beside it stands: a zone whose lowest row is the ground itself, a
     * road or a footing laid in it, is outlined on top of that row rather than buried under the ground around it.
     */
    private static double groundLift(Level level, ZoneSnapshot zone) {
        BlockPos beside = zone.min().offset(-1, 0, -1);
        return level.isLoaded(beside) && !level.getBlockState(beside).getCollisionShape(level, beside).isEmpty()
            ? 1.0D : 0.0D;
    }

    /** The rectangle a zone stands on, just over its floor: what marks a zone that is not aimed at or picked. */
    private static void footprint(PoseStack stack, VertexConsumer lines, AABB box, double lift, float[] rgb,
            float alpha) {
        float y = (float) (box.minY + lift + 0.02D);
        float[][] corners = {{(float) box.minX, (float) box.minZ}, {(float) box.maxX, (float) box.minZ},
            {(float) box.maxX, (float) box.maxZ}, {(float) box.minX, (float) box.maxZ}};
        for (int i = 0; i < 4; i++) {
            float[] from = corners[i];
            float[] to = corners[(i + 1) % 4];
            float dx = to[0] - from[0];
            float dz = to[1] - from[1];
            float length = (float) Math.sqrt(dx * dx + dz * dz);
            if (length == 0.0F) {
                continue;
            }
            lines.addVertex(stack.last().pose(), from[0], y, from[1]).setColor(rgb[0], rgb[1], rgb[2], alpha)
                .setNormal(stack.last(), dx / length, 0.0F, dz / length);
            lines.addVertex(stack.last().pose(), to[0], y, to[1]).setColor(rgb[0], rgb[1], rgb[2], alpha)
                .setNormal(stack.last(), dx / length, 0.0F, dz / length);
        }
    }

    private static void drawRing(PoseStack stack, VertexConsumer lines, ZoneRing ring, BlockPos origin, float[] rgb) {
        if (!Double.isFinite(ring.radius()) || ring.radius() <= 0 || ring.radius() > 256) {
            return;
        }
        Vec3 centre = Vec3.atBottomCenterOf(ring.centre().subtract(origin)).add(0, .08, 0);
        for (int step = 0; step < 96; step++) {
            double first = step * Math.PI * 2 / 96;
            double second = (step + 1) * Math.PI * 2 / 96;
            Vec3 from = centre.add(Math.cos(first) * ring.radius(), 0, Math.sin(first) * ring.radius());
            Vec3 to = centre.add(Math.cos(second) * ring.radius(), 0, Math.sin(second) * ring.radius());
            Vec3 normal = to.subtract(from).normalize();
            lines.addVertex(stack.last().pose(), (float) from.x, (float) from.y, (float) from.z)
                .setColor(rgb[0], rgb[1], rgb[2], .8F)
                .setNormal(stack.last(), (float) normal.x, (float) normal.y, (float) normal.z);
            lines.addVertex(stack.last().pose(), (float) to.x, (float) to.y, (float) to.z)
                .setColor(rgb[0], rgb[1], rgb[2], .8F)
                .setNormal(stack.last(), (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    private static float[] shaded(float[] rgb, UUID id) {
        float factor = (id.getLeastSignificantBits() & 1L) == 0L ? 1.0F : 0.72F;
        return new float[] {rgb[0] * factor, rgb[1] * factor, rgb[2] * factor};
    }

    private static void drawPlacardFills(Level level, PoseStack poseStack, VertexConsumer fills,
            Vec3 camera, float partialTick) {
        for (Placard placard : Layer.WORKS.shown() ? PLACARDS : List.<Placard>of()) {
            switch (placard.outline()) {
                case Placard.Outline.Box box -> {
                    AABB bounds = AABB.encapsulatingFullBlocks(box.min(), box.max());
                    if (shownCentre(level, box.min(), bounds).distanceTo(camera) <= PLACARD_RANGE) {
                        Placed.drawAt(level, poseStack, box.min(), partialTick, () ->
                            LevelRenderer.addChainedFilledBoxVertices(poseStack, fills, bounds.minX, bounds.minY + 0.02D,
                                bounds.minZ, bounds.maxX, bounds.minY + RIBBON_HEIGHT, bounds.maxZ,
                                PLACARD_RGB[0], PLACARD_RGB[1], PLACARD_RGB[2], PLACARD_FILL));
                    }
                }
                case Placard.Outline.Path path -> {
                    for (BlockPos cell : ribbon(level, path.points())) {
                        if (Placed.at(level, cell, partialTick).centre().distanceTo(camera) > PLACARD_RANGE) {
                            continue;
                        }
                        ribbonCell(level, poseStack, fills, cell, PLACARD_RGB, RIBBON_FILL, partialTick);
                    }
                }
            }
        }
    }

    // Where the middle of a box kept in storage around its corner shows.
    private static Vec3 shownCentre(Level level, BlockPos corner, AABB bounds) {
        return Placed.at(level, corner, 1.0F).point(bounds.getCenter().subtract(Vec3.atLowerCornerOf(corner)));
    }

    static void ribbonCell(Level level, PoseStack poseStack, VertexConsumer fills, BlockPos cell,
            float[] rgb, float alpha, float partialTick) {
        double floor = floorOf(level, cell);
        Placed.drawAt(level, poseStack, cell, partialTick, () ->
            LevelRenderer.addChainedFilledBoxVertices(poseStack, fills, cell.getX(), floor + 0.02D,
                cell.getZ(), cell.getX() + 1.0D, floor + RIBBON_HEIGHT, cell.getZ() + 1.0D,
                rgb[0], rgb[1], rgb[2], alpha));
    }

    /** The middle of a ribbon's top face over a cell, where a line along the ribbon shows above the ground. */
    static Vec3 surface(BlockGetter level, BlockPos cell) {
        return new Vec3(cell.getX() + 0.5D, floorOf(level, cell) + RIBBON_HEIGHT, cell.getZ() + 0.5D);
    }

    private static double floorOf(BlockGetter level, BlockPos cell) {
        return level.getBlockState(cell).isAir() ? cell.getY() : cell.getY() + 1.0D;
    }

    // A stretch between points on different ships, or between a ship and the ground, is no ribbon: their cells
    // are kept millions of blocks apart, and there is no way along the stored cells from one to the other.
    static Set<BlockPos> ribbon(Level level, List<BlockPos> points) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int at = 1; at < points.size(); at++) {
            BlockPos from = points.get(at - 1);
            BlockPos to = points.get(at);
            if (!Placed.together(level, from, to)) {
                cells.add(from);
                cells.add(to);
                continue;
            }
            int steps = Math.max(1, from.distManhattan(to));
            for (int step = 0; step <= steps; step++) {
                double t = step / (double) steps;
                cells.add(BlockPos.containing(Mth.lerp(t, from.getX(), to.getX()) + 0.5D,
                    Mth.lerp(t, from.getY(), to.getY()) + 0.5D, Mth.lerp(t, from.getZ(), to.getZ()) + 0.5D));
            }
        }
        if (points.size() == 1) {
            cells.add(points.getFirst());
        }
        return cells;
    }

    private static void drawPlacardOutlines(Level level, PoseStack poseStack, VertexConsumer lines,
            Vec3 camera, float partialTick) {
        for (Placard placard : Layer.WORKS.shown() ? PLACARDS : List.<Placard>of()) {
            switch (placard.outline()) {
                case Placard.Outline.Box box -> {
                    AABB bounds = AABB.encapsulatingFullBlocks(box.min(), box.max());
                    if (shownCentre(level, box.min(), bounds).distanceTo(camera) <= PLACARD_RANGE) {
                        Placed.drawAt(level, poseStack, box.min(), partialTick, () ->
                            LevelRenderer.renderLineBox(poseStack, lines, bounds.inflate(0.02D),
                                PLACARD_RGB[0], PLACARD_RGB[1], PLACARD_RGB[2], 1.0F));
                    }
                }
                case Placard.Outline.Path path -> {
                    List<BlockPos> points = path.points();
                    for (int at = 0; at < points.size(); at++) {
                        BlockPos here = points.get(at);
                        if (Placed.at(level, here, partialTick).centre().distanceTo(camera) > PLACARD_RANGE) {
                            continue;
                        }
                        BlockPos before = at > 0 ? points.get(at - 1) : null;
                        Placed.drawAt(level, poseStack, here, partialTick, () -> {
                            LevelRenderer.renderLineBox(poseStack, lines, new AABB(here).inflate(0.02D),
                                PLACARD_RGB[0], PLACARD_RGB[1], PLACARD_RGB[2], 1.0F);
                            if (before != null && Placed.together(level, before, here)) {
                                PathSelection.segment(poseStack, lines, surface(level, before),
                                    surface(level, here), PLACARD_RGB, 1.0F);
                            }
                        });
                    }
                }
            }
        }
    }

    /**
     * Queues the zone, path, facility and placard cards; {@link WorldCards#flush} draws them with the residents'
     * cards. From above every facility wears the card of the mode's side: building, what its build side tells, its
     * yield or why it cannot work; in control mode, what its control side tells, its readings. In the player's own
     * eyes zones and paths wear theirs, and facilities only a card that says what is wrong with them.
     */
    private static void queueCards(Minecraft minecraft, Vec3 camera, float partialTick) {
        boolean controlling = controlling();
        WorldCards.Look look = controlling ? WorldCards.Look.INFO : WorldCards.Look.PLACARD;
        var stands = controlling ? CONTROL_STANDS : STANDS;
        for (ZoneSnapshot zone : ZONES) {
            if (!Layer.zone(zone.delegation())) {
                continue;
            }
            BlockPos site = SITES.get(zone.id());
            if (site != null && (Overhead.on() || OverheadTools.zoneCardInFirstPerson(zone.delegation()))) {
                card(Placed.at(minecraft.level, site, partialTick).point(stands.getOrDefault(zone.id(),
                    new Vec3(.5, 1 + CARD_HEAD_ROOM, .5))),
                    told(zone.delegation(), zone.id(), controlling), camera, look, Optional.of(zone.id()));
            }
        }
        for (ColonyPath path : Layer.PATHS.cards() ? PathSelection.paths() : List.<ColonyPath>of()) {
            BlockPos site = SITES.get(path.id());
            if (site != null) {
                card(Placed.at(minecraft.level, site, partialTick).point(stands.getOrDefault(path.id(),
                    new Vec3(.5, PATH_HEAD_ROOM, .5))),
                    told(path.delegation(), path.id(), controlling), camera, look, Optional.of(path.id()));
            }
        }
        if (Layer.WORKS.cards()) {
            // A site at work wears its placard; the card it wears as a facility would only say the same again.
            java.util.Set<UUID> placarded = new java.util.HashSet<>();
            if (showWorkCards()) {
                PLACARDS.forEach(placard -> placarded.add(placard.id()));
            }
            SITES.forEach((id, site) -> {
                List<Line> lines = (controlling ? CONTROL_NOTES : NOTES).getOrDefault(id, List.of());
                if (ZONES.stream().noneMatch(zone -> zone.id().equals(id))
                        && PathSelection.paths().stream().noneMatch(path -> path.id().equals(id))
                        && (Overhead.on() || WARNS.contains(id)) && !placarded.contains(id)) {
                    card(Placed.at(minecraft.level, site, partialTick).point(stands.getOrDefault(id,
                        new Vec3(.5, 1 + CARD_HEAD_ROOM, .5))), lines, camera, WorldCards.Look.INFO, Optional.of(id));
                }
            });
        }
        for (Placard placard : showWorkCards() ? PLACARDS : List.<Placard>of()) {
            Vec3 anchor = switch (placard.outline()) {
                case Placard.Outline.Box box -> {
                    AABB bounds = AABB.encapsulatingFullBlocks(box.min(), box.max());
                    yield new Vec3(bounds.getCenter().x, bounds.maxY + CARD_HEAD_ROOM, bounds.getCenter().z);
                }
                case Placard.Outline.Path path -> middleOf(path.points(), PATH_HEAD_ROOM);
            };
            card(anchor, placard.lines(), camera);
        }
    }

    /** Whether the view from above is in a mode that works the colony's things rather than builds them. */
    static boolean controlling() {
        return Overhead.on() && !OverheadTools.mode().equals(OverheadTools.BUILD);
    }

    // A zone's or a path's card: building, what it is and what has been noted of it; worked, what its control side
    // tells under what it is, or nothing when that side tells nothing.
    private static List<Line> told(ResourceLocation delegation, UUID id, boolean controlling) {
        if (!controlling) {
            return titled(delegation, id);
        }
        List<Line> control = CONTROL_NOTES.getOrDefault(id, List.of());
        if (control.isEmpty()) {
            return List.of();
        }
        List<Line> lines = new ArrayList<>();
        lines.add(Line.told(DelegationNames.told(delegation)));
        lines.addAll(control);
        return lines;
    }

    // What it is, then what has been noted of it.
    private static List<Line> titled(ResourceLocation delegation, UUID id) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.told(DelegationNames.told(delegation)));
        lines.addAll(NOTES.getOrDefault(id, List.of()));
        return lines;
    }

    private static boolean hits(Aim aim, AABB box) {
        return box.clip(aim.from(), aim.at(Aim.range())).isPresent();
    }

    /** What a card says of the colony's own thing under the crosshair: a path, a work commissioned, or a zone. */
    static List<Line> aimedLines(Minecraft minecraft) {
        Optional<UUID> aimedPath = PathSelection.aimedPath(minecraft);
        for (ColonyPath path : PathSelection.paths()) {
            if (aimedPath.isPresent() && path.id().equals(aimedPath.get())) {
                return titled(path.delegation(), path.id());
            }
        }
        Aim aim = Aim.of(minecraft.player);
        for (Placard placard : showWorkCards() ? PLACARDS : List.<Placard>of()) {
            if (placard.outline() instanceof Placard.Outline.Box box
                    && hits(aim.in(minecraft.level, box.min()), AABB.encapsulatingFullBlocks(box.min(), box.max()))) {
                return placard.lines();
            }
        }
        return ZoneSelection.aimedZone(minecraft.player)
            .map(zone -> titled(zone.delegation(), zone.id()))
            .orElse(List.of());
    }

    // What is being built is building's business: its placards stand while building, not while the colony is worked.
    private static boolean showWorkCards() {
        return Layer.WORKS.cards() && !controlling();
    }

    private static void card(Vec3 anchor, List<Line> lines, Vec3 camera) {
        card(anchor, lines, camera, WorldCards.Look.PLACARD, Optional.empty());
    }

    /**
     * The facility whose control-side reading shows at this point, in the layout last drawn as the camera stands now;
     * a group's card or an edge marker is no facility's.
     */
    public static Optional<UUID> controlCardAt(double x, double y) {
        return controlling() ? ControlReadings.at(x, y).flatMap(hit -> hit instanceof ControlReadings.Hit.Facility
            facility ? Optional.of(facility.id()) : Optional.empty()) : Optional.empty();
    }

    /** Opens or folds a group's card, or follows an edge marker, clicked from above; false when it is neither. */
    public static boolean pressControlCard(double x, double y) {
        return controlling() && ControlReadings.press(x, y);
    }

    private static void card(Vec3 anchor, List<Line> lines, Vec3 camera, WorldCards.Look look,
            Optional<UUID> facility) {
        if (lines == null || lines.isEmpty() || anchor.distanceTo(camera) > CARD_RANGE) {
            return;
        }
        List<ColonyLookCard.Row> rows = ColonyLookCard.rows(lines);
        if (!rows.isEmpty()) {
            float scale = Overhead.on() ? Math.max(CARD_SCALE, (float) anchor.distanceTo(camera) * SCALE_PER_BLOCK)
                : CARD_SCALE;
            // In control mode, a reading warns when the facility is wrong or its card says what stands in the way.
            WorldCards.queue(anchor, rows, scale, look, camera, controlling() ? facility.map(id ->
                new ControlReadings.Tag(id, Optional.ofNullable(GROUPS.get(id)), WARNS.contains(id)
                    || lines.stream().anyMatch(Line.Blocked.class::isInstance))) : Optional.empty());
        }
    }

    private static Vec3 middleOf(List<BlockPos> points, double headRoom) {
        BlockPos middle = points.get(points.size() / 2);
        return Vec3.atBottomCenterOf(middle).add(0.0D, headRoom, 0.0D);
    }

    private static AABB localBoxOf(ZoneSnapshot zone) {
        return AABB.encapsulatingFullBlocks(BlockPos.ZERO, zone.max().subtract(zone.min()));
    }

    private static float[] colorOf(ZoneSnapshot zone) {
        float hue = Math.floorMod(zone.delegation().hashCode(), 360) / 60.0F;
        float chroma = SATURATION * VALUE;
        float second = chroma * (1.0F - Math.abs(hue % 2.0F - 1.0F));
        float floor = VALUE - chroma;
        return switch ((int) hue) {
            case 0 -> new float[] {chroma + floor, second + floor, floor};
            case 1 -> new float[] {second + floor, chroma + floor, floor};
            case 2 -> new float[] {floor, chroma + floor, second + floor};
            case 3 -> new float[] {floor, second + floor, chroma + floor};
            case 4 -> new float[] {second + floor, floor, chroma + floor};
            default -> new float[] {chroma + floor, floor, second + floor};
        };
    }

    private static BlockPos pingedBlock() {
        return pinged != null && Util.getMillis() <= pingUntilMs ? pinged : null;
    }

    private static void reset() {
        MEMBERS.clear();
        ZONES.clear();
        PathSelection.overview(List.of());
        OWED.clear();
        owedGhosts = List.of();
        GhostRecipes.clear();
        recipesNeeded = true;
        NOTES.clear();
        CONTROL_NOTES.clear();
        WARNS.clear();
        SITES.clear();
        STANDS.clear();
        CONTROL_STANDS.clear();
        GROUPS.clear();
        PLACARDS.clear();
        activeColonyId = null;
        requestCooldown = 0;
    }

    static UUID heldColonyId(Player player) {
        return HeldBook.bound(player).map(HeldBook::colonyId).orElse(null);
    }

    /**
     * The colony whose markings and cards are drawn: the book's, in hand; without it, the one the player acts for
     * (the colony any book of theirs opens on), when they have asked to see it so. Drawn only: whatever acts on what
     * is shown still asks for {@link #heldColonyId}.
     */
    public static UUID shownColonyId(Player player) {
        UUID held = heldColonyId(player);
        if (held != null || !Layer.withoutBook()) {
            return held;
        }
        return CurrentColony.id(player).orElse(null);
    }
}
