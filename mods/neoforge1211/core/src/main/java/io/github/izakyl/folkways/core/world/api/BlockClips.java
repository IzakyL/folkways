package io.github.izakyl.folkways.core.world.api;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class BlockClips {
    private BlockClips() {
    }

    public static ClipContext collider(Vec3 from, Vec3 to) {
        return new Collider(from, to);
    }

    public static class Collider extends ClipContext {
        protected Collider(Vec3 from, Vec3 to) {
            super(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        }
    }

    public static ClipContext visual(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty());
    }
}
