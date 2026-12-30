package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.api.Construction;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.Joints;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class BuildPackets {

    private BuildPackets() {
    }

    static void register(PlayChannel channel) {
        channel.toServer(EditBlueprintPacket.TYPE, EditBlueprintPacket.STREAM_CODEC, BuildPackets::handleEdit);
        channel.toServer(CaptureBlueprintPacket.TYPE, CaptureBlueprintPacket.STREAM_CODEC, BuildPackets::handleCapture);
        channel.toServer(BlueprintChunkPacket.TYPE, BlueprintChunkPacket.STREAM_CODEC, BuildPackets::handleChunk);
        channel.toServer(UploadBlueprintPacket.TYPE, UploadBlueprintPacket.STREAM_CODEC, BuildPackets::handleUpload);
        channel.toServer(PlaceBlueprintPacket.TYPE, PlaceBlueprintPacket.STREAM_CODEC, BuildPackets::handlePlace);
        channel.toServer(CommissionPacket.TYPE, CommissionPacket.STREAM_CODEC, BuildPackets::handleCommission);
    }

    static void handleCapture(CaptureBlueprintPacket packet, ServerPlayer player) {
        if (Books.actingFor(player, packet.colony()).isEmpty()) {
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
        if (BlueprintShelf.occupied(name)) {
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

    static void handleEdit(EditBlueprintPacket packet, ServerPlayer player) {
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
    }

    static void handleChunk(BlueprintChunkPacket packet, ServerPlayer player) {
        BlueprintUploads.accept(player.getUUID(), packet);
    }

    static void handleUpload(UploadBlueprintPacket packet, ServerPlayer player) {
        byte[] bytes = packet.file().length > 0 ? packet.file()
            : BlueprintUploads.assembled(player.getUUID()).orElse(packet.file());
        Optional<String> name = LibraryPath.of(packet.name()).map(LibraryPath::name);
        Drafting.prepare(() -> name.flatMap(ignored -> readStructure(bytes)))
            .thenAccept(file -> player.server.execute(() -> {
                if (!player.isRemoved()) {
                    setDown(player, packet.colonyId(), name.orElse(""), file, packet.siteName(), packet.anchor(),
                        packet.airIsEmpty(), packet.rotation(), packet.mirror(), packet.raiseInCreative(),
                        packet.autoDamageControl(), Optional.empty());
                }
            }));
    }

    static void handlePlace(PlaceBlueprintPacket packet, ServerPlayer player) {
        String path = packet.blueprint().getPath();
        setDown(player, packet.colonyId(), FileNames.decodePath(path.substring(path.lastIndexOf('/') + 1)),
            Templates.blueprint(packet.blueprint()).filter(file -> PatternPackets.visible(player, file)), packet.siteName(), packet.anchor(), packet.airIsEmpty(),
            packet.rotation(), packet.mirror(), packet.raiseInCreative(), packet.autoDamageControl(),
            Optional.of(packet.blueprint()));
    }

    // A structure file set down whole at anchor, turned and flipped so: filed with the colony, or raised at once.
    private static void setDown(ServerPlayer player, UUID colonyId, String name, Optional<CompoundTag> file,
            String siteName, BlockPos anchor, boolean airIsEmpty, Rotation rotation, Mirror mirror,
            boolean raiseInCreative, boolean autoDamageControl, Optional<ResourceLocation> source) {
        Optional<BuildPresence> site = Books.actingFor(player, colonyId)
            .flatMap(colony -> BuildContent.presenceIn(colony.service(BuildContent.ID, Object.class)));
        if (site.isEmpty()) {
            return;
        }
        var request = request(player, colonyId, siteName, autoDamageControl, raiseInCreative);
        Rounds.logged(Commissions.setDown(player.serverLevel(), site.get(), request, name, file, anchor, airIsEmpty,
            rotation, mirror, source).thenAccept(result -> tell(player, result)));
    }

    // Preparing a drawing can take several ticks. Check the player's authority again before accepting it.
    private static Commissions.Request request(ServerPlayer player, UUID colonyId, String siteName,
            boolean autoDamageControl, boolean raiseInCreative) {
        ServerLevel level = player.serverLevel();
        boolean raise = raiseInCreative && player.isCreative();
        return new Commissions.Request(raise ? "" : siteName, autoDamageControl, raise, Optional.of(player.getUUID()),
            player.getGameProfile().getName(), () -> !player.isRemoved() && player.serverLevel() == level
                && (!raise || player.isCreative()) && Books.actingFor(player, colonyId).isPresent());
    }

    private static void tell(ServerPlayer player, Construction.Result result) {
        if (!player.isRemoved() && result.status() != Construction.Status.CANCELLED) {
            player.displayClientMessage(result.message(), true);
        }
    }

    static void handleCommission(CommissionPacket packet, ServerPlayer player) {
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
        var request = request(player, packet.colonyId(), packet.siteName(), packet.autoDamageControl(),
            packet.raiseInCreative());
        Rounds.logged(Commissions.pattern(level, site.get(), request, pattern.get(), hint.get(), settings,
            packet.facing(), Optional.empty()).thenAccept(result -> tell(player, result)));
    }

    private static Optional<CompoundTag> readStructure(byte[] bytes) {
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
            return Optional.of(BlueprintNbt.readCompressed(in, BlueprintUploads.MOST_BYTES * 32L));
        } catch (IOException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    private static void refuse(ServerPlayer player, Component why) {
        player.displayClientMessage(why, true);
    }
}
