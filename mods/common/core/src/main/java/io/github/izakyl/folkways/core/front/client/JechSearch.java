package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.TextSearch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import me.towdium.jecharacters.utils.Match;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class JechSearch {
    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-integrations");

    private JechSearch() {
    }

    static void install(ArtifactVersion version) {
        // Defer linking either provider until the first search, inside the error boundary.
        boolean legacy = version.getMajorVersion() == 4;
        TextSearch.install(guarded(version, (text, query) -> legacy
            ? LegacyJechSearch.contains(text, query)
            : Match.contains(text, query)));
    }

    static BiPredicate<String, String> guarded(ArtifactVersion version, BiPredicate<String, String> matcher) {
        var disabled = new AtomicBoolean();
        return (text, query) -> {
            if (disabled.get()) {
                return false;
            }
            try {
                return matcher.test(text, query);
            } catch (LinkageError error) {
                if (disabled.compareAndSet(false, true)) {
                    LOGGER.warn("Disabled pinyin search for jecharacters {}. Literal search remains available.", version, error);
                }
                return false;
            }
        };
    }
}
