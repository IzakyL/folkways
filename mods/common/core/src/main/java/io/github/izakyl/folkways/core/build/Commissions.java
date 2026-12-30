package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.api.Construction;
import io.github.izakyl.folkways.core.build.api.Construction.Result;
import io.github.izakyl.folkways.core.build.api.Construction.Status;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.Joints;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class Commissions {

    public record Said(boolean filed, Component message) {
    }

    record Request(String name, boolean autoDamageControl, boolean raise, Optional<UUID> playerId,
            String playerName, BooleanSupplier allowed) {

        Request(String name, boolean autoDamageControl, boolean raise) {
            this(name, autoDamageControl, raise, Optional.empty(), "", () -> true);
        }

        boolean cancelled(BuildPresence site) {
            return !site.active() || !allowed.getAsBoolean();
        }
    }

    private Commissions() {
    }

    /** Draw a saved recipe again using the current world and installed libraries. */
    public static CompletableFuture<Drawn> redraw(ServerLevel level, CompoundTag recipe) {
        var saved = Drafted.load(Reader.of(recipe)).orElseThrow();
        return Rounds.onServer(level, Drafting.prepare(saved::resolve)).thenCompose(resolved -> {
            Pattern pattern = resolved.orElseThrow();
            return Rounds.onServer(level, Rounds.draw(pattern, saved.hint(),
                Chosen.load(pattern.knobs(), saved.settings()), saved.facing(), pattern.capture(level, saved.hint())));
        });
    }

    public static CompletableFuture<Result> build(Colony colony, ServerLevel level, Construction.Drawing drawing,
            boolean raise) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Construction starts on the server thread");
        }
        var site = Colonies.of(level.getServer(), colony.id())
            .flatMap(current -> current.service(BuildContent.ID, BuildPresence.class));
        if (site.isEmpty()) {
            return refused(Status.UNAVAILABLE, Component.translatable("folkways.refusal.commission.building_unavailable"));
        }
        if (drawing instanceof Construction.Blueprint plan) {
            String path = plan.id().getPath();
            String title = FileNames.decodePath(path.substring(path.lastIndexOf('/') + 1));
            var request = new Request(plan.name(), plan.autoDamageControl(), raise);
            return setDown(level, site.get(), request, title, Templates.blueprint(plan.id()), plan.anchor(),
                plan.excavate(), plan.rotation(), plan.mirror(), Optional.of(plan.id()));
        }
        var plan = (Construction.Pattern) drawing;
        var pattern = Patterns.find(plan.id());
        if (pattern.isEmpty() || !pattern.get().accepts(plan.hint())
                || plan.hint() instanceof Hint.Path path && path.points().size() > Hint.MOST_POINTS) {
            return refused(Status.UNKNOWN_PATTERN_OR_MARK,
                Component.translatable("folkways.draft.unknown", plan.id().toString()));
        }
        Chosen settings;
        try {
            settings = SurvivalCommissions.settings(pattern.get(), plan.settings());
        } catch (IllegalArgumentException | java.util.NoSuchElementException invalid) {
            return refused(Status.INVALID_SETTINGS,
                Component.translatable("folkways.refusal.commission.invalid_setting_value"));
        }
        var request = new Request(plan.name(), plan.autoDamageControl(), raise);
        return pattern(level, site.get(), request, pattern.get(), plan.hint(), settings, plan.facing(),
            Optional.empty());
    }

    private static CompletableFuture<Result> refused(Status status, Component why) {
        return CompletableFuture.completedFuture(new Result(status, Optional.empty(), why));
    }

    private static CompletableFuture<Result> filed(Optional<BlueprintBuildOrder> order) {
        if (order.isEmpty()) {
            return refused(Status.TOO_MANY_ORDERS,
                Component.translatable("folkways.blueprint.too_many", BlueprintBook.MAX_BUILD_ORDERS));
        }
        return CompletableFuture.completedFuture(new Result(Status.COMMISSIONED, Optional.of(order.get().id()),
            Component.translatable("folkways.blueprint.placed", order.get().name())));
    }

    /** Draws the pattern over the mark and files it; what the colony said comes back on the server's thread. */
    public static CompletableFuture<Said> commission(ServerLevel level, Colony colony, ResourceLocation id, CompoundTag hint,
            CompoundTag settings, Direction facing, String siteName, Optional<UUID> playerId, String playerName) {
        Optional<BuildPresence> site = BuildContent.presenceIn(colony.service(BuildContent.ID, Object.class));
        Optional<Pattern> pattern = Patterns.find(id);
        Optional<Hint> drawn = Hint.load(hint);
        if (site.isEmpty() || pattern.isEmpty() || drawn.isEmpty() || !pattern.get().accepts(drawn.get())) {
            return CompletableFuture.completedFuture(
                new Said(false, Component.translatable("folkways.draft.unknown", id.toString())));
        }
        return file(level, site.get(), pattern.get(), drawn.get(), Chosen.load(pattern.get().knobs(), settings),
            facing, siteName, playerId, playerName, Optional.empty());
    }

    static CompletableFuture<Said> file(ServerLevel level, BuildPresence site, Pattern pattern, Hint hint,
            Chosen settings, Direction facing, String siteName, Optional<UUID> playerId, String playerName,
            Optional<String> source) {
        var request = new Request(siteName, true, false, playerId, playerName, () -> true);
        return pattern(level, site, request, pattern, hint, settings, facing, source)
            .thenApply(result -> new Said(result.filed(), result.message()));
    }

    static CompletableFuture<Result> pattern(ServerLevel level, BuildPresence site, Request request,
            Pattern pattern, Hint hint, Chosen settings, Direction facing, Optional<String> source) {
        return Rounds.drawOnce(level, pattern, hint, settings, facing).thenCompose(once -> {
            if (!(once instanceof Rounds.Once.Drafted draft)) {
                return refused(Status.DRAWING_REFUSED, ((Rounds.Once.Refused) once).why());
            }
            if (request.cancelled(site)) {
                return refused(Status.CANCELLED, Component.empty());
            }
            CompoundTag saved = maintenance(settings.save(), request.autoDamageControl());
            if (request.raise()) {
                // An inline drawing has no library entry whose completion script can be looked up.
                String key = source.isPresent() ? pattern.id().toString() : "pattern:" + pattern.id();
                return raised(level, site, draft.blueprint(), draft.corner(), key, saved, facing, draft.marks(),
                    request.playerId(), request.name(), () -> false, () -> true);
            }
            try {
                return filed(site.file(level, draft.blueprint(), draft.corner(), request.name(), request.playerId(),
                    request.playerName(), pattern.id(), hint, saved, facing, source, draft.marks()));
            } catch (StructureCompat.Failure failed) {
                return refused(Status.INVALID_BLUEPRINT, failed.component());
            }
        });
    }

    static CompletableFuture<Result> setDown(ServerLevel level, BuildPresence site, Request request,
            String name, Optional<CompoundTag> file, BlockPos anchor, boolean excavate, Rotation rotation,
            Mirror mirror, Optional<ResourceLocation> source) {
        if (file.isEmpty()) {
            return refused(Status.UNKNOWN_BLUEPRINT, Component.translatable("folkways.blueprint.unreadable"));
        }
        StructureNbt.AirMeaning air = excavate ? StructureNbt.AirMeaning.EXCAVATE : StructureNbt.AirMeaning.UNCONSTRAINED;
        Optional<Blueprint> shape = read(file.get(), level, name, air, BlueprintBook.maxCaptureBlocks());
        if (shape.isEmpty()) {
            return refused(Status.INVALID_BLUEPRINT, whyNot(file.get(), level, name, air));
        }
        var drawing = Drafting.prepare(() -> shape.get().transformed(rotation, mirror)
            .orElseThrow(StructureCompat::invalid)).thenCompose(Blueprint::prepare);
        return drawing.handleAsync((prepared, failure) -> {
            if (request.cancelled(site)) {
                return refused(Status.CANCELLED, Component.empty());
            }
            if (failure != null) {
                Throwable cause = failure;
                while (cause.getCause() != null) {
                    cause = cause.getCause();
                }
                return refused(Status.INVALID_BLUEPRINT, cause instanceof StructureCompat.Failure invalid
                    ? invalid.component() : Component.translatable("folkways.refusal.build.micro_data_invalid"));
            }
            String key = "blueprint:" + source.map(ResourceLocation::toString).orElse(prepared.id().toString());
            Direction facing = rotation.rotate(Direction.NORTH);
            if (request.raise()) {
                var settings = maintenance(new CompoundTag(), request.autoDamageControl());
                return raised(level, site, prepared, anchor, key, settings,
                    facing, Marks.EMPTY, request.playerId(), request.name(), () -> false, () -> true);
            }
            try {
                return filed(site.file(level, prepared, anchor, request.name(), request.playerId(),
                    request.playerName(), key, facing, request.autoDamageControl()));
            } catch (StructureCompat.Failure failed) {
                return refused(Status.INVALID_BLUEPRINT, failed.component());
            }
        }, level.getServer()).thenCompose(result -> result);
    }

    static CompletableFuture<Result> raised(ServerLevel level, BuildPresence site, Blueprint blueprint,
            BlockPos anchor, String source, CompoundTag settings, Direction facing, Marks marks,
            Optional<UUID> playerId) {
        return raised(level, site, blueprint, anchor, source, settings, facing, marks, playerId, "", () -> false,
            () -> true);
    }

    static CompletableFuture<Result> raised(ServerLevel level, BuildPresence site, Blueprint blueprint,
            BlockPos anchor, String source, CompoundTag settings, Direction facing, Marks marks,
            Optional<UUID> playerId, String name, BooleanSupplier paused, BooleanSupplier wanted) {
        Blueprint confirmed;
        CompletableFuture<Void> printing;
        try {
            confirmed = blueprint.confirm(level);
            printing = SchematicPlacement.print(level, confirmed, anchor, paused,
                () -> site.active() && wanted.getAsBoolean());
        } catch (StructureCompat.Failure failed) {
            return refused(Status.RAISE_FAILED, failed.component());
        }
        return printing.handle((done, failure) -> {
            if (failure != null) {
                Throwable cause = failure instanceof CompletionException wrapped
                    && wrapped.getCause() != null ? wrapped.getCause() : failure;
                if (cause instanceof CancellationException) {
                    return new Result(Status.CANCELLED, Optional.empty(), Component.empty());
                }
                if (cause instanceof StructureCompat.Failure refused) {
                    return new Result(Status.RAISE_FAILED, Optional.empty(), refused.component());
                }
                throw new CompletionException(cause);
            }
            for (Joint joint : confirmed.joints()) {
                Joint between = joint.moved(anchor);
                Joints.joiner().cost(level, between.from(), between.to())
                    .ifPresent(cost -> Joints.joiner().join(level, between.from(), between.to(), cost));
            }
            UUID id = site.raised(level, confirmed, anchor, source, settings, facing, marks, playerId, name);
            return new Result(Status.RAISED, Optional.of(id), Component.translatable("folkways.blueprint.raised",
                confirmed.name()));
        });
    }

    static CompoundTag maintenance(CompoundTag settings, boolean enabled) {
        settings.putBoolean("autoDamageControl", enabled);
        return settings;
    }

    private static Component whyNot(CompoundTag file, ServerLevel level, String name,
            StructureNbt.AirMeaning airMeaning) {
        return read(file, level, name, airMeaning, Integer.MAX_VALUE).isPresent()
            ? Component.translatable("folkways.blueprint.too_large", BlueprintBook.maxCaptureBlocks())
            : Component.translatable("folkways.blueprint.unreadable");
    }

    private static Optional<Blueprint> read(CompoundTag file, ServerLevel level, String name,
            StructureNbt.AirMeaning airMeaning, int maxCells) {
        return StructureNbt.toBlueprint(file, level.registryAccess(), UUID.randomUUID(), name,
            level.getGameTime(), airMeaning, maxCells);
    }
}
