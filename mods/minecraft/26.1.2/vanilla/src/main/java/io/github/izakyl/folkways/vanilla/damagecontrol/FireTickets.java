package io.github.izakyl.folkways.vanilla.damagecontrol;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

// Modern tickets have no owner field. Keep a chunk active until the last
// response holding it closes, even when several fires share that chunk.
final class FireTickets {
    private static final TicketType RESPONSE = new TicketType(TicketType.NO_TIMEOUT,
        TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
    private final Map<ServerLevel, Map<ChunkPos, Set<UUID>>> owners = new WeakHashMap<>();

    synchronized void retain(ServerLevel level, ChunkPos chunk, UUID response) {
        var chunks = owners.computeIfAbsent(level, ignored -> new HashMap<>());
        var held = chunks.computeIfAbsent(chunk, ignored -> new HashSet<>());
        if (held.add(response) && held.size() == 1) {
            level.getChunkSource().addTicketWithRadius(RESPONSE, chunk, 0);
        }
    }

    synchronized void release(ServerLevel level, ChunkPos chunk, UUID response) {
        var chunks = owners.get(level);
        if (chunks == null) return;
        var held = chunks.get(chunk);
        if (held != null && held.remove(response) && held.isEmpty()) {
            level.getChunkSource().removeTicketWithRadius(RESPONSE, chunk, 0);
            chunks.remove(chunk);
            if (chunks.isEmpty()) owners.remove(level);
        }
    }
}
