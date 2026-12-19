package io.github.izakyl.folkways.assistant.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.assistant.tool.internal.ScriptHost.RunReply;
import io.github.izakyl.folkways.assistant.tool.internal.ScriptHost;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;

public final class ToolNetwork {

    private static final ClientReads READS = new ClientReads();

    private static Consumer<ClientRead> readReceiver = request -> {
    };

    private static Consumer<ToolResponse> receiver = response -> {
    };

    private static Consumer<CalibrationMark> markReceiver = mark -> {
    };

    private ToolNetwork() {
    }

    public static void receivers(Consumer<ToolResponse> installed, Consumer<ClientRead> history) {
        receiver = installed;
        readReceiver = history;
    }

    public static void marks(Consumer<CalibrationMark> installed) {
        markReceiver = installed;
    }

    /** Shows a calibration read to the player who ran it; players without a connection (tests) see nothing. */
    public static void mark(ServerPlayer player, String json) {
        if (player.connection == null || json.length() > CalibrationMark.MAX_BYTES) {
            return;
        }
        player.getServer().execute(() -> {
            if (!player.hasDisconnected()) {
                Packets.sendToPlayer(player, new CalibrationMark(json));
            }
        });
    }

    public static void send(ToolRequest request) {
        Packets.sendToServer(request);
    }

    public static void send(ActionRequest request) {
        Packets.sendToServer(request);
    }

    public static void send(ClientReadReply reply) {
        Packets.sendToServer(reply);
    }

    static void disconnect(ServerPlayer player) {
        READS.disconnect(player);
    }

    static void receive(ServerPlayer player, ClientReadReply reply) {
        READS.receive(player, reply);
    }

    static void receive(ClientRead request) {
        readReceiver.accept(request);
    }

    static void receive(CalibrationMark mark) {
        markReceiver.accept(mark);
    }

    static void receive(ToolResponse response) {
        receiver.accept(response);
    }

    static void action(ServerPlayer player, ActionRequest request) {
        try {
            ScriptHost.INSTANCE.decide(player, request.revision(), request.accept(), request.raise())
                    .thenApply(RunReply::new)
                    .whenComplete((result, error) -> send(player, request.requestId(),
                            error == null ? result : failure("script_failed")));
        } catch (RuntimeException invalid) {
            send(player, request.requestId(), failure("action_failed"));
        }
    }

    static void handle(ServerPlayer player, ToolRequest request) {
        try {
            JsonObject view = JsonParser.parseString(request.view()).getAsJsonObject();
            var client = new ScriptHost.Client(view, request.scratch(), request.imageInput(), request.language(),
                    path -> READS.read(player, request.requestId(), path,
                            read -> Packets.sendToPlayer(player, read)));
            ScriptHost.INSTANCE.run(player, request.script(), client)
                    .whenComplete((result, error) -> send(player, request.requestId(),
                            error == null ? result : failure("script_failed")));
        } catch (RuntimeException invalid) {
            send(player, request.requestId(), failure("invalid_request"));
        }
    }

    private static RunReply failure(String code) {
        return new RunReply(ToolReply.error(code));
    }

    private static void send(ServerPlayer player, UUID request, RunReply result) {
        player.getServer().execute(() -> {
            if (!player.hasDisconnected()) {
                Packets.sendToPlayer(player, new ToolResponse(request, result));
            }
        });
    }
}
