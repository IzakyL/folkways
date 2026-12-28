package io.github.izakyl.folkways.core.front.api;

import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public interface Settings {

    boolean flag(String key);

    int count(String key);

    default WorkingHours hours(String key) {
        throw new IllegalStateException("no working hours set for '" + key + "'");
    }

    ResourceLocation choice(String key);

    Optional<ItemSpec> items(String key);
}
