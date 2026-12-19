package io.github.izakyl.folkways.core.travel.api;

import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.base.Published;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public final class Passages {

    private static final Ledger<Passage> WAYS = new Ledger<>("a way across", Passage::id);

    private static final Published<Hop> PUBLISHED = new Published<>();

    private Passages() {
    }

    public static Passage register(Passage passage) {
        return WAYS.claim(passage);
    }

    /** Replaces the hops published by one source for this colony and level. Server thread only. */
    public static void publish(ServerLevel level, UUID colony, Object owner, List<Hop> hops) {
        PUBLISHED.publish(level, colony, owner, hops);
    }

    public static List<Hop> published(ServerLevel level, UUID colony) {
        return PUBLISHED.published(level, colony);
    }

    public static void forgetServer(net.minecraft.server.MinecraftServer server) {
        PUBLISHED.forgetServer(server);
    }

    public static List<ResourceLocation> ids() {
        return WAYS.ids();
    }

    public static List<Passage> all() {
        return WAYS.all();
    }

    public static Optional<Passage> of(ResourceLocation id) {
        return WAYS.of(id);
    }
}
