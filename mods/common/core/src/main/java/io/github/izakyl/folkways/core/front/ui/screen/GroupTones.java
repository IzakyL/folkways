package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.card.client.GroupList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The colours of the groups' blocks: whatever takes something from a group stands in the block of that group. Each
 * group has a colour unlike those around it and the one before it. All groups count, shown or not, so that neither
 * folding nor a search changes any, and a group has the same colour wherever it is listed.
 */
final class GroupTones {
    // Dark, so that words are read on them, and neither the green of what is picked nor the red of what is wrong.
    private static final int[] TONES = {0xFF24465A, 0xFF57451F, 0xFF4A3154, 0xFF2F3A6B, 0xFF4B4B50};

    private final Map<UUID, Integer> tones = new HashMap<>();

    GroupTones(GroupList groups) {
        tint(groups, Optional.empty(), Set.of(), 0);
    }

    /** The group's colour, or 0 for what is no group. */
    int of(UUID group) {
        return tones.getOrDefault(group, 0);
    }

    private void tint(GroupList groups, Optional<UUID> parent, Set<Integer> around, int before) {
        int last = before;
        for (GroupList.Group group : groups.under(parent)) {
            int at = 0;
            while (at < TONES.length - 1 && (around.contains(TONES[at]) || TONES[at] == last)) {
                at++;
            }
            last = TONES[at];
            tones.put(group.id(), last);
            Set<Integer> within = new HashSet<>(around);
            within.add(last);
            tint(groups, Optional.of(group.id()), within, last);
        }
    }
}
