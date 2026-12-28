package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

public final class V7_MoodMemories implements Step {
    @Override
    public int target() {
        return 7;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag colony : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag living = ((CompoundTag) colony).getCompound("keeps").getCompound("folkways_vanilla:living");
            for (Tag entry : living.getList("moods", Tag.TAG_COMPOUND)) {
                CompoundTag mood = (CompoundTag) entry;
                CompoundTag times = mood.getCompound("times");
                ListTag memories = new ListTag();
                String[] ids = {"attacked", "chatted", "rested", "fineMeal", "dined", "drank"};
                int[] amounts = {-12, 4, 4, 8, new int[]{3, 4, 6, 8, 10}[net.minecraft.util.Mth.clamp(
                    mood.contains("dinedTier") ? mood.getInt("dinedTier") : 2, 0, 4)], 4};
                for (int i = 0; i < ids.length; i++) {
                    if (times.contains(ids[i]) && times.getLong(ids[i]) >= 0) {
                        memories.add(memory(ids[i], "", amounts[i], times.getLong(ids[i]), 24000));
                    }
                    times.remove(ids[i]);
                }
                for (Tag meal : mood.getList("meals", Tag.TAG_COMPOUND)) {
                    CompoundTag food = (CompoundTag) meal;
                    memories.add(memory("meal", food.getString("kind"), 4, food.getLong("at"), 48000));
                }
                times.remove("housed");
                mood.remove("housing");
                mood.remove("dinedTier");
                mood.remove("meals");
                mood.put("memories", memories);
            }
        }
    }

    private static CompoundTag memory(String id, String group, int amount, long start, int duration) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("group", group);
        tag.putInt("amount", amount);
        tag.putLong("start", start);
        tag.putInt("duration", duration);
        return tag;
    }
}
