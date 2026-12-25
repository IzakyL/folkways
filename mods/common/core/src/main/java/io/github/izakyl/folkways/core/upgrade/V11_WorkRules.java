package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * A resident's separate lists of withheld, enabled and ranked vocations become one rule per vocation. They are marked
 * unsettled: once the resident's colony is at hand, those that match its settings start following them.
 */
public final class V11_WorkRules implements Step {
    @Override
    public int target() {
        return 11;
    }

    @Override
    public Surface surface() {
        return Surface.ENTITY;
    }

    @Override
    public void apply(CompoundTag raw) {
        CompoundTag attachments = raw.getCompound("neoforge:attachments");
        if (!attachments.contains("folkways_core:resident_capabilities", Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag old = attachments.getCompound("folkways_core:resident_capabilities");
        if (old.contains("rules", Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag rules = new CompoundTag();
        for (Tag vocation : old.getList("withheld", Tag.TAG_STRING)) {
            rule(rules, vocation.getAsString()).putBoolean("allowed", false);
        }
        for (Tag vocation : old.getList("enabled", Tag.TAG_STRING)) {
            rule(rules, vocation.getAsString()).putBoolean("allowed", true);
        }
        CompoundTag keenness = old.getCompound("keenness");
        for (String vocation : keenness.getAllKeys()) {
            rule(rules, vocation).putInt("priority", keenness.getInt(vocation));
        }
        CompoundTag next = new CompoundTag();
        next.put("rules", rules);
        next.putBoolean("unsettled", true);
        attachments.put("folkways_core:resident_capabilities", next);
    }

    private static CompoundTag rule(CompoundTag rules, String vocation) {
        if (!rules.contains(vocation)) {
            rules.put(vocation, new CompoundTag());
        }
        return rules.getCompound(vocation);
    }
}
