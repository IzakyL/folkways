package io.github.izakyl.folkways.core.front.client;

import me.towdium.jecharacters.utils.Match;
import me.towdium.pinin.PinIn;

// Keep every PinIn reference here. JEC 5 ships PhonIn instead.
final class LegacyJechSearch {

    // JEC's accelerated matcher retains a thread-local spelling cache when its settings change. Renew a
    // ticket on that same thread, clearing the cache once per change instead of rebuilding the dictionary
    // or discarding the accelerator on every candidate.
    private static final ThreadLocal<PinIn.Ticket> settings = ThreadLocal.withInitial(() -> {
        Match.contains("", "");
        return Match.context.ticket(() -> Match.contains("", ""));
    });

    private LegacyJechSearch() {
    }

    static boolean contains(String text, String query) {
        settings.get().renew();
        return Match.contains(text, query);
    }
}
