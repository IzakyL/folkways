package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * The ship being drawn, in a world of its own: its rooms' blocks, a marker in front of each free port (coloured by
 * what it needs or offers, edged by its type), the room picked and any place an edit was refused.
 */
@OnlyIn(Dist.CLIENT)
final class ShipScene extends Scene {

    /** A free port's marker: the cell in front of it, where a room joined there would begin. */
    record Mark(BlockPos at, ShipAssembly.End end, RoomPort port) {
    }

    // Markers are barriers: unseen, but the pointer finds them as it finds any block.
    private static final BlockState MARKER = Blocks.BARRIER.defaultBlockState();
    private static final float INSET = 0.22f;

    private final TrackedDummyWorld world = new TrackedDummyWorld();
    private final Map<BlockPos, Mark> marks = new LinkedHashMap<>();
    private Optional<BoundingBox> picked = Optional.empty();
    private Optional<ShipAssembly.End> port = Optional.empty();
    private List<BoundingBox> refused = List.of();
    private List<BlockPos> multipartCables = List.of();
    private boolean framed;

    ShipScene() {
        createScene(world);
        useOrtho(false).setDraggable(true).setScalable(true).setIntractable(true)
            .setRenderFacing(true).setRenderSelect(false).setShowHoverBlockTips(false);
    }

    /** Lays the ship's blocks and markers; the camera is set to it the first time there is something to see. */
    void show(Map<BlockPos, BlockState> cells, List<Mark> free, List<BlockPos> multipartCables) {
        this.multipartCables = List.copyOf(multipartCables);
        world.clear();
        marks.clear();
        Map<BlockPos, BlockInfo> laid = new LinkedHashMap<>();
        cells.forEach((at, state) -> {
            if (!state.isAir()) {
                laid.put(at, BlockInfo.fromBlockState(state));
            }
        });
        for (Mark mark : free) {
            if (!laid.containsKey(mark.at())) {
                marks.put(mark.at(), mark);
                laid.put(mark.at(), BlockInfo.fromBlockState(MARKER));
            }
        }
        world.addBlocks(laid);
        // Laying the blocks turns LDLib2's camera on them afresh; the player's own view is kept.
        Vector3f center = getCenter() == null ? null : new Vector3f(getCenter());
        float zoom = getZoom();
        float yaw = getRotationYaw();
        float pitch = getRotationPitch();
        setRenderedCore(laid.keySet());
        if (framed && center != null) {
            setCenter(center);
            setZoom(zoom);
            setCameraYawAndPitch(yaw, pitch);
        }
        if (!framed && !laid.isEmpty()) {
            framed = true;
            frame(BoundingBox.encapsulatingPositions(laid.keySet()).orElseThrow());
            setCameraYawAndPitch(135, 30);
        }
    }

    /** Turns the camera on a box, from far enough off to take it all in. */
    void frame(BoundingBox box) {
        setCenter(new Vector3f((box.minX() + box.maxX() + 1) / 2f, (box.minY() + box.maxY() + 1) / 2f,
            (box.minZ() + box.maxZ() + 1) / 2f));
        setZoom(Math.max(box.getXSpan(), Math.max(box.getYSpan(), box.getZSpan())) * 1.1f + 5f);
    }

    void unframe() {
        framed = false;
    }

    Optional<Mark> mark(BlockPos at) {
        return Optional.ofNullable(marks.get(at));
    }

    Optional<Mark> hovered() {
        var hover = getLastHoverPosFace();
        return hover == null ? Optional.empty() : mark(hover.pos());
    }

    void picked(Optional<BoundingBox> room, Optional<ShipAssembly.End> chosen) {
        picked = room;
        port = chosen;
    }

    void refused(List<BoundingBox> where) {
        refused = List.copyOf(where);
    }

    static int roleColor(RoomPort port) {
        return port.needs() && port.offers() ? ShipLook.BOTH : port.needs() ? ShipLook.NEEDS : ShipLook.OFFERS;
    }

    @Override
    protected void renderBeforeBatchEnd(MultiBufferSource buffers, float partialTicks) {
        PoseStack pose = new PoseStack();
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (Mark mark : marks.values()) {
            boolean chosen = port.filter(mark.end()::equals).isPresent();
            float inset = chosen ? INSET / 2 : INSET;
            BlockPos at = mark.at();
            int color = roleColor(mark.port());
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, at.getX() + inset, at.getY() + inset,
                at.getZ() + inset, at.getX() + 1 - inset, at.getY() + 1 - inset, at.getZ() + 1 - inset,
                red(color), green(color), blue(color), chosen ? 0.85f : 0.55f);
        }
        // AE2 cable buses need a part entity to render; mark their routed cells in the block-only preview.
        for (BlockPos at : multipartCables) {
            int color = ShipLook.typeColor("ae2");
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, at.getX() + 0.3, at.getY() + 0.3,
                at.getZ() + 0.3, at.getX() + 0.7, at.getY() + 0.7, at.getZ() + 0.7,
                red(color), green(color), blue(color), 0.8f);
        }
        for (BoundingBox box : refused) {
            int color = ShipLook.CLASH;
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, box.minX() - 0.01, box.minY() - 0.01,
                box.minZ() - 0.01, box.maxX() + 1.01, box.maxY() + 1.01, box.maxZ() + 1.01,
                red(color), green(color), blue(color), 0.35f);
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (Mark mark : marks.values()) {
            int color = ShipLook.typeColor(mark.port().type());
            LevelRenderer.renderLineBox(pose, lines, new AABB(mark.at()).deflate(0.04), red(color), green(color),
                blue(color), 1f);
        }
        picked.ifPresent(box -> {
            int color = ShipLook.PICKED;
            LevelRenderer.renderLineBox(pose, lines, AABB.of(box).inflate(0.03), red(color), green(color),
                blue(color), 1f);
        });
        for (BoundingBox box : refused) {
            int color = ShipLook.CLASH;
            LevelRenderer.renderLineBox(pose, lines, AABB.of(box).inflate(0.02), red(color), green(color),
                blue(color), 1f);
        }
    }

    private static float red(int color) {
        return (color >> 16 & 0xFF) / 255f;
    }

    private static float green(int color) {
        return (color >> 8 & 0xFF) / 255f;
    }

    private static float blue(int color) {
        return (color & 0xFF) / 255f;
    }
}
