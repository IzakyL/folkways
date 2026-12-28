package io.github.izakyl.folkways.core.build;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

final class BlueprintPreview {
    private final Scene model = new Scene();
    private final TrackedDummyWorld world = new TrackedDummyWorld();

    BlueprintPreview() {
        model.layout(layout -> layout.widthPercent(100).heightPercent(100));
        model.createScene(world);
        model.useOrtho(false).setDraggable(true).setScalable(true).setIntractable(false)
            .setRenderFacing(false).setRenderSelect(false).setShowHoverBlockTips(false);
    }

    UIElement element() {
        return model;
    }

    void show(Map<BlockPos, BlockState> blocks, int[] sides) {
        world.clear();
        Map<BlockPos, BlockInfo> laid = new LinkedHashMap<>();
        blocks.forEach((pos, state) -> laid.put(pos, BlockInfo.fromBlockState(state)));
        world.addBlocks(laid);
        model.setRenderedCore(laid.keySet());
        model.setCenter(new Vector3f(sides[0] / 2f, sides[1] / 2f, sides[2] / 2f));
        model.setZoom(Math.max(sides[0], Math.max(sides[1], sides[2])) * 1.25f + 0.5f);
        model.setCameraYawAndPitch(135, 30);
    }
}
