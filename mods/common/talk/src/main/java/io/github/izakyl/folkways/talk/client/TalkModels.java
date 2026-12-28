package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.talk.TalkMod;
import io.github.izakyl.jpi.ai.CancellationToken;
import io.github.izakyl.jpi.ai.Model;
import io.github.izakyl.jpi.ai.StreamOptions;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import java.io.IOException;
import java.util.Optional;

// Resident talk uses the jpi-mini profile chosen for it; budgets, timeouts and retries stay talk's own.
final class TalkModels {

    /** Talk's selection in {@link JpiMini#profiles()}. */
    static final String CONSUMER = TalkMod.ID;

    record Runtime(Model model, StreamOptions options) {
    }

    private TalkModels() {
    }

    /** The profile chosen for resident talk, if it still exists and names a model. */
    static Optional<Profile> selected() {
        try {
            return JpiMini.profiles().selected(CONSUMER).filter(Profile::usable);
        } catch (IOException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    static Runtime create(Profile profile, CancellationToken cancellation) {
        var options = JpiMini.profiles().streamOptions(profile).cancellation(cancellation).maxTokens(300)
            .maxRetries(0).requestTimeoutMs(15000).idleTimeoutMs(15000).build();
        return new Runtime(profile.modelBuilder().build(), options);
    }
}
