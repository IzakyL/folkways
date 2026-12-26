package io.github.izakyl.folkways.core.shell.toms;

import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.ProxyPort;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

// Tom's 1.7 retains only the discovered storage handles. Both sides must be weak
// because a block entity usually owns the handle it exposes.
final class TomsMembers<H, A> {
    interface Access<H, A> {
        A resolve(A inventory);
        boolean filtered(A inventory);
        Iterable<? extends H> children(A inventory);
        A inventory(H handle);
    }

    private final Map<H, WeakReference<BlockEntity>> owners = new WeakHashMap<>();
    private final Access<H, A> access;
    private final H info;

    TomsMembers(Access<H, A> access, H info) {
        this.access = access;
        this.info = info;
    }

    synchronized void remember(H handle, BlockEntity block) {
        if (handle != null && block != null && block.getLevel() instanceof ServerLevel) {
            owners.put(handle, new WeakReference<>(block));
        }
    }

    synchronized Optional<ItemPort> port(ServerLevel level, WorldPos home, A inventory) {
        List<WorldPos> members = new ArrayList<>();
        String refusal = collect(level, null, inventory, members, new HashSet<>());
        return Optional.of(refusal == null ? new ProxyPort(home, members, !members.isEmpty())
            : NativeCells.refused(home, refusal));
    }

    private String collect(ServerLevel level, H handle, A inventory, List<WorldPos> members, Set<A> seen) {
        if (inventory == null) {
            return "disconnected";
        }
        if (access.filtered(inventory)) {
            return "filtered";
        }
        A resolved = access.resolve(inventory);
        if (resolved == null) {
            return "disconnected";
        }
        if (access.filtered(resolved)) {
            return "filtered";
        }
        var network = access.children(resolved);
        if (network != null) {
            if (!seen.add(resolved)) {
                return null;
            }
            for (H next : network) {
                if (next != info) {
                    String refusal = collect(level, next, access.inventory(next), members, seen);
                    if (refusal != null) {
                        return refusal;
                    }
                }
            }
            return null;
        }
        if (handle == null) {
            return "disconnected";
        }
        var reference = owners.get(handle);
        BlockEntity block = reference == null ? null : reference.get();
        if (block == null || block.isRemoved()) {
            return "unmapped";
        }
        if (block.getLevel() != level) {
            return "remote";
        }
        members.add(WorldPos.of(level, block.getBlockPos()));
        return null;
    }
}
