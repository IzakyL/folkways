package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;

public final class ClientFrames {
    private ClientFrames() {
    }

    public static float partialTick(Minecraft minecraft) {
        return minecraft.getTimer().getGameTimeDeltaPartialTick(false);
    }

    /** A fresh copy of the turn from a view looking along -Z, with X to its right, to the camera's own. */
    public static Quaternionf facing(Camera camera) {
        return new Quaternionf(camera.rotation());
    }
}
