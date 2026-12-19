package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.api.notice.NoticeKind;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * What keeps a package network from the shapes the colony orders through: every packager feeding one chain net, or every
 * packager mailing by train; and that chain net, or each of those postboxes, given to the colony.
 */
public enum NetworkFlaw implements NoticeKind {

    NO_PACKAGER("packager"),

    ELSEWHERE(null),

    NO_FROGPORT("package_frogport"),

    OFF_CHAIN("chain_conveyor"),

    SPLIT(null),

    UNLOADED(null),

    STILL(null),

    MIXED(null),

    NOT_CARRIED(null);

    private final String lacking;

    NetworkFlaw(String lacking) {
        this.lacking = lacking;
    }

    /** The Create block the network lacks for this flaw, where it is one. */
    public Optional<ResourceLocation> lacking() {
        return Optional.ofNullable(lacking).map(path -> PlatformIds.of("create", path));
    }

    @Override
    public String translationKey() {
        return "folkways.dispatch.flaw." + name().toLowerCase(Locale.ROOT);
    }
}
