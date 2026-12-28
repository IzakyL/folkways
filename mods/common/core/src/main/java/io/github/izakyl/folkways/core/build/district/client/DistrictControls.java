package io.github.izakyl.folkways.core.build.district.client;

import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import java.util.Optional;

final class DistrictControls {
    private DistrictControls() {
    }

    static void install() {
        OverheadTools.registerLens(new OverheadTools.Lens(DistrictTool.ID, "folkways.district.tool",
            "folkways.overhead.lens.districts.tip", OverheadTools.Lens.DISTRICTS));
        OverheadTools.toolLens(DistrictTool.ID, DistrictTool.ID);
        OverheadTools.registerHandler(DistrictTool.ID, DistrictTool.TOOL);
        // A click from above on a district's ground the server holds nothing on opens the district's card.
        Dock.register(hit -> DistrictOverlay.shown()
            ? DistrictCard.at(new SurfaceCell(hit.getBlockPos(), hit.getDirection())) : Optional.empty());
    }

    static void tick() {
        ClientDistricts.tick();
        DistrictTool.TOOL.tick();
        DistrictWindow.WINDOW.tick();
    }

    static void logout() {
        ClientDistricts.reset();
        DistrictTool.TOOL.reset();
        DistrictWindow.WINDOW.reset();
    }
}
