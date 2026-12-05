package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.talk.TalkConfig;
import io.github.izakyl.folkways.talk.TalkPacket;
import io.github.izakyl.jpi.ai.CancellationToken;
import io.github.izakyl.jpi.mc.JpiMini;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

final class TalkGenerator {

    private static final Set<CancellationToken> ACTIVE = new HashSet<>();
    private static final TalkBudget BUDGET = new TalkBudget();

    private TalkGenerator() {
    }

    static Optional<CancellationToken> request(TalkPacket packet, String world, String language,
            Consumer<Optional<List<TalkOutput.Line>>> complete) {
        boolean member = packet.first().snapshot().isPresent() && (packet.monologue() || packet.second().snapshot().isPresent());
        if (!BUDGET.allows(TalkConfig.ai(), member, TalkConfig.maxConcurrentRequests())) {
            return Optional.empty();
        }
        // Without a chosen profile the conversation stays on templates.
        var profile = TalkModels.selected().orElse(null);
        if (profile == null) {
            return Optional.empty();
        }
        if (!TalkMemory.takeDailyRequest(TalkConfig.dailyCap())) {
            return Optional.empty();
        }
        BUDGET.start();
        CancellationToken token = new CancellationToken();
        ACTIVE.add(token);
        var input = TalkPrompt.input(packet, language);
        TalkMemory.load(world, packet.first().id(), packet.second().id())
            .thenCompose(history -> CompletableFuture.supplyAsync(() -> {
                token.throwIfCancelled();
                var runtime = TalkModels.create(profile, token);
                return JpiMini.providers().stream(runtime.model(), TalkPrompt.create(input, history),
                    runtime.options());
            }).thenCompose(stream -> stream.result()))
            .whenComplete((message, error) -> Minecraft.getInstance().execute(() -> {
                if (!ACTIVE.remove(token)) {
                    return;
                }
                BUDGET.finish();
                if (error != null || message == null || message.stopReason().isFailure() || token.isCancelled()) {
                    complete.accept(Optional.empty());
                    return;
                }
                complete.accept(TalkOutput.parse(message.text(), packet.first().id(), packet.second().id()));
            }));
        return Optional.of(token);
    }

    static void cancel(CancellationToken token) {
        if (ACTIVE.remove(token)) {
            BUDGET.finish();
            token.cancel();
        }
    }

    static void disconnect() {
        for (CancellationToken token : List.copyOf(ACTIVE)) {
            cancel(token);
        }
    }
}
