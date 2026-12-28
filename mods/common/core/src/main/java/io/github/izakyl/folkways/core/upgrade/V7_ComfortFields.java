package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class V7_ComfortFields implements Step {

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
        for (Tag value : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag keeps = ((CompoundTag) value).getCompound("keeps");
            CompoundTag declarations = keeps.getCompound("folkways_core:facility_state");
            for (Tag entry : declarations.getList("entries", Tag.TAG_COMPOUND)) {
                CompoundTag declaration = (CompoundTag) entry;
                if (declaration.getString("path").startsWith("fields/")) {
                    rename(declaration.getCompound("value"), "json");
                }
            }
            CompoundTag buildings = keeps.getCompound("folkways_core:buildings");
            for (String id : buildings.getAllKeys()) {
                CompoundTag building = buildings.getCompound(id);
                for (Tag entry : building.getList("ledger", Tag.TAG_COMPOUND)) {
                    CompoundTag change = (CompoundTag) entry;
                    if (change.getString("path").startsWith("fields/")) {
                        CompoundTag values = change.getCompound("values");
                        rename(values, "before");
                        rename(values, "after");
                    }
                }
            }
        }
    }

    private static void rename(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_BYTE_ARRAY)) {
            return;
        }
        // These values were serialized by Gson as compact JSON. Restrict the replacement to the
        // field discriminator of a field-path entry, not its name or an arbitrary script's source.
        String value = new String(tag.getByteArray(key), StandardCharsets.UTF_8);
        String renamed = value.replace("\"field\":\"beauty\"", "\"field\":\"comfort\"");
        if (!value.equals(renamed)) {
            tag.putByteArray(key, renamed.getBytes(StandardCharsets.UTF_8));
        }
    }
}
