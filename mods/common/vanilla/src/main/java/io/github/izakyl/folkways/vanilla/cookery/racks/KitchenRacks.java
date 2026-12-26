package io.github.izakyl.folkways.vanilla.cookery.racks;

import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenHardware;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.List;

public final class KitchenRacks {

    private static final int PRIORITY = 100;

    private KitchenRacks() {
    }

    public static List<StoreRule> rules(Collection<WorldPos> racks) {
        ItemSpec tools = ItemSpec.of(KitchenHardware.tools());
        return racks.stream().distinct().map(at -> (StoreRule) new StoreRule.Prefer(at, tools, PRIORITY)).toList();
    }
}
