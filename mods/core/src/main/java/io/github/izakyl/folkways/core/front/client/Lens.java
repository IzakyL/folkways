package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.world.api.Fields;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

/** One view from above, independent of the first-person field shortcut. */
public final class Lens {
    private static ResourceLocation active = OverheadTools.GENERAL;
    private static ResourceLocation restore;
    private static String picked;

    private Lens() {
    }

    static ResourceLocation fieldId(Fields.Kind kind) {
        return PlatformIds.of("folkways_core", "field/" + kind.name());
    }

    public static boolean shows(ResourceLocation id) {
        return active.equals(id);
    }

    public static boolean general() {
        return shows(OverheadTools.GENERAL);
    }

    static int field() {
        var kinds = Fields.all();
        for (int i = 0; i < kinds.size(); i++) {
            if (shows(fieldId(kinds.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    static void choose(ResourceLocation id) {
        active = id;
        restore = null;
    }

    /** Track actual picks, including those made with keyboard and wheel shortcuts. */
    static void sync() {
        if (!Overhead.on() || !OverheadTools.mode().equals(OverheadTools.BUILD)) {
            return;
        }
        var tool = OverheadTools.selected();
        var entry = BookTools.picked();
        String next = tool.map(t -> "tool:" + t.id()).orElseGet(() ->
            entry.map(BookTools.Entry::key).orElse(null));
        if (Objects.equals(picked, next)) {
            return;
        }
        if (restore != null) {
            active = restore;
            restore = null;
        }
        picked = next;
        if (next != null) {
            ResourceLocation wanted = tool.map(t -> OverheadTools.toolLens(t.id())).orElseGet(() ->
                entry.filter(BookTools.Kind.class::isInstance).map(BookTools.Kind.class::cast)
                    .map(k -> OverheadTools.zoneLens(k.delegation().id())).orElse(OverheadTools.GENERAL));
            if (!shows(wanted)) {
                restore = active;
                active = wanted;
            }
        }
    }
}
