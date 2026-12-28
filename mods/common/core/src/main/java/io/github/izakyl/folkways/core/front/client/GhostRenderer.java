package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.StructureModels;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * Draws the blocks a colony still owes the way Litematica and Create draw a schematic. The owed blocks are meshed
 * once, against a view that puts them in the world, so faces between two of them are culled; the mesh is drawn
 * twice, first to depth alone and then in colour at that depth, so only the nearest face of each shows and the
 * ghosts fade as one solid shape. Where a wrong block already stands, the ghost would sink into it, so the cell is
 * boxed instead, red for the wrong block and orange for the right block set the wrong way.
 */
final class GhostRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int GHOST_ALPHA = 128;
    private static final float[] MISSING_RGB = {0.45F, 0.85F, 1.00F};
    private static final float[] WRONG_BLOCK_RGB = {1.00F, 0.30F, 0.30F};
    private static final float[] WRONG_STATE_RGB = {1.00F, 0.62F, 0.15F};
    private static final float MARK_FILL = 0.18F;

    private final List<Mesh> meshes = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private List<Ghost> shown = List.of();
    private List<BlockState> standing = List.of();
    private boolean stale;

    /** Takes the owed blocks the server sent, remeshing only when they or the blocks standing in them changed. */
    void show(Level level, List<Ghost> ghosts) {
        List<BlockState> now = ghosts.stream().map(ghost -> level.getBlockState(ghost.pos())).toList();
        if (ghosts.equals(shown) && now.equals(standing)) {
            return;
        }
        shown = List.copyOf(ghosts);
        standing = now;
        stale = true;
    }

    void clear() {
        meshes.forEach(mesh -> mesh.buffer().close());
        meshes.clear();
        marks.clear();
        shown = List.of();
        standing = List.of();
        stale = false;
    }

    boolean isEmpty() {
        return shown.isEmpty();
    }

    /** Takes the frame's own pose, before any move to the camera: up to 1.20.4 it is what turns the world to the view. */
    void drawModels(Level level, OverlayFrame frame) {
        if (stale) {
            remesh(level);
        }
        if (meshes.isEmpty()) {
            return;
        }
        List<Matrix4f> views = meshes.stream().map(mesh -> mesh.view(level, frame)).toList();
        List<GhostPasses> buffers = meshes.stream().map(Mesh::buffer).toList();
        GhostPasses.pass(false, buffers, views, 1.0F);
        GhostPasses.pass(true, buffers, views, ModeOverlays.alpha(OverheadTools.BUILD));
    }

    void drawFills(Level level, PoseStack poseStack, VertexConsumer fills, float partialTick) {
        for (Mark mark : marks) {
            Placed.at(level, mark.pos(), partialTick).enter(poseStack);
            AABB box = mark.box();
            LevelRenderer.addChainedFilledBoxVertices(poseStack, fills,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                mark.rgb()[0], mark.rgb()[1], mark.rgb()[2], MARK_FILL);
            poseStack.popPose();
        }
    }

    void drawOutlines(Level level, PoseStack poseStack, VertexConsumer lines, float partialTick) {
        for (Mark mark : marks) {
            Placed.at(level, mark.pos(), partialTick).enter(poseStack);
            LevelRenderer.renderLineBox(poseStack, lines, mark.box(),
                mark.rgb()[0], mark.rgb()[1], mark.rgb()[2], 1.0F);
            poseStack.popPose();
        }
    }

    private void remesh(Level level) {
        List<Ghost> ghosts = shown;
        List<BlockState> stood = standing;
        clear();
        shown = ghosts;
        standing = stood;

        Map<BlockPos, BlockState> modelled = new HashMap<>();
        Map<Optional<UUID>, List<BlockPos>> frames = new LinkedHashMap<>();
        for (int at = 0; at < ghosts.size(); at++) {
            Ghost ghost = ghosts.get(at);
            BlockState wanted = ghost.state();
            BlockState there = stood.get(at);
            if (wanted.getRenderShape() == RenderShape.INVISIBLE) {
                continue;
            }
            if (there.is(wanted.getBlock())) {
                marks.add(Mark.whole(ghost.pos(), WRONG_STATE_RGB));
            } else if (!there.isAir() && !there.canBeReplaced()) {
                marks.add(Mark.whole(ghost.pos(), WRONG_BLOCK_RGB));
            } else if (wanted.getRenderShape() == RenderShape.MODEL) {
                modelled.put(ghost.pos(), wanted);
                frames.computeIfAbsent(WorldSpaces.containing(level, ghost.pos()).map(WorldSpaces.Frame::id),
                    frame -> new ArrayList<>()).add(ghost.pos());
            } else {
                marks.add(Mark.shaped(level, ghost.pos(), wanted, MISSING_RGB));
            }
        }

        Map<BlockPos, Ghost> payloads = new HashMap<>();
        ghosts.forEach(ghost -> payloads.put(ghost.pos(), ghost));
        GhostView view = new GhostView(level, modelled, payloads);
        for (List<BlockPos> cells : frames.values()) {
            mesh(view, cells);
        }
    }

    /** Meshes one frame's ghosts around the first of them, so the mesh can follow the frame as it moves. */
    private void mesh(GhostView view, List<BlockPos> cells) {
        BlockPos origin = cells.get(0);
        RandomSource random = RandomSource.create();
        PoseStack poseStack = new PoseStack();
        GhostModels models = new GhostModels();
        GhostPasses.upload(builder -> {
            VertexConsumer faded = new Fading(builder, GHOST_ALPHA);
            for (BlockPos pos : cells) {
                BlockState state = view.getBlockState(pos);
                random.setSeed(state.getSeed(pos));
                poseStack.pushPose();
                poseStack.translate(pos.getX() - origin.getX(), pos.getY() - origin.getY(), pos.getZ() - origin.getZ());
                // A modded model may expect a real level behind it; one that cannot mesh here is left out, as
                // Create's schematic renderer leaves it out.
                try {
                    models.render(state, pos, view, poseStack, faded, random,
                        StructureModels.of(view, view.payloads().get(pos)));
                } catch (RuntimeException failure) {
                    LOGGER.debug("Could not mesh the ghost of {} at {}", state, pos, failure);
                }
                poseStack.popPose();
            }
        }).ifPresent(buffer -> meshes.add(new Mesh(origin, buffer)));
    }

    private record Mesh(BlockPos origin, GhostPasses buffer) {

        Matrix4f view(Level level, OverlayFrame frame) {
            Placed placed = Placed.at(level, origin, frame.partialTick());
            Vec3 at = placed.origin().subtract(frame.camera());
            return new Matrix4f(RenderSystem.getModelViewMatrix())
                .mul(frame.poseStack().last().pose())
                .translate((float) at.x, (float) at.y, (float) at.z)
                .mul(new Matrix4f(placed.turn()));
        }
    }

    private record Mark(BlockPos pos, AABB box, float[] rgb) {

        static Mark whole(BlockPos pos, float[] rgb) {
            return new Mark(pos, new AABB(BlockPos.ZERO).inflate(0.01D), rgb);
        }

        static Mark shaped(Level level, BlockPos pos, BlockState state, float[] rgb) {
            VoxelShape shape = state.getShape(level, pos);
            return new Mark(pos, shape.isEmpty() ? new AABB(BlockPos.ZERO) : shape.bounds(), rgb);
        }
    }

    /**
     * The world with the ghosts standing in it, so a ghost's faces cull against its neighbours and connect to
     * them. Light is full everywhere, as in Litematica's schematic world, so a ghost reads the same by day or
     * night; ambient occlusion still shades it where it meets solid blocks.
     */
    private record GhostView(Level level, Map<BlockPos, BlockState> ghosts, Map<BlockPos, Ghost> payloads) implements BlockAndTintGetter {

        @Override
        public BlockState getBlockState(BlockPos pos) {
            BlockState ghost = ghosts.get(pos);
            return ghost != null ? ghost : level.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return ghosts.containsKey(pos) ? null : level.getBlockEntity(pos);
        }

        @Override
        public float getShade(Direction direction, boolean shade) {
            return level.getShade(direction, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            return 15;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening) {
            return 15;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return level.getBlockTint(pos, resolver);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }
    }
}
