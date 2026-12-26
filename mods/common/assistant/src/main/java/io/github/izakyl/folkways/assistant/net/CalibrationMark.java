package io.github.izakyl.folkways.assistant.net;

import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import net.minecraft.network.FriendlyByteBuf;

/**
 * What a calibration read found, for the player who asked to see it in the world: the parts of a mechanism the
 * assistant read, or the control a probe tried and what moved in the sandbox. Positions are in world coordinates.
 */
public record CalibrationMark(String json) implements PlayPayload {

    public static final int MAX_BYTES = 32 * 1024;

    public static final Type<CalibrationMark> TYPE = new Type<>(
            PlatformIds.of(AssistantMod.ID, "calibration_mark"));

    public static final PacketCodec<FriendlyByteBuf, CalibrationMark> CODEC = PacketCodec.of(
            (buffer, mark) -> buffer.writeUtf(mark.json(), MAX_BYTES),
            buffer -> new CalibrationMark(buffer.readUtf(MAX_BYTES)));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
