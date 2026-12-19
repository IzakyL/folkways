package io.github.izakyl.folkways.core.front.client.ponder;

import java.util.List;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
final class LessonScreen extends PonderUI {

    LessonScreen(List<PonderScene> scenes) {
        super(scenes);
    }
}
