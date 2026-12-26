package io.github.izakyl.folkways.core.facility.api.control;

import net.minecraft.server.level.ServerLevel;

/** A copied control that can drive its output directly inside an assistant sandbox. */
public interface ProbeOutput {
    boolean probeOutput(ServerLevel sandbox, int value);
}
