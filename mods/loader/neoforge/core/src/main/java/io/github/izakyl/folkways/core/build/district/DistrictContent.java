package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;

/** The district tool in the view from above, and the packets it talks to the server with. */
public final class DistrictContent {

    public static final ResourceLocation TOOL = ResourceLocation.fromNamespaceAndPath("folkways_core", "districts");

    private DistrictContent() {
    }

    public static void install(IEventBus modBus) {
        PlayChannel.listen(modBus, DistrictPackets::register);
        modBus.addListener(RegisteringUi.class, event -> event.tool(new OverheadTools.Tool(TOOL,
            OverheadTools.BUILD, "folkways.district.tool", ResourceLocation.withDefaultNamespace("filled_map")).in(Category.DISTRICTS)));
    }
}
