package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ui.DeskLaunchers;
import io.github.izakyl.folkways.core.front.client.BookTools;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

public final class AssistantClient {

    static final String LAUNCHER = "folkways.assistant.launcher";

    /** The assistant's own icon: its launcher on the desk, and wherever something is handed to it. */
    static final ResourceLocation ICON =
            PlatformIds.of("folkways_assistant", "textures/gui/assistant/launcher.png");

    static final KeyMapping OPEN = new KeyMapping("key.folkways.assistant", GLFW.GLFW_KEY_UNKNOWN,
            "key.categories.folkways");

    private AssistantClient() {
    }

    /**
     * Opens the assistant on the client thread and replaces the input for the player to edit and send.
     * Clears any previously attached box. Returns false outside a world or if the panel could not open.
     */
    public static boolean prefill(Component question) {
        return Minecraft.getInstance().level != null && AssistantPanel.ask(question.getString(), Optional.empty());
    }

    /** As {@link #prefill(Component)}, with a box in the current dimension attached to the next question. */
    public static boolean prefill(Component question, BlockPos from, BlockPos to) {
        return prefill(question, from, to, to);
    }

    static boolean prefill(Component question, BlockPos from, BlockPos to, BlockPos site) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        var box = new BookTools.Marks("offer:" + AskOffer.ID, level.dimension(), level.getGameTime(),
            Shape.Gesture.BOX, List.of(from, to), site);
        return AssistantPanel.ask(question.getString(), Optional.of(box));
    }

    static void setup() {
        if (System.getProperty("jpimini.gameDir") == null) {
            System.setProperty("jpimini.gameDir", Minecraft.getInstance().gameDirectory.getAbsolutePath());
        }
        ToolNetwork.receivers(ToolProxy::receive, ToolProxy::receive);
        ToolNetwork.marks(CalibrationMarks::receive);
        DeskLaunchers.register(new DeskLaunchers.Launcher(LAUNCHER, ICON, "folkways.assistant.title",
                AssistantPanel::open));
        AskOffer.register();
    }

    static void tick() {
        while (OPEN.consumeClick()) {
            if (Minecraft.getInstance().player != null) {
                DeskLaunchers.open(LAUNCHER);
            }
        }
        AssistantSession.current().tick(Minecraft.getInstance());
        AssistantPanel.checkScreen();
    }

    static void logout() {
        AssistantPanel.close();
        AssistantSession.disconnect();
        PendingMarks.clear();
        ToolProxy.disconnect();
    }
}
