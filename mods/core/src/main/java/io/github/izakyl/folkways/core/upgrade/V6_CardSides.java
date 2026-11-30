package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

final class V6_CardSides implements Step {

    @Override
    public int target() {
        return 6;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag value : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag facilities = ((CompoundTag) value).getCompound("keeps")
                .getCompound("folkways_core:defined_facilities");
            for (String name : facilities.getAllKeys()) {
                CompoundTag ui = facilities.getCompound(name).getCompound("data").getCompound("ui");
                if (ui.contains("card", Tag.TAG_LIST)) {
                    ui.put("card", sides(ui.getList("card", Tag.TAG_COMPOUND)));
                }
            }
        }
    }

    private static CompoundTag sides(ListTag elements) {
        // Definition lists wrap each encoded element in a compound under "value".
        boolean manual = elements.stream().map(entry -> ((CompoundTag) entry).getCompound("value"))
            .anyMatch(V6_CardSides::interactive);
        ListTag build = new ListTag();
        ListTag control = new ListTag();
        for (int i = 0; i < elements.size(); i++) {
            int next = i;
            while (next < elements.size() && elements.getCompound(next).getCompound("value").contains("heading")) {
                next++;
            }
            boolean operating = false;
            if (next < elements.size()) {
                CompoundTag element = elements.getCompound(next).getCompound("value");
                operating = interactive(element) || element.contains("readout") || element.contains("lines") && manual;
            }
            (operating ? control : build).add(elements.get(i));
        }
        CompoundTag card = new CompoundTag();
        card.put("build", build);
        card.put("control", control);
        return card;
    }

    private static boolean interactive(CompoundTag element) {
        return element.contains("button") && !element.getBoolean("removes")
            || element.contains("target") || element.contains("toggle")
            || element.contains("choice") && element.contains("run");
    }
}
