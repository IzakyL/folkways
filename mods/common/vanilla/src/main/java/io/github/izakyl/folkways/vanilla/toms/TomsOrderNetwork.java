package io.github.izakyl.folkways.vanilla.toms;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// The terminal's order board travels whole each time: a player asks, the server answers with what the colony can
// make (for the terminal's grid) or the requests here (for the requests window), and what became of the last press.
public final class TomsOrderNetwork {

    static final int MOST_OFFERS = 512;
    static final int MOST_REQUESTS = 64;

    private TomsOrderNetwork() {
    }

    public enum Action {
        PEEK, OPEN, PLACE, CANCEL, CATALOG, KEEP
    }

    public record Ask(Action action, String item, int count) implements PlayPayload {
        static final Type<Ask> TYPE = new Type<>(PlatformIds.of("folkways_vanilla", "toms_order_ask"));
        static final PacketCodec<FriendlyByteBuf, Ask> CODEC = PacketCodec.of(Wire::encode, Wire::decode);

        private static final class Wire {
            static Ask decode(FriendlyByteBuf buf) {
                Action[] actions = Action.values();
                int action = buf.readVarInt();
                if (action < 0 || action >= actions.length) {
                    throw new IllegalArgumentException("unknown order action");
                }
                return new Ask(actions[action], buf.readUtf(256), buf.readVarInt());
            }

            static void encode(FriendlyByteBuf buf, Ask ask) {
                buf.writeVarInt(ask.action().ordinal());
                buf.writeUtf(ask.item(), 256);
                buf.writeVarInt(ask.count());
            }
        }

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }
    }

    public record Board(Action answering, Optional<Component> closed, List<TomsOrders.Offer> offers,
                        List<TomsOrders.Request> requests, Optional<Component> said, boolean went)
        implements PlayPayload {
        static final Type<Board> TYPE = new Type<>(PlatformIds.of("folkways_vanilla", "toms_order_board"));
        private static final PacketCodec<FriendlyByteBuf, Optional<Component>> TEXT =
            PacketFields.optional(NativeFields.TRUSTED_COMPONENT);
        static final PacketCodec<FriendlyByteBuf, Board> CODEC = PacketCodec.of(Wire::encode, Wire::decode);

        private static final class Wire {
            static Board decode(FriendlyByteBuf buf) {
                Action answering = Action.values()[Math.floorMod(buf.readVarInt(), Action.values().length)];
                Optional<Component> closed = TEXT.decode(buf);
                int offers = Math.min(buf.readVarInt(), MOST_OFFERS);
                List<TomsOrders.Offer> offered = new ArrayList<>();
                for (int i = 0; i < offers; i++) {
                    offered.add(new TomsOrders.Offer(buf.readResourceLocation(), buf.readVarLong(), buf.readVarLong(),
                        buf.readBoolean()));
                }
                int requests = Math.min(buf.readVarInt(), MOST_REQUESTS);
                List<TomsOrders.Request> asked = new ArrayList<>();
                TomsOrders.Status[] statuses = TomsOrders.Status.values();
                for (int i = 0; i < requests; i++) {
                    asked.add(new TomsOrders.Request(buf.readResourceLocation(), buf.readBoolean(), buf.readVarLong(),
                        buf.readVarLong(),
                        buf.readVarLong(), buf.readVarLong(), statuses[Math.floorMod(buf.readVarInt(), statuses.length)],
                        TEXT.decode(buf)));
                }
                return new Board(answering, closed, List.copyOf(offered), List.copyOf(asked), TEXT.decode(buf),
                    buf.readBoolean());
            }

            static void encode(FriendlyByteBuf buf, Board board) {
                buf.writeVarInt(board.answering().ordinal());
                TEXT.encode(buf, board.closed());
                List<TomsOrders.Offer> offers = board.offers().subList(0, Math.min(board.offers().size(), MOST_OFFERS));
                buf.writeVarInt(offers.size());
                for (TomsOrders.Offer offer : offers) {
                    buf.writeResourceLocation(offer.item());
                    buf.writeVarLong(offer.here());
                    buf.writeVarLong(offer.elsewhere());
                    buf.writeBoolean(offer.made());
                }
                List<TomsOrders.Request> requests = board.requests()
                    .subList(0, Math.min(board.requests().size(), MOST_REQUESTS));
                buf.writeVarInt(requests.size());
                for (TomsOrders.Request request : requests) {
                    buf.writeResourceLocation(request.item());
                    buf.writeBoolean(request.standing());
                    buf.writeVarLong(request.asked());
                    buf.writeVarLong(request.high());
                    buf.writeVarLong(request.held());
                    buf.writeVarLong(request.coming());
                    buf.writeVarInt(request.status().ordinal());
                    TEXT.encode(buf, request.reason());
                }
                TEXT.encode(buf, board.said());
                buf.writeBoolean(board.went());
            }
        }

        public boolean open() {
            return closed.isEmpty();
        }

        @Override
        public Type<? extends PlayPayload> type() {
            return TYPE;
        }
    }

    public static void register(PlayChannel channel) {
        channel.toServer(Ask.TYPE, Ask.CODEC, (ask, player) -> Packets.sendToPlayer(player, answer(player, ask)));
        channel.toClient(Board.TYPE, Board.CODEC, board -> {
            if (GameRuntime.isLoaded("toms_storage")) {
                TomsOrdersClient.heard(board);
            }
        });
    }

    /** The board for the terminal a player has open, after carrying out what they asked. */
    public static Board answer(ServerPlayer player, Ask ask) {
        if (!GameRuntime.isLoaded("toms_storage")) {
            return closed(ask.action(), TomsOrderRefusal.NOT_A_STORE);
        }
        var at = TomsIntegration.terminalAt(player.containerMenu);
        if (at.isEmpty()) {
            return closed(ask.action(), TomsOrderRefusal.NOT_A_STORE);
        }
        var network = at.get().level(player.getServer()).flatMap(level -> TomsOrders.network(level, at.get()));
        if (network.isEmpty()) {
            return closed(ask.action(), TomsOrderRefusal.NOT_A_STORE);
        }
        if (!Charters.member(player.getServer(), network.get().colony(), player.getUUID())) {
            return closed(ask.action(), TomsOrderRefusal.NOT_A_MEMBER);
        }
        Optional<ResourceLocation> item = Optional.ofNullable(ResourceLocation.tryParse(ask.item()));
        Attempt attempt = switch (ask.action()) {
            case PEEK, OPEN, CATALOG -> Attempt.went();
            case PLACE -> item.map(id -> TomsOrders.place(network.get(), id, ask.count()))
                .orElseGet(() -> Attempt.refused(TomsOrderRefusal.UNKNOWN));
            case KEEP -> item.map(id -> TomsOrders.keep(network.get(), id, ask.count()))
                .orElseGet(() -> Attempt.refused(TomsOrderRefusal.UNKNOWN));
            case CANCEL -> item.map(id -> TomsOrders.cancel(network.get(), id))
                .orElseGet(() -> Attempt.refused(TomsOrderRefusal.UNKNOWN));
        };
        boolean catalog = ask.action() == Action.CATALOG;
        boolean requests = ask.action() != Action.PEEK && !catalog;
        return new Board(ask.action(), Optional.empty(), catalog ? TomsOrders.offers(network.get()) : List.of(),
            requests ? TomsOrders.requests(network.get()) : List.of(),
            attempt.refusal().map(why -> why.component()), !attempt.refused());
    }

    private static Board closed(Action action, TomsOrderRefusal why) {
        return new Board(action, Optional.of(Component.translatable(why.translationKey())), List.of(), List.of(),
            Optional.empty(), false);
    }
}
