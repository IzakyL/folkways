package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.ui.Placing;
import io.github.izakyl.folkways.core.front.client.SelectorWindow;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.build.draft.client.LocalPatterns;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A blueprint taken off the page and held with the book: it is set down by its name when it is the server's, and
 * sent whole when it is the player's own. One the server holds just the same is the server's.
 */
@OnlyIn(Dist.CLIENT)
public final class HeldBlueprints {

    private static final String STRUCTURE = ".nbt";

    private HeldBlueprints() {
    }

    public static void install() {
        BlueprintsPage.install(HeldBlueprints::shelf, entry -> take(entry, () -> {
            Player player = Minecraft.getInstance().player;
            if (player != null) {
                player.closeContainer();
            }
        }));
        Placing.shelve(new Placing.Shelf("folkways.tab.blueprints", ResourceLocation.withDefaultNamespace("map"),
            HeldBlueprints::pick).in(Category.CONSTRUCTION));
    }

    // The same dialog on a screen of its own, which goes back to the view once a blueprint is picked.
    private static void pick() {
        SelectorWindow.open(Minecraft.getInstance().screen, Component.translatable("folkways.tab.blueprints"),
            host -> BlueprintsPage.open(host, shelf(), entry -> take(entry, () -> {
            })));
    }

    private static List<BlueprintsPage.Entry> shelf() {
        Map<ResourceLocation, CompoundTag> offered = Templates.offeredFiles();
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return List.of();
        }
        Map<ResourceLocation, CompoundTag> mine = new LinkedHashMap<>();
        LocalPatterns.walk(Templates.BLUEPRINTS, STRUCTURE, Templates.BLUEPRINT, (id, file) ->
            LocalPatterns.readStructure(file).filter(tag -> BlueprintShelf.owner(tag).isEmpty()
                && !Objects.equals(tag, offered.get(id))
                && !Minecraft.getInstance().hasSingleplayerServer())
                .ifPresent(tag -> mine.put(id, tag)));
        List<BlueprintsPage.Entry> entries = new ArrayList<>();
        offered.keySet().stream().filter(Templates::isBlueprint).sorted().forEach(id ->
            entries.add(new BlueprintsPage.Entry(id, Component.literal(nameOf(id)),
                BlueprintShelf.owner(offered.get(id)).filter(player.getUUID()::equals).isPresent(), false, offered.get(id))));
        mine.forEach((id, tag) -> entries.add(new BlueprintsPage.Entry(id, Component.literal(nameOf(id)), true, true, tag)));
        return entries;
    }

    static void edit(BlueprintsPage.Entry entry, BlueprintShelf.Action action, String name) {
        Player player = Minecraft.getInstance().player;
        if (player == null || !entry.own()) {
            return;
        }
        try {
            if (entry.local() && action == BlueprintShelf.Action.RENAME) {
                String old = BlueprintShelf.path(entry.id());
                BlueprintShelf.rename(old, BlueprintShelf.renamed(old, name), false);
                return;
            }
            if (entry.local() && action == BlueprintShelf.Action.DELETE) {
                BlueprintShelf.delete(BlueprintShelf.path(entry.id()), false);
                return;
            }
            Optional<UUID> colony = Books.heldColony(player);
            if (colony.isEmpty()) {
                throw new BlueprintShelf.Refusal("not_owner");
            }
            if (entry.local() && action == BlueprintShelf.Action.SHARE) {
                byte[] bytes = Held.bytesOf(entry.file()).filter(BlueprintUploads::fits)
                    .orElseThrow(() -> new BlueprintShelf.Refusal("too_big_to_send"));
                int size = UploadBlueprintPacket.MAX_BYTES;
                int count = (bytes.length + size - 1) / size;
                for (int index = 0; index < count; index++) {
                    int from = index * size;
                    PacketDistributor.sendToServer(new BlueprintChunkPacket(index, count,
                        Arrays.copyOfRange(bytes, from, Math.min(bytes.length, from + size))));
                }
                action = BlueprintShelf.Action.IMPORT;
            }
            PacketDistributor.sendToServer(new EditBlueprintPacket(colony.get(), entry.id(), action, name));
        } catch (BlueprintShelf.Refusal refused) {
            player.displayClientMessage(Component.translatable(refused.key), true);
        } catch (IOException failed) {
            player.displayClientMessage(Component.translatable("folkways.blueprints.edit_failed"), true);
        }
    }

    // away puts the list out of the way once the blueprint is in hand.
    private static void take(BlueprintsPage.Entry entry, Runnable away) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        Level level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        Optional<CompoundTag> file = Optional.ofNullable(entry.file());
        int most = player.isCreative() ? Integer.MAX_VALUE : FolkwaysConfig.maxBuildCells();
        Optional<Blueprint> blueprint = file.flatMap(tag -> StructureNbt.toBlueprint(tag, level.registryAccess(),
            UUID.randomUUID(), nameOf(entry.id()), 0L, StructureNbt.AirMeaning.UNCONSTRAINED, most));
        if (blueprint.isEmpty()) {
            player.displayClientMessage(file.isPresent()
                ? Component.translatable("folkways.blueprint.too_large", most)
                : Component.translatable("folkways.blueprint.unreadable"), true);
            return;
        }
        try {
            blueprint.get().compatible();
        } catch (io.github.izakyl.folkways.core.work.api.StructureCompat.Failure failed) {
            player.displayClientMessage(failed.component(), true);
            return;
        }
        away.run();
        Placing.hold(new Held(entry, file.get(), blueprint.get()));
    }

    private static String nameOf(ResourceLocation id) {
        String path = id.getPath();
        return FileNames.decodePath(path.substring(path.lastIndexOf('/') + 1));
    }

    private record Held(BlueprintsPage.Entry entry, CompoundTag file, Blueprint blueprint) implements Placing.Held {

        @Override
        public Component name() {
            return entry.name();
        }

        @Override
        public List<Ghost> blocks(Rotation rotation, Mirror mirror) {
            return blueprint.transformed(rotation, mirror)
                .map(turned -> turned.blocks().stream().map(block -> new Ghost(block.offset(), block.state(),
                    block.data().payload(block.state()))).toList())
                .orElse(List.of());
        }

        @Override
        public void place(BlockPos corner, Rotation rotation, Mirror mirror) {
            BlueprintHandoffPanel.open(MissingBlocks.warning(blueprint.missing()), blueprint.assembly().isPresent(),
                (excavate, siteName, raise, autoDamageControl, hull) -> {
                    if (send(corner, rotation, mirror, excavate, siteName, raise, autoDamageControl, hull)) {
                        Placing.drop();
                    }
                });
        }

        private boolean send(BlockPos corner, Rotation rotation, Mirror mirror, boolean excavate, String siteName,
                boolean raise, boolean autoDamageControl, Hull chosen) {
            Player player = Minecraft.getInstance().player;
            Optional<UUID> colony = player == null ? Optional.empty() : Books.heldColony(player);
            if (colony.isEmpty()) {
                if (player != null) {
                    player.displayClientMessage(Component.translatable(BlueprintHandoffPanel.TOKEN + ".no_book"), true);
                }
                return false;
            }
            // A blueprint set down on a ship is built into it.
            Hull hull = Hull.at(player.level(), corner, chosen);
            if (!entry.local()) {
                PacketDistributor.sendToServer(new PlaceBlueprintPacket(colony.get(), entry.id(), siteName, corner,
                    excavate, rotation, mirror, raise, autoDamageControl, hull));
                return true;
            }
            Optional<byte[]> bytes = bytesOf(file).filter(BlueprintUploads::fits);
            if (bytes.isEmpty()) {
                player.displayClientMessage(Component.translatable("folkways.blueprints.too_big_to_send"), true);
                return false;
            }
            BlueprintUploads.send(new UploadBlueprintPacket(colony.get(), nameOf(entry.id()), siteName, bytes.get(),
                corner, excavate, rotation, mirror, raise, autoDamageControl, hull), PacketDistributor::sendToServer);
            return true;
        }

        private static Optional<byte[]> bytesOf(CompoundTag file) {
            try (ByteArrayOutputStream written = new ByteArrayOutputStream()) {
                NbtIo.writeCompressed(file, written);
                return Optional.of(written.toByteArray());
            } catch (IOException | RuntimeException unwritable) {
                return Optional.empty();
            }
        }
    }
}
