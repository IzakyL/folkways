package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.work.api.Node;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Named declarations attached to facilities by a state provider. */
public final class FacilityDeclarations {

    public interface Entry {
        Optional<Contribution> projection(Colony colony);

        boolean isNode();

        Node node(ServerLevel level);

        /** Whether the work declared here still needs doing. */
        boolean wanted(ServerLevel level);
    }

    public interface Source {
        List<? extends Entry> owned(Colony colony, UUID owner, ServerLevel level);

        void release(Colony colony, UUID owner);

        void refresh(Colony colony, MinecraftServer server);

        void unload(Colony colony, MinecraftServer server);
    }

    private static Source source;

    private FacilityDeclarations() {
    }

    public static void install(Source installed) {
        source = installed;
    }

    public static List<Entry> owned(Colony colony, UUID owner, ServerLevel level) {
        return source == null ? List.of() : List.copyOf(source.owned(colony, owner, level));
    }

    public static void release(Colony colony, UUID owner) {
        if (source != null) {
            source.release(colony, owner);
        }
    }

    public static void refresh(Colony colony, MinecraftServer server) {
        if (source != null) {
            source.refresh(colony, server);
        }
    }

    public static void unload(Colony colony, MinecraftServer server) {
        if (source != null) {
            source.unload(colony, server);
        }
    }
}
