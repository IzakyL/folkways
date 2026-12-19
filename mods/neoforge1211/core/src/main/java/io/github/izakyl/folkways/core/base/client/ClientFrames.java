package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.Minecraft;

public final class ClientFrames {
    private ClientFrames() {
    }

    public static float partialTick(Minecraft minecraft) {
        return minecraft.getTimer().getGameTimeDeltaPartialTick(false);
    }
}
