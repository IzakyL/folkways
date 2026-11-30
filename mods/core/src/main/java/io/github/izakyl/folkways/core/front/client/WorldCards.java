package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Signs;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import java.nio.DoubleBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

final class WorldCards {

    /**
     * How a card looks: a resident's plate, a placard of what is being built, dimmed outside building, or the card a
     * facility wears, which reads the same in every mode, each mode wearing its own side.
     */
    record Look(String name, float backgroundOpacity, int bodyColor) {
        static final Look PLATE = new Look("plate", 0.4F, ColonyLookCard.TEXT_COLOR);
        static final Look PLACARD = new Look("placard", 0.62F, 0xFFDDDDDD);
        static final Look INFO = new Look("info", 0.62F, 0xFFDDDDDD);

        /** Whether it stands where it is, known by its place rather than its title. */
        boolean fixed() {
            return this != PLATE;
        }
    }

    private static final float PAD_X = 3.0F;
    private static final float PAD_Y = 2.0F;
    private static final float ITEM_DEPTH = 1.0F;
    private static final float ITEM_LIFT = 0.5F;
    private static final float COUNT_SCALE = 0.5F;
    // Share of the way a card's ink moves toward its backdrop's each frame, so a passing cloud fades rather than flickers.
    private static final float INK_EASE = 0.15F;

    private static final List<Queued> QUEUE = new ArrayList<>();

    private static final Map<String, CardBackdrop.Ink> INKS = new HashMap<>();

    private WorldCards() {
    }

    /** Holds a card for this frame's {@link #flush}, which decides whether it is drawn at all. */
    static void queue(Vec3 anchor, List<Row> rows, float scale, Look look, Vec3 camera) {
        QUEUE.add(new Queued(anchor, rows, scale, look, anchor.distanceToSqr(camera)));
    }

    /**
     * Draws the queued cards nearest first, skipping those hidden by blocks at their middle and all four corners.
     * Partly hidden cards draw whole in front of the world. Every card that any drawn card would cover even in
     * part is dropped, so a card is either whole on screen or not there. A card standing in the view from above
     * ({@link CardDock#standing}) is drawn over them all, so every card it covers in part is dropped too, as is every
     * card under a message along the action bar ({@link ActionBarRoom}). Each card is flushed on its own.
     */
    static void flush(Minecraft minecraft, PoseStack poseStack, Vec3 camera) {
        if (QUEUE.isEmpty()) {
            // Nothing on screen this frame: no card's ink is carried over to ease from when one comes back.
            INKS.clear();
            return;
        }
        List<Queued> queued = new ArrayList<>(QUEUE);
        QUEUE.clear();
        if (minecraft.level == null) {
            return;
        }
        queued.sort(Comparator.comparingDouble(Queued::distanceSqr));

        Camera view = minecraft.gameRenderer.getMainCamera();
        Quaternionf toView = new Quaternionf(view.rotation()).conjugate();
        Map<String, CardBackdrop.Ink> inks = new HashMap<>();
        List<float[]> shown = new ArrayList<>();
        CardDock.DOCK.standing().ifPresent(standing -> shown.add(viewPlane(minecraft, standing)));
        // From above, a message along the action bar keeps the cards it would be drawn over away while it shows.
        if (Overhead.on()) {
            ActionBarRoom.taken(minecraft).ifPresent(taken -> shown.add(viewPlane(minecraft, taken)));
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        buffers.endBatch();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        for (Queued card : queued) {
            LookCardLayout.Laid laid = LookCardLayout.of(minecraft.font, card.rows());
            Vec3[] spots = spots(view, card, laid);
            int hidden = hidden(minecraft.level, view.getPosition(), spots);
            if (hidden == spots.length) {
                continue;
            }
            float[] rect = screenRect(card, laid, camera, toView);
            if (rect != null && shown.stream().anyMatch(other -> overlaps(rect, other))) {
                continue;
            }
            if (rect != null) {
                shown.add(rect);
            }
            CardBackdrop.Ink ink = ink(minecraft, view, card, spots);
            inks.put(key(card), ink);
            if (hidden == 0) {
                draw(minecraft, poseStack, layer(buffers, card),
                    card.anchor(), laid, card.scale(), ink);
                buffers.endBatch();
            } else {
                drawInFront(minecraft, poseStack, buffers, card, laid, ink);
            }
        }
        poseStack.popPose();
        INKS.clear();
        INKS.putAll(inks);
    }

    // A resident's card reads the same in every mode; a placard marks build work, so it dims outside building.
    private static MultiBufferSource layer(MultiBufferSource buffers, Queued card) {
        return card.look() == Look.PLACARD ? ModeOverlays.buffers(buffers, OverheadTools.BUILD) : buffers;
    }

    private static Vec3[] spots(Camera view, Queued card, LookCardLayout.Laid laid) {
        Vec3 up = new Vec3(view.getUpVector()).scale(card.scale());
        Vec3 left = new Vec3(view.getLeftVector()).scale(card.scale());
        Vec3 bottom = card.anchor().add(up.scale(-PAD_Y));
        Vec3 top = card.anchor().add(up.scale(laid.height() + PAD_Y));
        Vec3 side = left.scale(laid.width() / 2.0F + PAD_X);
        return new Vec3[] {bottom.add(top).scale(0.5D), top.add(side), top.subtract(side), bottom.add(side),
            bottom.subtract(side)};
    }

    private static int hidden(ClientLevel level, Vec3 camera, Vec3[] spots) {
        int hidden = 0;
        for (Vec3 spot : spots) {
            BlockHitResult hit = level.clip(new ClipContext(camera, spot, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK
                    && camera.distanceToSqr(hit.getLocation()) < camera.distanceToSqr(spot)) {
                hidden++;
            }
        }
        return hidden;
    }

    /** Reads the world behind the card's middle and corners, and eases the card's ink toward what it needs there. */
    private static CardBackdrop.Ink ink(Minecraft minecraft, Camera view, Queued card, Vec3[] spots) {
        double backdrop = CardBackdrop.luminance(minecraft, view.getPosition(), spots);
        float opacity = minecraft.options.getBackgroundOpacity(card.look().backgroundOpacity());
        CardBackdrop.Ink wanted = CardBackdrop.ink(backdrop, opacity, card.look().bodyColor());
        CardBackdrop.Ink was = INKS.get(key(card));
        if (was == null) {
            return wanted;
        }
        return new CardBackdrop.Ink(Mth.lerp(INK_EASE, was.backgroundOpacity(), wanted.backgroundOpacity()),
            CardBackdrop.grey(Math.round(Mth.lerp(INK_EASE, was.bodyColor() & 0xFF, wanted.bodyColor() & 0xFF))));
    }

    // A card is known across frames by its title, which for a resident is the name, marks after it or not. A
    // placard stays where it is and shares its title with others, a chest's with every chest's, so it is known by
    // where it stands.
    private static String key(Queued card) {
        if (card.look().fixed() || card.rows().isEmpty()) {
            return card.anchor().toString();
        }
        return switch (card.rows().getFirst()) {
            case Row.Text title -> title.text();
            case Row.Signs title when !title.signs().isEmpty()
                && title.signs().getFirst() instanceof Signs.Sign.Word name -> name.text();
            default -> card.anchor().toString();
        };
    }

    /**
     * The card's extent on the view plane, divided through by its depth: the card always faces the camera, so
     * every point of it sits at the anchor's depth. Null when the anchor is behind the camera.
     */
    private static float[] screenRect(Queued card, LookCardLayout.Laid laid, Vec3 camera, Quaternionf toView) {
        Vector3f view = toView.transform(card.anchor().subtract(camera).toVector3f());
        float depth = -view.z();
        if (depth <= 0.0F) {
            return null;
        }
        float halfWidth = (laid.width() / 2.0F + PAD_X) * card.scale();
        float top = (laid.height() + PAD_Y) * card.scale();
        float bottom = -PAD_Y * card.scale();
        return new float[] {(view.x() - halfWidth) / depth, (view.y() + bottom) / depth,
            (view.x() + halfWidth) / depth, (view.y() + top) / depth};
    }

    /**
     * A rectangle of the screen, in GUI pixels, on the view plane {@link #screenRect} measures in: undoes the
     * projection's scale and offset, the depth having already been divided through.
     */
    private static float[] viewPlane(Minecraft minecraft, ScreenRectangle rect) {
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        float width = minecraft.getWindow().getGuiScaledWidth();
        float height = minecraft.getWindow().getGuiScaledHeight();
        float x0 = (2.0F * rect.left() / width - 1.0F + projection.m20()) / projection.m00();
        float x1 = (2.0F * rect.right() / width - 1.0F + projection.m20()) / projection.m00();
        float y0 = (1.0F - 2.0F * rect.bottom() / height + projection.m21()) / projection.m11();
        float y1 = (1.0F - 2.0F * rect.top() / height + projection.m21()) / projection.m11();
        return new float[] {x0, y0, x1, y1};
    }

    private static boolean overlaps(float[] a, float[] b) {
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }

    private record Queued(Vec3 anchor, List<Row> rows, float scale, Look look, double distanceSqr) {
    }

    private static void drawInFront(Minecraft minecraft, PoseStack poseStack, MultiBufferSource.BufferSource buffers,
            Queued card, LookCardLayout.Laid laid, CardBackdrop.Ink ink) {
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        Vector3f centre = poseStack.last().pose().transformPosition(card.anchor().toVector3f());
        RenderSystem.getModelViewMatrix().transformPosition(centre);
        float depth = -centre.z();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DoubleBuffer range = stack.mallocDouble(2);
            GL11.glGetDoublev(GL11.GL_DEPTH_RANGE, range);
            // Keep depth testing within the card, including the faces of 3D items, ahead of the world.
            GL11.glDepthRange(0.0D, 0.01D);
            try {
                if (depth > 0.0F) {
                    // Centre depth on the card so distant item faces stay distinct in the small depth range.
                    // Only clip-space z changes; screen positions, sizes and perspective stay the same.
                    RenderSystem.setProjectionMatrix(new Matrix4f(projection).m22(-1.0F).m32(-depth), sorting);
                }
                draw(minecraft, poseStack, layer(buffers, card),
                    card.anchor(), laid, card.scale(), ink);
                buffers.endBatch();
            } finally {
                RenderSystem.setProjectionMatrix(projection, sorting);
                GL11.glDepthRange(range.get(0), range.get(1));
            }
        }
    }

    /** Draws the card facing the camera, its bottom edge centred on the anchor. */
    private static void draw(Minecraft minecraft, PoseStack poseStack, MultiBufferSource buffers,
            Vec3 anchor, LookCardLayout.Laid laid, float scale, CardBackdrop.Ink ink) {
        Font font = minecraft.font;

        poseStack.pushPose();
        poseStack.translate(anchor.x, anchor.y, anchor.z);
        poseStack.mulPose(minecraft.gameRenderer.getMainCamera().rotation());
        poseStack.scale(scale, -scale, scale);
        poseStack.translate(-laid.width() / 2.0F, -laid.height(), 0.0F);
        Matrix4f matrix = poseStack.last().pose();

        int backgroundColor = Math.round(ink.backgroundOpacity() * 255.0F) << 24;
        quad(buffers.getBuffer(RenderType.textBackground()), matrix, -PAD_X, -PAD_Y, laid.width() + PAD_X,
            laid.height() + PAD_Y, backgroundColor);

        for (LookCardLayout.Piece piece : laid.pieces()) {
            switch (piece) {
                case LookCardLayout.Piece.Fill fill ->
                    sprite(minecraft, buffers, matrix, GaugeIcons.FILL, fill.x0(), fill.y0(), fill.x1(), fill.y1(),
                        fill.color());
                case LookCardLayout.Piece.Icon icon ->
                    sprite(minecraft, buffers, matrix, icon.sprite(), icon.x(), icon.y(), icon.x() + icon.width(),
                        icon.y() + icon.height(), -1);
                case LookCardLayout.Piece.Item item -> drawItem(minecraft, poseStack, buffers, item);
                case LookCardLayout.Piece.Text text ->
                    font.drawInBatch(text.text(), text.x(), text.y(),
                        text.color() == ColonyLookCard.TEXT_COLOR ? ink.bodyColor() : text.color(), false, matrix,
                        buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
                case LookCardLayout.Piece.Count count -> {
                    // Small in the item's corner and in front of it, as a slot draws its count over the stack.
                    poseStack.pushPose();
                    poseStack.translate(count.x() + Signs.countLeft(font, count.text(), COUNT_SCALE),
                        count.y() + Signs.countTop(COUNT_SCALE), ITEM_LIFT + ITEM_DEPTH);
                    poseStack.scale(COUNT_SCALE, COUNT_SCALE, 1.0F);
                    font.drawInBatch(count.text(), 0, 0, count.color(), true,
                        poseStack.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0,
                        LightTexture.FULL_BRIGHT);
                    poseStack.popPose();
                }
            }
        }
        poseStack.popPose();
    }

    private static void drawItem(Minecraft minecraft, PoseStack poseStack, MultiBufferSource buffers,
            LookCardLayout.Piece.Item item) {
        ItemStack stack = item.stack();
        poseStack.pushPose();
        poseStack.translate(item.x() + item.size() / 2.0F, item.y() + item.size() / 2.0F, ITEM_LIFT);
        poseStack.scale(item.size(), -item.size(), ITEM_DEPTH);
        minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY, poseStack, buffers, minecraft.level, 0);
        poseStack.popPose();
    }

    private static void sprite(Minecraft minecraft, MultiBufferSource buffers, Matrix4f matrix,
            ResourceLocation id, float x0, float y0, float x1, float y1, int color) {
        TextureAtlasSprite sprite = minecraft.getGuiSprites().getSprite(id);
        VertexConsumer icons = buffers.getBuffer(RenderType.textPolygonOffset(sprite.atlasLocation()));
        icons.addVertex(matrix, x0, y0, 0.0F).setColor(color).setUv(sprite.getU0(), sprite.getV0())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x0, y1, 0.0F).setColor(color).setUv(sprite.getU0(), sprite.getV1())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x1, y1, 0.0F).setColor(color).setUv(sprite.getU1(), sprite.getV1())
            .setLight(LightTexture.FULL_BRIGHT);
        icons.addVertex(matrix, x1, y0, 0.0F).setColor(color).setUv(sprite.getU1(), sprite.getV0())
            .setLight(LightTexture.FULL_BRIGHT);
    }

    private static void quad(VertexConsumer quads, Matrix4f matrix, float x0, float y0, float x1, float y1,
            int color) {
        if (x1 <= x0) {
            return;
        }
        quads.addVertex(matrix, x0, y0, 0.0F).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        quads.addVertex(matrix, x0, y1, 0.0F).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        quads.addVertex(matrix, x1, y1, 0.0F).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        quads.addVertex(matrix, x1, y0, 0.0F).setColor(color).setLight(LightTexture.FULL_BRIGHT);
    }
}
