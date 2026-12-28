package io.github.izakyl.folkways.assistant.sandbox;

import io.github.izakyl.folkways.assistant.AssistantMod;
import java.util.Comparator;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.ChunkPos;

final class SandboxWorld {
    static final TicketType<ChunkPos> TICKET = TicketType.create(AssistantMod.ID + ":sandbox",
        Comparator.comparingLong(ChunkPos::toLong));

    private SandboxWorld() {
    }

    static ChunkProgressListener progress() {
        return LoggerChunkProgressListener.createCompleted();
    }
}
