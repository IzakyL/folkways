package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.api.notice.NoticeKind;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

public enum LivingNeed implements NoticeKind {

    BED,
    FOOD,
    AVERAGE_BEDROOM_GRADE,
    AVERAGE_MOOD,
    AVERAGE_BED_SAFETY,
    AVERAGE_BEDROOM_COMFORT;

    @Override
    public String translationKey() {
        return "folkways.refusal.settler." + name().toLowerCase(Locale.ROOT);
    }

    public String nameKey() {
        return "folkways.settler.need." + name().toLowerCase(Locale.ROOT);
    }

    public ResourceLocation icon() {
        return PlatformIds.vanilla(switch (this) {
            case BED, AVERAGE_BEDROOM_GRADE -> "red_bed";
            case FOOD -> "bread";
            case AVERAGE_MOOD -> "sunflower";
            case AVERAGE_BED_SAFETY -> "shield";
            case AVERAGE_BEDROOM_COMFORT -> "painting";
        });
    }
}
