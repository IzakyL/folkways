package io.github.izakyl.folkways.core.base.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import java.util.List;
import net.minecraft.client.renderer.Rect2i;

public abstract class DeskRoot extends UIElement {
    public abstract void appendExtraAreas(List<Rect2i> areas);
}
