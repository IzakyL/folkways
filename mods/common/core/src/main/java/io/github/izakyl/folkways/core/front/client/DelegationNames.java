package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

final class DelegationNames {

    private DelegationNames() {
    }

    /** The delegation's glyph, where it has one, and its name. */
    static Sentence told(ResourceLocation delegation, Optional<String> customName) {
        return Sentence.of(
            Sentence.glyph(PlatformIds.of(delegation.getNamespace(),
                "delegation/" + delegation.getPath())),
            customName.map(name -> Sentence.word(Notice.text(name))).orElseGet(() -> Sentence.word(new Notice(
                "folkways.delegation." + delegation.getNamespace() + "." + delegation.getPath(), List.of()))));
    }
}
