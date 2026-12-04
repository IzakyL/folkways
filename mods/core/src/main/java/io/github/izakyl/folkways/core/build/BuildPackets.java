package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.Joints;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class BuildPackets {

    static final String HULL_UNAVAILABLE = "folkways.build.hull.unavailable";

    private BuildPackets() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(EditBlueprintPacket.TYPE, EditBlueprintPacket.STREAM_CODEC, BuildPackets::handleEdit)
            .playToServer(CaptureBlueprintPacket.TYPE, CaptureBlueprintPacket.STREAM_CODEC, BuildPackets::handleCapture)
            .playToServer(BlueprintChunkPacket.TYPE, BlueprintChunkPacket.STREAM_CODEC,
                BuildPackets::handleChunk)
            .playToServer(UploadBlueprintPacket.TYPE, UploadBlueprintPacket.STREAM_CODEC,
                BuildPackets::handleUpload)
            .playToServer(PlaceBlueprintPacket.TYPE, PlaceBlueprintPacket.STREAM_CODEC,
                BuildPackets::handlePlace)
            .playToServer(CommissionPacket.TYPE, CommissionPacket.STREAM_CODEC, BuildPackets::handleCommission);
    }

    private static void handleCapture(CaptureBlueprintPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                || Books.actingFor(player, packet.colony()).isEmpty()) {
                return;
            }
            Optional<LibraryPath> name = LibraryPath.of(packet.name());
            if (name.isEmpty()) {
                refuse(player, Component.translatable("folkways.blueprints.capture.name_invalid"));
                return;
            }
            ServerLevel level = player.serverLevel();
            try {
                var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(packet.from(), packet.to());
                CompoundTag file = BlueprintCapture.read(level, box, pos -> level.mayInteract(player, pos));
                var colony = Books.actingFor(player, packet.colony()).orElseThrow();
                saveCapture(String.join("/", name.get().segments()), BlueprintShelf.owned(file, player.getUUID()),
                    BlueprintCapture.script(colony, level, box));
                Templates.reload(level.getServer().getResourceManager());
                PatternPackets.offerToEveryone(level.getServer());
                player.displayClientMessage(Component.translatable("folkways.blueprints.capture.saved", packet.name()), true);
            } catch (BlueprintShelf.Refusal failed) {
                refuse(player, Component.translatable(failed.key));
            } catch (StructureCompat.Failure failed) {
                refuse(player, failed.component());
            } catch (IllegalArgumentException | IOException failed) {
                refuse(player, Component.translatable("folkways.blueprints.capture.failed"));
            }
        });
    }

    static void saveCapture(String name, CompoundTag file, Optional<String> script) throws IOException {
        byte[] bytes;
        try (ByteArrayOutputStream written = new ByteArrayOutputStream()) {
            NbtIo.writeCompressed(file, written);
            bytes = written.toByteArray();
        }
        if (!BlueprintUploads.fits(bytes)) {
            throw new IllegalArgumentException("Capture exceeds the upload limit");
        }
        Path blueprint = Templates.BLUEPRINTS.path().resolve(name + ".nbt");
        Path piece = Templates.SHELF.path().resolve(name + ".nbt");
        Path post = Templates.BLUEPRINTS.path().resolve(name + ".star");
        if (Files.exists(blueprint) || Files.exists(piece) || Files.exists(post)) {
            throw new BlueprintShelf.Refusal("name_taken");
        }
        Files.createDirectories(blueprint.getParent());
        Files.createDirectories(piece.getParent());
        Files.write(blueprint, bytes, StandardOpenOption.CREATE_NEW);
        try {
            Files.write(piece, bytes, StandardOpenOption.CREATE_NEW);
            if (script.isPresent()) {
                Files.writeString(post, script.get(), StandardOpenOption.CREATE_NEW);
            }
        } catch (IOException failed) {
            Files.deleteIfExists(blueprint);
            Files.deleteIfExists(piece);
            Files.deleteIfExists(post);
            throw failed;
        }
    }

    private static void handleEdit(EditBlueprintPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (Books.actingFor(player, packet.colony()).isEmpty()) {
                refuse(player, Component.translatable("folkways.blueprints.not_owner"));
                return;
            }
            try {
                if (packet.action() == BlueprintShelf.Action.IMPORT) {
                    if (!BlueprintShelf.loose(packet.id())) {
                        throw new BlueprintShelf.Refusal("name_invalid");
                    }
                    CompoundTag file = BlueprintUploads.assembled(player.getUUID()).flatMap(BuildPackets::readStructure)
                        .orElseThrow(() -> new BlueprintShelf.Refusal("edit_failed"));
                    CompoundTag owned = BlueprintShelf.owned(file, player.getUUID());
                    saveCapture(BlueprintShelf.path(packet.id()), owned, Optional.empty());
                    BlueprintShelf.edit(packet.id(), owned, player.getUUID(), packet.colony(),
                        BlueprintShelf.Action.SHARE, "");
                } else {
                    CompoundTag file = Templates.blueprint(packet.id())
                        .orElseThrow(() -> new BlueprintShelf.Refusal("not_owner"));
                    BlueprintShelf.edit(packet.id(), file, player.getUUID(), packet.colony(), packet.action(), packet.name());
                }
                Templates.reload(player.server.getResourceManager());
                PatternPackets.offerToEveryone(player.server);
            } catch (BlueprintShelf.Refusal failed) {
                refuse(player, Component.translatable(failed.key));
            } catch (IOException | RuntimeException failed) {
                refuse(player, Component.translatable("folkways.blueprints.edit_failed"));
            }
        });
    }

    private static void handleChunk(BlueprintChunkPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> BlueprintUploads.accept(context.player().getUUID(), packet));
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        BlueprintUploads.forget(event.getEntity().getUUID());
    }

    private static void handleUpload(UploadBlueprintPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            byte[] bytes = packet.file().length > 0 ? packet.file()
                : BlueprintUploads.assembled(player.getUUID()).orElse(packet.file());
            Optional<String> name = LibraryPath.of(packet.name()).map(LibraryPath::name);
            Drafting.prepare(() -> name.flatMap(ignored -> readStructure(bytes)))
                .thenAccept(file -> player.server.execute(() -> {
                    if (!player.isRemoved()) {
                        setDown(player, packet.colonyId(), name.orElse(""), file, packet.siteName(), packet.anchor(),
                            packet.airIsEmpty(), packet.rotation(), packet.mirror(), packet.raiseInCreative(),
                            packet.autoDamageControl(), packet.hull(), Optional.empty());
                    }
                }));
        });
    }

    private static void handlePlace(PlaceBlueprintPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            String path = packet.blueprint().getPath();
            setDown(player, packet.colonyId(), FileNames.decodePath(path.substring(path.lastIndexOf('/') + 1)),
                Templates.blueprint(packet.blueprint()).filter(file -> PatternPackets.visible(player, file)), packet.siteName(), packet.anchor(), packet.airIsEmpty(),
                packet.rotation(), packet.mirror(), packet.raiseInCreative(), packet.autoDamageControl(),
                packet.hull(), Optional.of(packet.blueprint()));
        });
    }

    // A structure file set down whole at anchor, turned and flipped so: filed with the colony, or raised at once.
    private static void setDown(ServerPlayer player, UUID colonyId, String name, Optional<CompoundTag> file,
            String siteName, BlockPos anchor, boolean airIsEmpty, Rotation rotation, Mirror mirror,
            boolean raiseInCreative, boolean autoDamageControl, Hull hull, Optional<ResourceLocation> source) {
        Optional<BuildPresence> site = Books.actingFor(player, colonyId)
            .flatMap(colony -> BuildContent.presenceIn(colony.service(BuildContent.ID, Object.class)));
        if (site.isEmpty()) {
            return;
        }
        boolean raise = raiseInCreative && player.isCreative();
        ServerLevel level = player.serverLevel();
        if (file.isEmpty()) {
            refuse(player, Component.translatable("folkways.blueprint.unreadable"));
            return;
        }
        if (hull instanceof Hull.New && !Shipyards.available()) {
            refuse(player, Component.translatable(HULL_UNAVAILABLE));
            return;
        }
        StructureNbt.AirMeaning airMeaning = airIsEmpty
            ? StructureNbt.AirMeaning.EXCAVATE
            : StructureNbt.AirMeaning.UNCONSTRAINED;
        Optional<Blueprint> shape = read(file.get(), level, name, airMeaning, BlueprintBook.maxCaptureBlocks());
        if (shape.isEmpty()) {
            refuse(player, whyNot(file.get(), level, name, airMeaning));
            return;
        }
        Drafting.prepare(() ->
            shape.get().transformed(rotation, mirror).orElseThrow(StructureCompat::invalid))
            .thenCompose(Blueprint::prepare).whenComplete((prepared, failure) -> level.getServer().execute(() -> {
                if (player.isRemoved()) {
                    return;
                }
                if (failure != null) {
                    Throwable cause = failure;
                    while (cause.getCause() != null) {
                        cause = cause.getCause();
                    }
                    refuse(player, cause instanceof StructureCompat.Failure invalid ? invalid.component()
                        : Component.translatable("folkways.refusal.build.micro_data_invalid"));
                    return;
                }
                filePrepared(player, colonyId, prepared, anchor, siteName, raise, autoDamageControl, hull,
                    "blueprint:" + source.map(ResourceLocation::toString).orElse(prepared.id().toString()),
                    rotation.rotate(Direction.NORTH));
            }));
    }

    private static void filePrepared(ServerPlayer player, UUID colonyId, Blueprint prepared, BlockPos corner,
            String siteName, boolean raise, boolean autoDamageControl, Hull hull, String source, Direction facing) {
        ServerLevel level = player.serverLevel();
        Optional<BuildPresence> site = Books.actingFor(player, colonyId)
            .flatMap(colony -> BuildContent.presenceIn(colony.service(BuildContent.ID, Object.class)));
        if (site.isEmpty()) {
            return;
        }
        Optional<BlockPos> laid = site.get().lay(level, hull, corner, prepared);
        if (laid.isEmpty()) {
            refuse(player, Component.translatable(HULL_UNAVAILABLE));
            return;
        }
        BlockPos anchor = laid.get();
        if (raise) {
            raise(player, site.get(), prepared, anchor, source, maintenance(new CompoundTag(), autoDamageControl),
                facing, Marks.EMPTY);
            return;
        }
        Optional<BlueprintBuildOrder> filed;
        try {
            filed = site.get().file(level, prepared, anchor,
                siteName, Optional.of(player.getUUID()), player.getGameProfile().getName(), source, facing,
                autoDamageControl);
        } catch (StructureCompat.Failure failed) {
            refuse(player, failed.component());
            return;
        } finally {
            site.get().laid(anchor, level);
        }
        if (filed.isEmpty()) {
            refuse(player, Component.translatable("folkways.blueprint.too_many",
                BlueprintBook.MAX_BUILD_ORDERS));
            return;
        }
        player.displayClientMessage(
            Component.translatable("folkways.blueprint.placed", filed.get().name()), true);
    }

    private static void handleCommission(CommissionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            Optional<BuildPresence> site = Books.actingFor(player, packet.colonyId())
                .flatMap(colony -> BuildContent.presenceIn(colony.service(BuildContent.ID, Object.class)));
            if (site.isEmpty()) {
                return;
            }
            Optional<Pattern> pattern = Patterns.find(packet.pattern());
            Optional<Hint> hint = Hint.load(packet.hint());
            if (pattern.isEmpty() || hint.isEmpty() || !pattern.get().accepts(hint.get())) {
                refuse(player, Component.translatable("folkways.draft.unknown", packet.pattern().toString()));
                return;
            }
            ServerLevel level = player.serverLevel();
            Chosen settings;
            try {
                settings = Chosen.load(pattern.get().knobs(), packet.settings());
            } catch (IllegalArgumentException | java.util.NoSuchElementException stale) {
                // A /reload can change the pattern's knobs while the player's panel still holds the old ones.
                refuse(player, Component.translatable("folkways.draft.stale", packet.pattern().toString()));
                return;
            }
            if (packet.hull() instanceof Hull.New && !Shipyards.available()) {
                refuse(player, Component.translatable(HULL_UNAVAILABLE));
                return;
            }
            if (packet.raiseInCreative() && player.isCreative()) {
                raiseOnce(level, player, site.get(), pattern.get(), hint.get(), settings, packet.facing(),
                    packet.autoDamageControl(), packet.hull());
                return;
            }
            Rounds.logged(Commissions.file(level, site.get(), pattern.get(), hint.get(), settings,
                    packet.facing(), packet.siteName(), Optional.of(player.getUUID()),
                    player.getGameProfile().getName(), Optional.empty(), packet.autoDamageControl(), packet.hull())
                .thenAccept(said -> player.displayClientMessage(said.message(), true)));
        });
    }

    private static void raiseOnce(ServerLevel level, ServerPlayer player, BuildPresence site, Pattern pattern, Hint hint,
            Chosen settings, Direction facing, boolean autoDamageControl, Hull hull) {
        if (hint instanceof Hint.Socket socket) {
            Rounds.logged(ShipModules.raise(level, site, pattern, socket, settings, facing, autoDamageControl,
                Optional.of(player.getUUID()), Optional.empty()).thenAccept(said -> refuse(player, said.message())));
            return;
        }
        Rounds.logged(Rounds.drawOnce(level, pattern, hint, settings, facing).thenAccept(once -> {
            if (!(once instanceof Rounds.Once.Drafted drafted)) {
                refuse(player, ((Rounds.Once.Refused) once).why());
                return;
            }
            Optional<BlockPos> laid = site.lay(level, hull, drafted.corner(), drafted.blueprint());
            if (laid.isEmpty()) {
                refuse(player, Component.translatable(HULL_UNAVAILABLE));
                return;
            }
            raise(player, site, drafted.blueprint(), laid.get(), "pattern:" + pattern.id(),
                maintenance(settings.save(), autoDamageControl), facing, drafted.marks());
        }));
    }

    private static void raise(ServerPlayer player, BuildPresence site, Blueprint blueprint, BlockPos anchor,
            String source, CompoundTag settings, Direction facing, Marks marks) {
        Rounds.logged(raised(player.serverLevel(), site, blueprint, anchor, source, settings, facing, marks,
            Optional.of(player.getUUID())).whenComplete((result, failure) -> site.laid(anchor, player.serverLevel()))
            .thenAccept(result -> {
            if (!player.isRemoved()) {
                refuse(player, result.message());
            }
        }));
    }

    /**
     * Sets the blueprint down at once, as creative Build now does, and joins its joints. Completes with what to tell
     * the player: that it was raised, or why it could not be.
     */
    static CompletableFuture<Commissioning.Result> raised(ServerLevel level, BuildPresence site, Blueprint blueprint,
            BlockPos anchor, String source, CompoundTag settings, Direction facing, Marks marks,
            Optional<UUID> playerId) {
        return raised(level, site, blueprint, anchor, source, settings, facing, marks, playerId, () -> false);
    }

    static CompletableFuture<Commissioning.Result> raised(ServerLevel level, BuildPresence site, Blueprint blueprint,
            BlockPos anchor, String source, CompoundTag settings, Direction facing, Marks marks,
            Optional<UUID> playerId, BooleanSupplier paused) {
        return raised(level, site, blueprint, anchor, source, settings, facing, marks, playerId, paused, () -> true);
    }

    static CompletableFuture<Commissioning.Result> raised(ServerLevel level, BuildPresence site, Blueprint blueprint,
            BlockPos anchor, String source, CompoundTag settings, Direction facing, Marks marks,
            Optional<UUID> playerId, BooleanSupplier paused, BooleanSupplier wanted) {
        Blueprint confirmed;
        try {
            confirmed = blueprint.confirm(level);
        } catch (StructureCompat.Failure failed) {
            return CompletableFuture.completedFuture(new Commissioning.Result(false, failed.component(),
                Optional.of("raise_failed")));
        }
        return SchematicPlacement.print(level, confirmed, anchor, paused, wanted).handle((done, failure) -> {
            if (failure != null) {
                Throwable cause = failure instanceof java.util.concurrent.CompletionException wrapped
                    && wrapped.getCause() != null ? wrapped.getCause() : failure;
                if (cause instanceof java.util.concurrent.CancellationException) {
                    return new Commissioning.Result(false, Component.empty());
                }
                if (cause instanceof StructureCompat.Failure refused) {
                    return new Commissioning.Result(false, refused.component(), Optional.of("raise_failed"));
                }
                throw new java.util.concurrent.CompletionException(cause);
            }
            for (Joint joint : confirmed.joints()) {
                Joint between = joint.moved(anchor);
                Joints.joiner().cost(level, between.from(), between.to())
                    .ifPresent(cost -> Joints.joiner().join(level, between.from(), between.to(), cost));
            }
            site.raised(level, confirmed, anchor, source, settings, facing, marks, playerId);
            return new Commissioning.Result(true, Component.translatable("folkways.blueprint.raised",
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

    private static Optional<CompoundTag> readStructure(byte[] bytes) {
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
            return Optional.of(NbtIo.readCompressed(in,
                NbtAccounter.create(BlueprintUploads.MOST_BYTES * 32L)));
        } catch (IOException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    private static void refuse(ServerPlayer player, Component why) {
        player.displayClientMessage(why, true);
    }
}
