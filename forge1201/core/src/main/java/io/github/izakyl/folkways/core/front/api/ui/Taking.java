package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.front.api.Ghost;
import java.util.List;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** What an offer's inspector does with the shape it was opened over, as it is set and once it is decided. */
@OnlyIn(Dist.CLIENT)
public interface Taking {

    /** The offer was taken: the shape is let go and the window closes. */
    void done();

    /**
     * Shows these blocks standing in the shape, beside the inspector that stays open, so they follow what is set;
     * they stay until another preview, the offer taken, or the shape changed or let go.
     */
    void preview(List<Ghost> ghosts);

    /** Whether a preview this offer made over this same shape is standing in the world now. */
    boolean previewed();
}
