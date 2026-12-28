package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** What one level sets about a vocation. Permission and priority are set apart; an empty part follows the level above. */
public record WorkRule(Optional<Boolean> allowed, Optional<Keenness> priority) {
    public static final WorkRule FOLLOW = new WorkRule(Optional.empty(), Optional.empty());

    public WorkRule allow(boolean on) {
        return new WorkRule(Optional.of(on), priority);
    }

    public WorkRule rank(Keenness keenness) {
        return new WorkRule(allowed, Optional.of(keenness));
    }

    /** This rule, with what it leaves open taken from the level above. */
    public WorkRule over(WorkRule above) {
        return new WorkRule(allowed.or(above::allowed), priority.or(above::priority));
    }

    public boolean follows() {
        return allowed.isEmpty() && priority.isEmpty();
    }

    /** Vocations of absent mods are kept too. */
    public static CompoundTag save(Map<ResourceLocation, WorkRule> rules) {
        CompoundTag tag = new CompoundTag();
        rules.forEach((vocation, rule) -> {
            CompoundTag entry = new CompoundTag();
            rule.allowed.ifPresent(on -> entry.putBoolean("allowed", on));
            rule.priority.ifPresent(keenness -> entry.putInt("priority", keenness.number()));
            tag.put(vocation.toString(), entry);
        });
        return tag;
    }

    public static Map<ResourceLocation, WorkRule> read(CompoundTag tag) {
        Map<ResourceLocation, WorkRule> rules = new LinkedHashMap<>();
        for (String key : tag.getAllKeys()) {
            CompoundTag entry = Required.compound(tag, key);
            rules.put(PlatformIds.parse(key), new WorkRule(
                entry.contains("allowed", Tag.TAG_BYTE) ? Optional.of(entry.getBoolean("allowed")) : Optional.empty(),
                entry.contains("priority") ? Optional.of(Keenness.ofNumber(Required.integer(entry, "priority"))
                    .orElseThrow(() -> new IllegalArgumentException("Invalid persisted keenness for " + key)))
                    : Optional.empty()));
        }
        return rules;
    }
}
