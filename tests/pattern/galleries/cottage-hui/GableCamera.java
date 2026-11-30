import blockwright.minecraft.core.Args;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.blockwright.api.Context;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

public final class Task {
    private static boolean installed;
    private static volatile boolean enabled;
    private static volatile int frames;
    private static volatile float halfHeight = 8.5F;
    private static Matrix4f saved;
    private static VertexSorting sorting;

    public static Object run(Context ctx) {
        if (!installed) {
            NeoForge.EVENT_BUS.addListener(Task::render);
            installed = true;
        }
        enabled = Args.of(ctx).string("action").equals("on");
        if (enabled) {
            frames = 0;
            halfHeight = (float) Args.of(ctx).number("halfHeight");
        }
        return Map.of("frames", frames);
    }

    private static void render(RenderLevelStageEvent event) {
        if (enabled && event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            var window = Minecraft.getInstance().getWindow();
            float halfWidth = halfHeight * window.getWidth() / window.getHeight();
            // The terrain shader receives the event's matrix; entities use RenderSystem.
            saved = new Matrix4f(event.getProjectionMatrix());
            sorting = RenderSystem.getVertexSorting();
            event.getProjectionMatrix().setOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight, 0.05F, 256F);
            RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), VertexSorting.ORTHOGRAPHIC_Z);
            frames++;
        } else if (saved != null && event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            event.getProjectionMatrix().set(saved);
            RenderSystem.setProjectionMatrix(saved, sorting);
            saved = null;
        }
    }
}
