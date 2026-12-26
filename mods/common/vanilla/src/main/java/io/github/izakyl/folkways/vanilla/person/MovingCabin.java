package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.world.phys.Vec3;

/** A vehicle drawn ahead of where its passengers were last told to be, which are then drawn along with it. */
public interface MovingCabin {
    /** The middle of the cabin floor as it is drawn this frame. */
    Vec3 cabinFloorAt(float partialTick);
}
