package io.github.izakyl.folkways.core.card.client;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.card.net.GroupPress;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;

public final class ClientGroups {
    private static final LinkedHashMap<Long, Consumer<GroupReply>> WAITING = new LinkedHashMap<>();
    private static long request;

    private ClientGroups() {
    }

    public static void send(UUID colony, CompoundTag action, Consumer<GroupReply> then) {
        send(colony, GroupScope.FACILITY, false, action, then);
    }

    /** With {@code draft} a change waits in the player's draft, and what is told back is as the draft has it. */
    public static void send(UUID colony, GroupScope scope, boolean draft, CompoundTag action,
            Consumer<GroupReply> then) {
        long id = ++request;
        WAITING.put(id, then);
        if (WAITING.size() > 64) {
            WAITING.remove(WAITING.keySet().iterator().next());
        }
        Packets.sendToServer(new GroupPress(id, colony, scope, draft, action));
    }

    public static void accept(GroupReply reply) {
        Consumer<GroupReply> then = WAITING.remove(reply.request());
        if (then != null) {
            then.accept(reply);
        }
    }

    static void forget() {
        WAITING.clear();
    }
}
