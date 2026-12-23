package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Player-defined posts stand only at seats. A post at a footing (`stance.footing`) is dropped from its facility
 * definition (`folkways_core:defined_facilities`: each facility's `data.posts`); the controls it covered are left to
 * be operated directly.
 */
public final class V10_SeatPosts implements Step {
    private static final String DEFINED = "folkways_core:defined_facilities";

    @Override
    public int target() {
        return 10;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag value : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag keeps = ((CompoundTag) value).getCompound("keeps");
            if (!keeps.contains(DEFINED, Tag.TAG_COMPOUND)) {
                continue;
            }
            CompoundTag facilities = keeps.getCompound(DEFINED);
            for (String name : facilities.getAllKeys()) {
                CompoundTag data = facilities.getCompound(name).getCompound("data");
                if (!data.contains("posts", Tag.TAG_COMPOUND)) {
                    continue;
                }
                CompoundTag posts = data.getCompound("posts");
                for (String post : java.util.List.copyOf(posts.getAllKeys())) {
                    if (posts.getCompound(post).getCompound("stance").contains("footing")) {
                        posts.remove(post);
                    }
                }
                if (posts.isEmpty()) {
                    data.remove("posts");
                }
            }
        }
    }
}
