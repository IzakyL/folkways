package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.resources.ResourceLocation;

public final class DistrictContent {
    public static final ResourceLocation TOOL = PlatformIds.of(FolkwaysCoreMod.MOD_ID, "districts");

    private DistrictContent() {
    }

    public static void registerUi(RegisteringUi event) {
        event.tool(new OverheadTools.Tool(TOOL, OverheadTools.BUILD, "folkways.district.tool",
            PlatformIds.of("minecraft", "filled_map")).in(Category.DISTRICTS));
    }
}
