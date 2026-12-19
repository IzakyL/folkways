package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.forge.net.IPayloadContext;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import io.github.izakyl.folkways.core.forge.net.PayloadRegistrar;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;
import io.github.izakyl.folkways.core.front.client.ColonyDebugState;
import io.github.izakyl.folkways.core.front.client.ColonyHighlightState;
import io.github.izakyl.folkways.core.front.client.ColonyLookState;
import io.github.izakyl.folkways.core.front.client.ZoneSelection;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.front.engine.colony.DebugFocus;
import io.github.izakyl.folkways.core.front.engine.colony.LaborDebug;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.graph.WayGraphDebug;
import io.github.izakyl.folkways.core.world.client.ClientRooms;
import java.util.Optional;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.loading.FMLEnvironment;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class UiPayloads {
    private UiPayloads() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(FolkwaysCoreMod.NETWORK_VERSION);
        registrar.playToServer(RequestColonyOverviewPacket.TYPE, RequestColonyOverviewPacket.STREAM_CODEC,
            Packets.asPlayer((packet, player) -> ColonyAuthority.forColony(player, packet.colonyId()).map(ColonyAuthority::colony)
                .ifPresent(colony -> PacketDistributor.sendToPlayer(player,
                    ColonyOverviews.requested(player, colony,
                        packet.recipesNeeded(), packet.unavailable())))));
        registrar.playToServer(ToggleColonyMemberPacket.TYPE, ToggleColonyMemberPacket.STREAM_CODEC,
            Packets.asPlayer((packet, player) -> ColonyAuthority
                .forColony(player, packet.colonyId(), Optional.of(packet.pos()))
                .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyMember(player, authority))));
        registrar.playToServer(ToggleColonyResidentPacket.TYPE, ToggleColonyResidentPacket.STREAM_CODEC,
            Packets.asPlayer((packet, player) -> ColonyAuthority.forColony(player, packet.colonyId())
                .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyEntity(player, authority, packet.entityId()))));
        registrar.playToServer(UseBookPacket.TYPE, UseBookPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::useBook));
        registrar.playToServer(PickAtPacket.TYPE, PickAtPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::pickAt));
        registrar.playToClient(PickedPacket.TYPE, PickedPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ClientPicks.accept(packet)));
        registrar.playToServer(SetBookGesturePacket.TYPE, SetBookGesturePacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::setBookGesture));
        registrar.playToServer(
            OpenBookPagePacket.TYPE,
            OpenBookPagePacket.STREAM_CODEC,
            Packets.asPlayer(
            (packet, player) ->
                ColonyAuthority.forColony(player, packet.colonyId())
                    .ifPresent(authority -> ColonyShell.open(player, packet.page(), packet.focus()))));
        registrar.playToServer(CreateZonePacket.TYPE, CreateZonePacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::createZone));
        registrar.playToClient(ZoneImpactPacket.TYPE, ZoneImpactPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ZoneSelection.confirmImpact(packet)));
        registrar.playToServer(CreatePathPacket.TYPE, CreatePathPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::createPath));
        registrar.playToServer(SweepBlocksPacket.TYPE, SweepBlocksPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::sweepBlocks));
        registrar.playToServer(RequestLookAtPacket.TYPE, RequestLookAtPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::requestLookAt));
        registrar.playToServer(RequestRoomsPacket.TYPE, RequestRoomsPacket.STREAM_CODEC,
            Packets.asPlayer(FolkwaysUiNetworkEvents::requestRooms));

        registrar.playToServer(RequestDebugFocusPacket.TYPE, RequestDebugFocusPacket.STREAM_CODEC,
            Packets.asPlayer((packet, player) -> {
                if (LaborDebug.enabled(player)) {
                    ColonyAuthority.forColony(player, packet.colony()).ifPresent(authority ->
                        PacketDistributor.sendToPlayer(player,
                            DebugFocus.read(
                                player, authority.colony(), packet.target())));
                }
            }));
        registrar.playToServer(RequestDebugWaypointsPacket.TYPE, RequestDebugWaypointsPacket.STREAM_CODEC,
            Packets.asPlayer((packet, player) -> {
                if (LaborDebug.enabled(player)) {
                    ColonyAuthority.forColony(player, packet.colony()).ifPresent(authority -> {
                        var level = player.serverLevel();
                        var graph = ColonyWays.published(authority.colony().id(), level)
                            .map(ways -> WayGraphDebug.read(level, ways, player.position()))
                            .orElse(WayGraphDebug.Snapshot.EMPTY);
                        PacketDistributor.sendToPlayer(player,
                            new DebugWaypointsPacket(authority.colony().id(), level.dimension(), graph));
                    });
                }
            }));
        registrar.playToClient(DebugWaypointsPacket.TYPE, DebugWaypointsPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ColonyDebugState.waypoints(packet)));
        registrar.playToClient(DebugStatePacket.TYPE, DebugStatePacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () ->
                ColonyDebugState.state(packet)));
        registrar.playToClient(DebugFocusPacket.TYPE, DebugFocusPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () ->
                ColonyDebugState.focus(packet)));

        registrar.playToClient(RoomsPacket.TYPE, RoomsPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ClientRooms.heard(packet)));
        registrar.playToClient(LookAtSnapshotPacket.TYPE, LookAtSnapshotPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ColonyLookState.handleLookAtSnapshot(packet)));
        registrar.playToClient(ColonyOverviewPacket.TYPE, ColonyOverviewPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> ColonyHighlightState.handleColonyOverview(packet)));
        registrar.playToClient(CurrentColonyPacket.TYPE, CurrentColonyPacket.STREAM_CODEC,
            (packet, context) -> onClient(context, () -> CurrentColony.heard(packet.colonyId())));
    }

    private static void onClient(IPayloadContext context, Runnable work) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            context.enqueueWork(work);
        }
    }
}
