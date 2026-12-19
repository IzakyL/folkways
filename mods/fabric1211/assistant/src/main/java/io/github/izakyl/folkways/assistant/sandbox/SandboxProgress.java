package io.github.izakyl.folkways.assistant.sandbox;

import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;

final class SandboxProgress {
    private SandboxProgress() {
    }

    static ChunkProgressListener completed() {
        return LoggerChunkProgressListener.createCompleted();
    }
}
