package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;

/** The district tool in the view from above, and the packets it talks to the server with. */
public final class DistrictContent {

    public static final ResourceLocation TOOL = new ResourceLocation("folkways_core", "districts");

    private DistrictContent() {
    }

    public static void install(IEventBus modBus) {

        modBus.addListener((RegisteringUi event) -> event.tool(new OverheadTools.Tool(TOOL,
            OverheadTools.BUILD, "folkways.district.tool", new ResourceLocation("filled_map")).in(Category.DISTRICTS)));
    }
}
