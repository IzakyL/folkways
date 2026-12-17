package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipStyle;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * What the ship editor needs from the server: the ship styles, the colony's built ships, and where its work goes.
 * The editor draws rooms itself from the pattern library every player already holds.
 */
public final class ShipEditorPackets {

    static final String TOKEN = "folkways.ship_editor";
    private static final int MOST_SHIPS = 64;

    private static Consumer<List<Ship>> listed = ships -> { };

    private ShipEditorPackets() {
    }

    /** A built ship the editor can open: its record and the assembly it was built from. */
    public record Ship(UUID id, String name, CompoundTag assembly) {
        static final StreamCodec<RegistryFriendlyByteBuf, Ship> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Ship::id, ByteBufCodecs.stringUtf8(256), Ship::name,
            ByteBufCodecs.COMPOUND_TAG, Ship::assembly, Ship::new);
    }

    public record Styles(List<ShipStyle> styles) implements CustomPacketPayload {
        public static final Type<Styles> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "ship_styles"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Styles> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeVarInt(packet.styles().size());
                for (ShipStyle style : packet.styles()) {
                    buffer.writeResourceLocation(style.id());
                    buffer.writeVarInt(style.moduleRequirements().size());
                    style.moduleRequirements().forEach((module, mods) -> {
                        buffer.writeResourceLocation(module);
                        strings(buffer, mods);
                    });
                    strings(buffer, style.requires());
                }
            }, buffer -> {
                int count = Math.min(buffer.readVarInt(), 256);
                List<ShipStyle> styles = new ArrayList<>();
                for (int index = 0; index < count; index++) {
                    ResourceLocation id = buffer.readResourceLocation();
                    int modules = Math.min(buffer.readVarInt(), 256);
                    Map<ResourceLocation, List<String>> requirements = new LinkedHashMap<>();
                    for (int at = 0; at < modules; at++) {
                        requirements.put(buffer.readResourceLocation(), strings(buffer));
                    }
                    styles.add(new ShipStyle(id, requirements, strings(buffer)));
                }
                return new Styles(styles);
            });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Save the assembly: into the ship record {@code building} names, or else as a blueprint called {@code name}. */
    public record Save(UUID colony, String name, CompoundTag assembly, Optional<UUID> building, boolean replace)
            implements CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "save_ship"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Save::colony, ByteBufCodecs.stringUtf8(128), Save::name,
            ByteBufCodecs.COMPOUND_TAG, Save::assembly, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Save::building,
            ByteBufCodecs.BOOL, Save::replace, Save::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Ask(UUID colony) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "ask_ships"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Ask::colony, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Ships(List<Ship> ships) implements CustomPacketPayload {
        public static final Type<Ships> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "ships"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ships> CODEC = StreamCodec.composite(
            Ship.CODEC.apply(ByteBufCodecs.list(MOST_SHIPS)), Ships::ships, Ships::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToClient(Styles.TYPE, Styles.CODEC, (packet, context) ->
                context.enqueueWork(() -> ShipStyles.acceptFromServer(byId(packet.styles()))))
            .playToClient(Ships.TYPE, Ships.CODEC, (packet, context) ->
                context.enqueueWork(() -> listed.accept(packet.ships())))
            .playToServer(Ask.TYPE, Ask.CODEC, ShipEditorPackets::handleAsk)
            .playToServer(Save.TYPE, Save.CODEC, ShipEditorPackets::handleSave);
    }

    /** Where the client hears the colony's ships. */
    public static void install(Consumer<List<Ship>> hears) {
        listed = hears;
    }

    public static void offerStyles(ServerPlayer player) {
        if (player.connection.hasChannel(Styles.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Styles(List.copyOf(ShipStyles.all().values())));
        }
    }

    private static Map<ResourceLocation, ShipStyle> byId(List<ShipStyle> styles) {
        Map<ResourceLocation, ShipStyle> map = new LinkedHashMap<>();
        styles.forEach(style -> map.put(style.id(), style));
        return map;
    }

    /** The colony's finished ships that were built from an assembly. */
    public static List<Ship> ships(Colony colony) {
        return Buildings.all(colony).stream().filter(building -> building.assembly().isPresent()
                && building.anchor().realm() instanceof Realm.Frame)
            .limit(MOST_SHIPS)
            .map(building -> new Ship(building.id(), building.name(), building.assembly().orElseThrow().assembly()
                .save())).toList();
    }

    private static void handleAsk(Ask packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Books.actingFor(player, packet.colony()).ifPresent(colony ->
                    PacketDistributor.sendToPlayer(player, new Ships(ships(colony))));
            }
        });
    }

    private static void handleSave(Save packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            Optional<Colony> colony = Books.actingFor(player, packet.colony());
            if (colony.isEmpty()) {
                return;
            }
            ShipAssembly assembly;
            try {
                assembly = ShipAssembly.load(packet.assembly());
            } catch (RuntimeException unreadable) {
                tell(player, "unreadable");
                return;
            }
            Optional<String> refused = refusal(assembly);
            if (refused.isPresent()) {
                tell(player, refused.get());
                return;
            }
            if (packet.building().isPresent()) {
                edit(colony.get(), player, packet.building().get(), assembly)
                    .thenAccept(filed -> player.server.execute(() -> tell(player, filed ? "ordered" : "not_ordered")));
                return;
            }
            try {
                saveBlueprint(player.server, player.getUUID(), packet.name(), assembly, packet.replace());
                player.displayClientMessage(Component.translatable(TOKEN + ".saved", packet.name()), true);
            } catch (BlueprintShelf.Refusal failed) {
                player.displayClientMessage(Component.translatable(failed.key), true);
            } catch (IOException | RuntimeException failed) {
                tell(player, "not_saved");
            }
        });
    }

    // What stops an assembly being saved: no rooms, or rooms of no style, or of mods this server lacks.
    static Optional<String> refusal(ShipAssembly assembly) {
        if (assembly.rooms().isEmpty()) {
            return Optional.of("empty");
        }
        Optional<ShipStyle> style = ShipStyles.of(assembly.rooms().getFirst().pattern());
        if (style.isEmpty()) {
            return Optional.of("no_style");
        }
        var check = new ShipAssemblies().check(assembly, style.get(), ModList.get()::isLoaded);
        return check.problems().isEmpty() ? Optional.empty() : Optional.of("invalid");
    }

    /** Orders the change into a built ship; completes with whether it was filed. */
    static CompletableFuture<Boolean> edit(Colony colony, ServerPlayer player, UUID building, ShipAssembly assembly) {
        Optional<Building> record = Buildings.all(colony).stream()
            .filter(each -> each.id().equals(building)).findFirst();
        if (record.isEmpty() || !(record.get().anchor().realm() instanceof Realm.Frame frame)) {
            return CompletableFuture.completedFuture(false);
        }
        for (ServerLevel level : player.server.getAllLevels()) {
            if (WorldSpaces.frame(level, frame.structure()).isPresent()) {
                try {
                    return ShipConstruction.edit(colony, level, building, assembly, player.isCreative(),
                        Optional.of(player.getUUID())).thenApply(result -> result.filed());
                } catch (RuntimeException failed) {
                    return CompletableFuture.completedFuture(false);
                }
            }
        }
        return CompletableFuture.completedFuture(false);
    }

    /** Compiles the assembly into the player's own blueprint, over their own one of that name when asked to. */
    static void saveBlueprint(net.minecraft.server.MinecraftServer server, UUID owner, String name,
            ShipAssembly assembly, boolean replace) throws IOException {
        Optional<LibraryPath> path = LibraryPath.of(name);
        if (path.isEmpty()) {
            throw new BlueprintShelf.Refusal("name_invalid");
        }
        String file = String.join("/", path.get().segments());
        var compiled = new ShipAssemblies().compile(assembly, path.get().name(), server.overworld().getGameTime());
        CompoundTag template = compiled.template(SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        if (replace && BlueprintShelf.fromPack(file)) {
            throw new BlueprintShelf.Refusal("not_owner");
        }
        if (replace && Files.exists(BlueprintShelf.file(file, ".nbt"))) {
            CompoundTag old = net.minecraft.nbt.NbtIo.readCompressed(BlueprintShelf.file(file, ".nbt"),
                net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            if (BlueprintShelf.owner(old).filter(owner::equals).isEmpty()) {
                throw new BlueprintShelf.Refusal("not_owner");
            }
            BlueprintShelf.delete(file, true);
        }
        BuildPackets.saveCapture(file, BlueprintShelf.owned(template, owner), Optional.empty());
        Templates.reload(server.getResourceManager());
        PatternPackets.offerToEveryone(server);
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(TOKEN + "." + key), true);
    }

    private static void strings(FriendlyByteBuf buffer, List<String> values) {
        buffer.writeVarInt(values.size());
        values.forEach(value -> buffer.writeUtf(value, 256));
    }

    private static List<String> strings(FriendlyByteBuf buffer) {
        int count = Math.min(buffer.readVarInt(), 256);
        List<String> values = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            values.add(buffer.readUtf(256));
        }
        return values;
    }
}
