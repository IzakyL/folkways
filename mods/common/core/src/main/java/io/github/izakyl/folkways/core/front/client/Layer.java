package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysClientConfig;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** The independently visible parts of the General view. */
public enum Layer {
    ZONES("zones"),
    PATHS("paths"),
    WORKS("works"),
    RESIDENTS("residents");

    private final String name;
    private boolean enabled = true;

    Layer(String name) {
        this.name = name;
    }

    String nameKey() {
        return "folkways.overhead.lens." + name;
    }

    static boolean withoutBook() {
        return FolkwaysClientConfig.overlaysWithoutBook();
    }

    public boolean shown() {
        return Overhead.on() ? Lens.general() && enabled : firstPerson();
    }

    private static boolean firstPerson() {
        var player = Minecraft.getInstance().player;
        return player != null && HeldBook.bound(player).isPresent() || withoutBook();
    }

    public boolean cards() {
        return shown();
    }

    static boolean zone(ResourceLocation delegation) {
        if (!Overhead.on()) {
            return firstPerson();
        }
        ResourceLocation lens = OverheadTools.zoneLens(delegation);
        return lens.equals(OverheadTools.GENERAL) ? ZONES.shown() : Lens.shows(lens);
    }

    void toggle() {
        enabled = !enabled;
    }
}
