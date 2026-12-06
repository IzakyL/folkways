package io.github.izakyl.folkways.core.build.draft.client;

import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ui.BoxOffers;
import io.github.izakyl.folkways.core.front.api.ui.PathOffers;
import io.github.izakyl.folkways.core.build.BlueprintUploads;
import io.github.izakyl.folkways.core.build.CommissionPacket;
import io.github.izakyl.folkways.core.build.Hull;
import io.github.izakyl.folkways.core.build.UploadBlueprintPacket;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DraftOffer {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-patterns");

    private static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "draft");
    private static final ResourceLocation ALONG =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "draft_path");

    private DraftOffer() {
    }
    public static void register(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            BoxOffers.register(new BoxOffers.Offer(ID, DraftPanel.TOKEN, ResourceLocation.withDefaultNamespace("paper"),
                (min, max, taking) -> DraftPanel.body(new Hint.Zone(min, max), DraftOffer::send, taking))
                .in(Category.CONSTRUCTION));
            PathOffers.register(new PathOffers.Offer(ALONG, DraftPanel.TOKEN,
                ResourceLocation.withDefaultNamespace("paper"),
                (points, taking) -> DraftPanel.body(new Hint.Path(points), DraftOffer::send, taking))
                .in(Category.CONSTRUCTION));
        });
    }

    private static void send(CompoundTag file, BlockPos anchor, String siteName, boolean raise,
            boolean autoDamageControl, Hull chosen) {
        Optional<UUID> colony = colonyInHand();
        if (colony.isEmpty()) {
            LOGGER.warn("no bound colony book in hand; the drawing was not sent");
            return;
        }
        Hull hull = onShip(anchor, chosen);
        bytesOf(file).ifPresent(bytes -> BlueprintUploads.send(new UploadBlueprintPacket(
            colony.get(), ID.getPath(), siteName, bytes, anchor, true, Rotation.NONE, Mirror.NONE, raise,
            autoDamageControl, hull),
            PacketDistributor::sendToServer));
    }

    static boolean fits(CompoundTag file) {
        return bytesOf(file).isPresent();
    }

    static void commission(Pattern pattern, Hint hint, Chosen settings, Direction facing, String siteName,
            boolean raise, boolean autoDamageControl, Hull chosen) {
        Optional<UUID> colony = colonyInHand();
        if (colony.isEmpty()) {
            LOGGER.warn("no bound colony book in hand; the drawing was not sent");
            return;
        }
        Hull hull = onShip(hint.anchor(), chosen);
        PacketDistributor.sendToServer(new CommissionPacket(colony.get(), pattern.id(), hint.save(),
            settings.save(), facing, siteName, raise, autoDamageControl, hull));
    }

    // A drawing whose mark lies aboard a ship is built into that ship.
    static Hull onShip(BlockPos at, Hull chosen) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? chosen : Hull.at(minecraft.level, at, chosen);
    }

    private static Optional<UUID> colonyInHand() {
        Player player = Minecraft.getInstance().player;
        return player == null ? Optional.empty() : Books.heldColony(player);
    }

    private static Optional<byte[]> bytesOf(CompoundTag file) {
        try (ByteArrayOutputStream written = new ByteArrayOutputStream()) {
            NbtIo.writeCompressed(file, written);
            byte[] bytes = written.toByteArray();
            if (!BlueprintUploads.fits(bytes)) {
                LOGGER.warn("the drawing came to {} bytes, over the {} an upload carries",
                    bytes.length, BlueprintUploads.MOST_BYTES);
                return Optional.empty();
            }
            return Optional.of(bytes);
        } catch (IOException unwritable) {
            LOGGER.error("cannot write the drawing: {}", unwritable.getMessage());
            return Optional.empty();
        }
    }
}
