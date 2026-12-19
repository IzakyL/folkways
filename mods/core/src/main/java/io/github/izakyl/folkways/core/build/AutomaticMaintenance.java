package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Outstanding automatic damage control, independent of the district and completed building records. */
public final class AutomaticMaintenance {
    private static final ResourceLocation ID = PlatformIds.of("folkways_core", "automatic_maintenance");

    private record Cached(long revision, List<Status> records) {
    }

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();

    public record Status(UUID id, String name, WorldPos anchor, Vec3i size, Optional<UUID> district,
            Result reason, boolean orderCard) {
        public Component message() {
            return Component.translatable("folkways.page.build.damage_control_" + reason.name().toLowerCase(Locale.ROOT),
                name);
        }

        CompoundTag save() {
            var writer = Writer.of().uuid("id", id).string("name", name).blob("anchor", anchor.save())
                .blockPos("size", new BlockPos(size)).string("reason", reason.name()).flag("orderCard", orderCard);
            district.ifPresent(value -> writer.uuid("district", value));
            return writer.tag();
        }

        static Status load(Reader reader) {
            return new Status(reader.uuid("id").orElseThrow(), reader.string("name").orElseThrow(),
                reader.child("anchor").flatMap(WorldPos::load).orElseThrow(), reader.blockPos("size").orElseThrow(),
                reader.uuid("district"), Result.valueOf(reader.string("reason").orElseThrow()),
                reader.flag("orderCard").orElse(false));
        }

        Status withReason(Result result) {
            return new Status(id, name, anchor, size, district, result, orderCard);
        }

        Status withoutCard() {
            return new Status(id, name, anchor, size, district, reason, false);
        }
    }

    private AutomaticMaintenance() {
    }

    public static List<Status> all(Colony colony) {
        long revision = colony.keptRevision(ID);
        Cached cached = CACHE.get(colony);
        if (cached == null || cached.revision() != revision) {
            cached = new Cached(revision, Reader.of(colony.kept(ID)).children("outstanding").stream()
                .map(Status::load).toList());
            CACHE.put(colony, cached);
        }
        return cached.records();
    }

    public static List<Status> forDistrict(Colony colony, UUID district) {
        return all(colony).stream().filter(status -> status.district().filter(district::equals).isPresent())
            .sorted(Comparator.comparing(Status::id)).toList();
    }

    static Optional<Status> find(Colony colony, UUID id) {
        return all(colony).stream().filter(status -> status.id().equals(id)).findFirst();
    }

    public static Result request(Colony colony, ServerLevel level, UUID id, String name, BlockPos anchor,
            Vec3i size, Optional<UUID> district, boolean orderCard) {
        if (!Buildings.exists(colony, id) || district.filter(value ->
                Districts.all(colony).stream().noneMatch(record -> record.id().equals(value))).isPresent()) {
            return Result.UNAVAILABLE;
        }
        Result result = BuildingCompletion.publish(colony, level, anchor, size);
        if (result == Result.TOO_LARGE || result == Result.UNLOADED) {
            record(colony, new Status(id, name, WorldPos.of(level, anchor), size, district, result, orderCard));
        }
        return result;
    }

    static void record(Colony colony, Status status) {
        var records = new ArrayList<>(all(colony));
        records.removeIf(existing -> existing.id().equals(status.id()));
        records.add(status);
        save(colony, records);
    }

    static boolean dismiss(Colony colony, UUID id) {
        var warning = find(colony, id).filter(Status::orderCard);
        if (warning.isEmpty()) {
            return false;
        }
        Status status = warning.get();
        if (status.district().isPresent() || status.reason() == Result.UNLOADED) {
            record(colony, status.withoutCard());
        } else {
            save(colony, all(colony).stream().filter(existing -> !existing.id().equals(id)).toList());
        }
        return true;
    }

    static void unload(Colony colony) {
        CACHE.remove(colony);
    }

    static void dropBuilding(Colony colony, UUID id) {
        drop(colony, status -> status.id().equals(id));
    }

    public static void dropDistrict(Colony colony, UUID district) {
        drop(colony, status -> status.district().filter(district::equals).isPresent());
    }

    private static void drop(Colony colony, java.util.function.Predicate<Status> deleted) {
        var records = all(colony);
        var remaining = records.stream().filter(deleted.negate()).toList();
        if (remaining.size() != records.size()) {
            save(colony, remaining);
        }
    }

    private static boolean loaded(ServerLevel level, BlockPos anchor, Vec3i size) {
        BlockPos end = anchor.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        for (int x = anchor.getX() >> 4; x <= end.getX() >> 4; x++) {
            for (int z = anchor.getZ() >> 4; z <= end.getZ() >> 4; z++) {
                if (!level.hasChunk(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static void retry(Colony colony, MinecraftServer server) {
        var records = all(colony);
        var remaining = new ArrayList<Status>();
        for (Status status : records) {
            if (!Buildings.exists(colony, status.id()) || status.district().filter(id ->
                    Districts.all(colony).stream().noneMatch(record -> record.id().equals(id))).isPresent()) {
                continue;
            }
            if (status.reason() != Result.UNLOADED) {
                remaining.add(status);
                continue;
            }
            Result result = status.anchor().level(server)
                .filter(level -> loaded(level, status.anchor().block(level), status.size()))
                .map(level -> BuildingCompletion.publish(colony, level,
                status.anchor().block(level), status.size())).orElse(Result.UNLOADED);
            if (result == Result.UNLOADED || result == Result.UNAVAILABLE) {
                remaining.add(status);
            } else if (result == Result.TOO_LARGE && (status.orderCard() || status.district().isPresent())) {
                remaining.add(status.withReason(result));
            }
        }
        if (!remaining.equals(records)) {
            save(colony, remaining);
        }
    }

    private static void save(Colony colony, List<Status> records) {
        colony.keep(ID, Writer.of().children("outstanding", records, Status::save).tag());
        CACHE.put(colony, new Cached(colony.keptRevision(ID), List.copyOf(records)));
    }
}
