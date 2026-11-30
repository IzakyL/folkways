package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.engine.net.LookAtSnapshotPacket;
import io.github.izakyl.folkways.core.front.engine.net.LookLines;
import io.github.izakyl.folkways.core.front.engine.net.RequestLookAtPacket;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ColonyLookState {
    private static final long REFRESH_MS = 500L;
    private static final long CACHE_TTL_MS = 2000L;

    private static List<LookLines> residents = List.of();
    private static LookAtSnapshotPacket latest;
    private static long lastRequestMs;
    private static long lastReplyMs;
    private static int field = -1;
    private static int asked = -1;

    private ColonyLookState() {
    }

    public static void handleLookAtSnapshot(LookAtSnapshotPacket packet) {
        latest = packet;
        residents = packet.residents();
        lastReplyMs = Util.getMillis();
    }

    public static List<LookLines> residents() {
        return fresh() ? residents : List.of();
    }

    static List<Line> building(Minecraft minecraft) {
        return (!Overhead.on() || Lens.general()) && latest != null && fresh() && ColonyHighlightState.heldColonyId(minecraft.player) != null
            && latest.cell().equals(Aim.cell(minecraft.player)) ? latest.building() : List.of();
    }

    static void cycleField() {
        field = field == 1 ? -1 : field + 1;
        latest = null;
    }

    private static int field(Minecraft minecraft) {
        // The overhead lens and the first-person shortcut are independent.
        if (Overhead.on()) {
            return Lens.field();
        }
        return field >= 0 ? field : HeldBook.bound(minecraft.player).isPresent()
            && BookTools.gesture() == Shape.Gesture.BOX ? 0 : -1;
    }

    static void renderField(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || latest == null || !fresh() || minecraft.player == null || field(minecraft) < 0
                || latest.fieldIndex() != field(minecraft)) {
            return;
        }
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        var buffers = minecraft.renderBuffers().bufferSource();
        var type = RenderType.debugFilledBox();
        var fills = buffers.getBuffer(type);
        // Each sample stands for the square of ground about it, as wide as the step between samples.
        double half = Math.max(1, latest.step()) / 2.0D;
        for (var sample : latest.field()) {
            BlockPos at = sample.at();
            float amount = Math.abs(sample.value()) / 4;
            LevelRenderer.addChainedFilledBoxVertices(pose, fills,
                at.getX() + 0.5 - half, at.getY() + 0.03, at.getZ() + 0.5 - half,
                at.getX() + 0.5 + half, at.getY() + 0.06, at.getZ() + 0.5 + half,
                sample.value() < 0 ? 1 : 0.2F, field(minecraft) == 0 ? amount : 0.3F,
                field(minecraft) == 1 ? amount : 0.2F, 0.2F + amount * 0.4F);
        }
        buffers.endBatch(type);
        pose.popPose();
    }

    // About how far from the middle of the view the ground shows: the half-width the field of view spans there.
    private static int reach(Minecraft minecraft, net.minecraft.world.phys.Vec3 at) {
        double distance = minecraft.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        var window = minecraft.getWindow();
        double half = Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2.0D);
        double aspect = window.getScreenWidth() / (double) Math.max(1, window.getScreenHeight());
        return (int) Math.ceil(distance * half * Math.max(1.0D, aspect));
    }

    private static boolean fresh() {
        return Util.getMillis() - lastReplyMs <= CACHE_TTL_MS;
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || Overhead.screened(minecraft) || minecraft.getConnection() == null) {
            residents = List.of();
            latest = null;
            return;
        }
        UUID colonyId = ColonyHighlightState.shownColonyId(minecraft.player);
        // Without the book there is nothing to ask for unless residents' cards are to be drawn.
        if (colonyId == null || ColonyHighlightState.heldColonyId(minecraft.player) == null
                && !Layer.RESIDENTS.cards() && field(minecraft) < 0) {
            residents = List.of();
            latest = null;
            return;
        }
        long now = Util.getMillis();
        // A field newly chosen is asked for at once, rather than at the next refresh.
        int wanted = field(minecraft);
        if (now - lastRequestMs >= REFRESH_MS || wanted != asked) {
            lastRequestMs = now;
            asked = wanted;
            // From above, a field is sampled about what the middle of the view looks at, as far as it takes in.
            var looked = Overhead.looksAt(minecraft);
            var focus = looked.map(BlockPos::containing);
            int reach = looked.map(at -> reach(minecraft, at)).orElse(0);
            PacketDistributor.sendToServer(new RequestLookAtPacket(colonyId, Aim.cell(minecraft.player),
                field(minecraft), focus, reach));
        }
    }
}
