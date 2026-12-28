package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.authority.AtBlock;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** One server-owned context per connection. No widget indices or client-selected authority. */
public final class PanelSession {
    private static final Map<ServerPlayer, PanelSession> OPEN = new IdentityHashMap<>();
    private static final int REFRESH_TICKS = 5;

    private final UUID id = UUID.randomUUID();
    private final ServerPlayer player;
    private final Optional<UUID> colony;
    private final Optional<UUID> focus;
    private final BooleanSupplier valid;
    private final Map<String, Consumer<CompoundTag>> actions = new LinkedHashMap<>();
    private final Map<String, Supplier<? extends Tag>> readings = new LinkedHashMap<>();
    private final CompoundTag sent = new CompoundTag();
    private boolean dirty;

    private PanelSession(ServerPlayer player, Optional<UUID> colony, Optional<UUID> focus, BooleanSupplier valid) {
        this.player = player;
        this.colony = colony;
        this.focus = focus;
        this.valid = valid;
    }

    public static void openBook(ServerPlayer player, Optional<ResourceLocation> page, Optional<UUID> focus,
            Consumer<PanelSession> connect) {
        Optional<UUID> selected = CurrentColony.id(player);
        PanelSession session = new PanelSession(player, selected, focus,
            () -> selected.equals(CurrentColony.id(player)));
        session.start(page, Optional.empty(), connect);
    }

    public static boolean nearby(ServerPlayer player, BlockPos pos) {
        return AtBlock.of(player, pos).isPresent();
    }

    public static void openBlock(ServerPlayer player, BlockPos pos, Consumer<PanelSession> connect) {
        if (!nearby(player, pos)) {
            return;
        }
        var level = player.serverLevel();
        var block = level.getBlockState(pos).getBlock();
        if (!(block instanceof BlockPanel)) {
            return;
        }
        var entity = level.getBlockEntity(pos);
        PanelSession session = new PanelSession(player, Optional.empty(), Optional.empty(),
            () -> player.serverLevel() == level && nearby(player, pos)
                && level.getBlockState(pos).is(block) && level.getBlockEntity(pos) == entity);
        session.start(Optional.empty(), Optional.of(pos), connect);
    }

    private void start(Optional<ResourceLocation> page, Optional<BlockPos> pos, Consumer<PanelSession> connect) {
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        OPEN.put(player, this);
        try {
            connect.accept(this);
            Packets.sendToPlayer(player, new PanelMessages.Open(id, colony.isPresent(), page, pos));
            refresh();
        } catch (RuntimeException failure) {
            OPEN.remove(player, this);
            throw failure;
        }
    }

    public static Optional<UUID> colonyOf(ServerPlayer player) {
        PanelSession session = OPEN.get(player);
        return session == null ? Optional.empty() : session.colony;
    }

    UUID id() {
        return id;
    }

    public ServerPlayer player() {
        return player;
    }

    public Optional<UUID> focus() {
        return focus;
    }

    public void watch(String key, Supplier<? extends Tag> read) {
        if (readings.putIfAbsent(key, read) != null) {
            throw new IllegalArgumentException("Duplicate panel reading " + key);
        }
    }

    public void action(String key, Consumer<CompoundTag> action) {
        if (key.isEmpty() || actions.putIfAbsent(key, action) != null) {
            throw new IllegalArgumentException("Invalid or duplicate panel action " + key);
        }
    }

    public void action(String key, Runnable action) {
        action(key, ignored -> action.run());
    }

    public void text(String key, Consumer<String> action) {
        action(key, data -> {
            if (data.contains("text", Tag.TAG_STRING)) {
                action.accept(data.getString("text"));
            }
        });
    }

    static void receive(ServerPlayer player, PanelMessages.Request request) {
        PanelSession session = OPEN.get(player);
        if (session == null || !session.id.equals(request.session())) {
            return;
        }
        if (request.action().isEmpty()) {
            forget(player);
        } else if (!session.current()) {
            session.close();
        } else {
            Consumer<CompoundTag> action = session.actions.get(request.action());
            if (action != null) {
                action.accept(request.data());
                session.dirty = true;
            }
        }
    }

    private boolean current() {
        return player.isAlive() && !player.isRemoved() && player.containerMenu == player.inventoryMenu && valid.getAsBoolean();
    }

    public static void tick(MinecraftServer server) {
        for (PanelSession session : List.copyOf(OPEN.values())) {
            ServerPlayer player = session.player;
            if (player.getServer() != server || OPEN.get(player) != session) {
                continue;
            }
            if (player.hasDisconnected() || player.isRemoved()) {
                forget(player);
            } else if (!session.current()) {
                session.close();
            } else if (session.dirty || server.getTickCount() % REFRESH_TICKS == 0) {
                session.refresh();
            }
        }
    }

    private void refresh() {
        dirty = false;
        CompoundTag changes = new CompoundTag();
        readings.forEach((key, read) -> {
            Tag value = read.get();
            if (!value.equals(sent.get(key))) {
                Tag snapshot = value.copy();
                sent.put(key, snapshot);
                changes.put(key, snapshot);
            }
        });
        if (!changes.isEmpty()) {
            Packets.sendToPlayer(player, new PanelMessages.Update(id, Optional.of(changes)));
        }
    }

    public void close() {
        if (OPEN.remove(player, this)) {
            Packets.sendToPlayer(player, new PanelMessages.Update(id, Optional.empty()));
        }
    }

    public static void forget(ServerPlayer player) {
        OPEN.remove(player);
    }

    public static void stop(MinecraftServer server) {
        OPEN.keySet().removeIf(player -> player.getServer() == server);
    }
}
