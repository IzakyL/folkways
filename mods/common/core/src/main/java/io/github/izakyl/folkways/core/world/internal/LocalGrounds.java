package io.github.izakyl.folkways.core.world.internal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class LocalGrounds implements Grounds.Source {

    private LocalGrounds() {
    }

    public static void install() {
        Grounds.install(new LocalGrounds());
    }

    @Override
    public Grounds.Watch watch(ServerLevel level, BoundingBox box) {
        return new LocalWatch(level, box);
    }
}
