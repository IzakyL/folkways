package io.github.izakyl.folkways.assistant.client;

import net.minecraft.client.Minecraft;

final class CaptureFrame {
    private CaptureFrame() {
    }

    static AssistantFrame current() {
        return new AssistantFrame(Minecraft.getInstance().getFrameTime());
    }
}
