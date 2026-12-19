package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.front.api.ui.PanelMessages;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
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

public final class UiPayloads {
    private UiPayloads() {
    }

    public static void register(PlayChannel channel) {
        PanelMessages.register(channel);
        channel.toServer(RequestColonyOverviewPacket.TYPE, RequestColonyOverviewPacket.STREAM_CODEC,
            (packet, player) -> ColonyAuthority.forColony(player, packet.colonyId()).map(ColonyAuthority::colony)
                .ifPresent(colony -> Packets.sendToPlayer(player,
                    ColonyOverviews.requested(player, colony,
                        packet.recipesNeeded(), packet.unavailable()))));
        channel.toServer(ToggleColonyMemberPacket.TYPE, ToggleColonyMemberPacket.STREAM_CODEC,
            (packet, player) -> ColonyAuthority
                .forColony(player, packet.colonyId(), Optional.of(packet.pos()))
                .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyMember(player, authority)));
        channel.toServer(ToggleColonyResidentPacket.TYPE, ToggleColonyResidentPacket.STREAM_CODEC,
            (packet, player) -> ColonyAuthority.forColony(player, packet.colonyId())
                .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyEntity(player, authority, packet.entityId())));
        channel.toServer(UseBookPacket.TYPE, UseBookPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::useBook);
        channel.toServer(PickAtPacket.TYPE, PickAtPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::pickAt);
        channel.toClient(PickedPacket.TYPE, PickedPacket.STREAM_CODEC,
            packet -> ClientPicks.accept(packet));
        channel.toServer(SetBookGesturePacket.TYPE, SetBookGesturePacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::setBookGesture);
        channel.toServer(
            OpenBookPagePacket.TYPE,
            OpenBookPagePacket.STREAM_CODEC,
            (packet, player) ->
                ColonyAuthority.forColony(player, packet.colonyId())
                    .ifPresent(authority -> ColonyShell.open(player, packet.page(), packet.focus())));
        channel.toServer(CreateZonePacket.TYPE, CreateZonePacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::createZone);
        channel.toClient(ZoneImpactPacket.TYPE, ZoneImpactPacket.STREAM_CODEC,
            packet -> ZoneSelection.confirmImpact(packet));
        channel.toServer(CreatePathPacket.TYPE, CreatePathPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::createPath);
        channel.toServer(SweepBlocksPacket.TYPE, SweepBlocksPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::sweepBlocks);
        channel.toServer(RequestLookAtPacket.TYPE, RequestLookAtPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::requestLookAt);
        channel.toServer(RequestRoomsPacket.TYPE, RequestRoomsPacket.STREAM_CODEC,
            FolkwaysUiNetworkEvents::requestRooms);

        channel.toServer(RequestDebugFocusPacket.TYPE, RequestDebugFocusPacket.STREAM_CODEC,
            (packet, player) -> {
                if (LaborDebug.enabled(player)) {
                    ColonyAuthority.forColony(player, packet.colony()).ifPresent(authority ->
                        Packets.sendToPlayer(player,
                            DebugFocus.read(
                                player, authority.colony(), packet.target())));
                }
            });
        channel.toServer(RequestDebugWaypointsPacket.TYPE, RequestDebugWaypointsPacket.STREAM_CODEC,
            (packet, player) -> {
                if (LaborDebug.enabled(player)) {
                    ColonyAuthority.forColony(player, packet.colony()).ifPresent(authority -> {
                        var level = player.serverLevel();
                        var graph = ColonyWays.published(authority.colony().id(), level)
                            .map(ways -> WayGraphDebug.read(level, ways, player.position()))
                            .orElse(WayGraphDebug.Snapshot.EMPTY);
                        Packets.sendToPlayer(player,
                            new DebugWaypointsPacket(authority.colony().id(), level.dimension(), graph));
                    });
                }
            });
        channel.toClient(DebugWaypointsPacket.TYPE, DebugWaypointsPacket.STREAM_CODEC,
            packet -> ColonyDebugState.waypoints(packet));
        channel.toClient(DebugStatePacket.TYPE, DebugStatePacket.STREAM_CODEC,
            packet -> ColonyDebugState.state(packet));
        channel.toClient(DebugFocusPacket.TYPE, DebugFocusPacket.STREAM_CODEC,
            packet -> ColonyDebugState.focus(packet));

        channel.toClient(RoomsPacket.TYPE, RoomsPacket.STREAM_CODEC,
            packet -> ClientRooms.heard(packet));
        channel.toClient(LookAtSnapshotPacket.TYPE, LookAtSnapshotPacket.STREAM_CODEC,
            packet -> ColonyLookState.handleLookAtSnapshot(packet));
        channel.toClient(ColonyOverviewPacket.TYPE, ColonyOverviewPacket.STREAM_CODEC,
            packet -> ColonyHighlightState.handleColonyOverview(packet));
        channel.toClient(CurrentColonyPacket.TYPE, CurrentColonyPacket.STREAM_CODEC,
            packet -> CurrentColony.heard(packet.colonyId()));
    }
}
