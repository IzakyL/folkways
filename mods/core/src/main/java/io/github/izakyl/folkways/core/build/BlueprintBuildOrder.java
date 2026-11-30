package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

public record BlueprintBuildOrder(
    UUID id,
    UUID blueprintId,
    String name,
    WorldPos anchor,
    Optional<UUID> playerId,
    String playerName,
    long createdGameTime,
    String source,
    Direction facing,
    boolean autoDamageControl,
    Set<UUID> after
) {
    private static final String TAG_ID = "id";
    private static final String TAG_BLUEPRINT_ID = "blueprintId";
    private static final String TAG_NAME = "name";
    private static final String TAG_ANCHOR = "anchor";
    private static final String TAG_PLAYER_ID = "playerId";
    private static final String TAG_PLAYER_NAME = "playerName";
    private static final String TAG_CREATED_GAME_TIME = "createdGameTime";
    private static final int MAX_PLAYER_NAME_LENGTH = 64;

    public BlueprintBuildOrder {
        after = Set.copyOf(after);
        id = Objects.requireNonNull(id);
        blueprintId = Objects.requireNonNull(blueprintId);
        name = SiteNames.typed(name);
        playerId = Objects.requireNonNull(playerId);
        playerName = normalizePlayerName(playerName);
    }

    private static String normalizePlayerName(String value) {
        String normalized = value == null ? "" : value;
        return normalized.length() > MAX_PLAYER_NAME_LENGTH
            ? normalized.substring(0, MAX_PLAYER_NAME_LENGTH)
            : normalized;
    }

    public static BlueprintBuildOrder create(UUID blueprintId, String name, WorldPos anchor, Optional<UUID> playerId,
            String playerName, long createdGameTime) {
        return new BlueprintBuildOrder(UUID.randomUUID(), blueprintId, name, anchor, playerId, playerName,
            createdGameTime, "blueprint:" + blueprintId, Direction.NORTH, true, Set.of());
    }

    BlueprintBuildOrder named(String given) {
        return new BlueprintBuildOrder(id, blueprintId, given, anchor, playerId, playerName,
            createdGameTime, source, facing, autoDamageControl, after);
    }

    BlueprintBuildOrder sourced(String source, Direction facing) {
        return new BlueprintBuildOrder(id, blueprintId, name, anchor, playerId, playerName,
            createdGameTime, source, facing, autoDamageControl, after);
    }

    BlueprintBuildOrder maintaining(boolean enabled) {
        return new BlueprintBuildOrder(id, blueprintId, name, anchor, playerId, playerName,
            createdGameTime, source, facing, enabled, after);
    }

    BlueprintBuildOrder following(Set<UUID> dependencies) {
        return new BlueprintBuildOrder(id, blueprintId, name, anchor, playerId, playerName,
            createdGameTime, source, facing, autoDamageControl, dependencies);
    }

    public CompoundTag save(HolderLookup.Provider provider) {
        return Writer.of()
            .uuid(TAG_ID, id)
            .uuid(TAG_BLUEPRINT_ID, blueprintId)
            .string(TAG_NAME, name)
            .blob(TAG_ANCHOR, anchor.save())
            .uuid(TAG_PLAYER_ID, playerId)
            .string(TAG_PLAYER_NAME, playerName)
            .longValue(TAG_CREATED_GAME_TIME, createdGameTime)
            .string("source", source)
            .string("facing", facing.getName())
            .flag("autoDamageControl", autoDamageControl)
            .children("after", after, dependency -> Writer.of().uuid("order", dependency).tag())
            .tag();
    }

    public static Optional<BlueprintBuildOrder> load(Reader reader, HolderLookup.Provider provider) {
        Optional<UUID> id = reader.uuid(TAG_ID);
        Optional<UUID> blueprintId = reader.uuid(TAG_BLUEPRINT_ID);
        Optional<WorldPos> anchor = reader.child(TAG_ANCHOR).flatMap(WorldPos::load);
        if (id.isEmpty() || blueprintId.isEmpty() || anchor.isEmpty()
                || reader.string(TAG_NAME).isEmpty() || reader.string(TAG_PLAYER_NAME).isEmpty()
                || reader.longValue(TAG_CREATED_GAME_TIME).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
            new BlueprintBuildOrder(
                id.get(),
                blueprintId.get(),
                reader.string(TAG_NAME).orElseThrow(),
                anchor.get(),
                reader.uuid(TAG_PLAYER_ID),
                reader.string(TAG_PLAYER_NAME).orElseThrow(),
                reader.longValue(TAG_CREATED_GAME_TIME).orElseThrow(),
                reader.string("source").orElse("blueprint:" + blueprintId.get()),
                reader.string("facing").map(Direction::byName).orElse(Direction.NORTH),
                reader.flag("autoDamageControl").orElse(false),
                reader.children("after").stream().map(entry -> entry.uuid("order").orElseThrow())
                    .collect(Collectors.toSet())
            )
        );
    }

}
