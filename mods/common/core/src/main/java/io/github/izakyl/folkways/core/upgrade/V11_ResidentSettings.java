package io.github.izakyl.folkways.core.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

/**
 * Working hours, threat responses, equipment and arrival work defaults become levels of one set of resident settings,
 * and access lists say outright that they are limited. What an equipment profile set becomes its followers' own.
 */
public final class V11_ResidentSettings implements Step {
    private static final UUID COLONY = new UUID(0, 0);

    @Override
    public int target() {
        return 11;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag colony : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag keeps = ((CompoundTag) colony).getCompound("keeps");
            settings(keeps);
            operators(keeps);
        }
    }

    private static void settings(CompoundTag keeps) {
        Map<UUID, CompoundTag> levels = new LinkedHashMap<>();
        CompoundTag work = keeps.getCompound("folkways_core:work_defaults").getCompound("kinds")
            .getCompound("folkways_vanilla:resident").getCompound("trades");
        if (!work.isEmpty()) {
            level(levels, COLONY).put("work", work.copy());
        }
        keeps.remove("folkways_core:work_defaults");
        CompoundTag living = keeps.getCompound("folkways_core:facilities").getCompound("colony")
            .getCompound("folkways_vanilla:living");
        String shift = living.getCompound("shift").getString("value");
        living.remove("shift");
        String[] ends = shift.substring(shift.indexOf('=') + 1).split("-");
        if (ends.length == 2) {
            CompoundTag hours = new CompoundTag();
            hours.putInt("start", Integer.parseInt(ends[0]));
            hours.putInt("end", Integer.parseInt(ends[1]));
            level(levels, COLONY).put("hours", hours);
        }

        CompoundTag equipment = keeps.getCompound("folkways_core:equipment");
        Map<UUID, CompoundTag> profiles = new LinkedHashMap<>();
        for (Tag row : equipment.getList("profiles", Tag.TAG_COMPOUND)) {
            CompoundTag profile = (CompoundTag) row;
            profiles.put(profile.getUUID("id"), profile.copy());
            profile.remove("engage");
            profile.remove("shift");
        }
        for (Tag row : equipment.getList("assignments", Tag.TAG_COMPOUND)) {
            CompoundTag assignment = (CompoundTag) row;
            UUID id = assignment.getUUID("profile");
            CompoundTag level = level(levels, assignment.getUUID("resident"));
            CompoundTag chosen = new CompoundTag();
            chosen.putUUID("profile", id);
            level.put("equipment", chosen);
            CompoundTag profile = profiles.getOrDefault(id, new CompoundTag());
            if (profile.contains("engage") && !profile.getBoolean("engage")) {
                level.putBoolean("engage", false);
            }
            hours(level, profile.getCompound("shift"));
        }
        equipment.remove("assignments");
        CompoundTag residents = keeps.getCompound("folkways_vanilla:living");
        for (Tag row : residents.getList("shifts", Tag.TAG_COMPOUND)) {
            CompoundTag own = (CompoundTag) row;
            hours(level(levels, own.getUUID("resident")), own.getCompound("shift"));
        }
        residents.remove("shifts");

        if (!levels.isEmpty()) {
            ListTag list = new ListTag();
            levels.values().forEach(list::add);
            CompoundTag settings = new CompoundTag();
            settings.put("levels", list);
            keeps.put("folkways_core:resident_settings", settings);
        }
    }

    // -1 to -1 meant following.
    private static void hours(CompoundTag level, CompoundTag hours) {
        if (hours.contains("start") && hours.getInt("start") != -1) {
            level.put("hours", hours.copy());
        }
    }

    private static CompoundTag level(Map<UUID, CompoundTag> levels, UUID scope) {
        return levels.computeIfAbsent(scope, id -> {
            CompoundTag level = new CompoundTag();
            level.putUUID("id", id);
            return level;
        });
    }

    private static void operators(CompoundTag keeps) {
        CompoundTag operators = keeps.getCompound("folkways_core:operators");
        for (String side : new String[] {"facilities", "residents"}) {
            CompoundTag lists = operators.getCompound(side);
            operators.remove(side);
            ListTag converted = new ListTag();
            for (String scope : lists.getAllKeys()) {
                CompoundTag list = new CompoundTag();
                list.putUUID("id", UUID.fromString(scope));
                list.putBoolean("limited", true);
                ListTag members = new ListTag();
                for (String member : lists.getCompound(scope).getAllKeys()) {
                    UUID value = UUID.fromString(member);
                    members.add(NbtUtils.createUUID(value));
                }
                list.put("members", members);
                converted.add(list);
            }
            if (!converted.isEmpty()) {
                operators.put(side, converted);
            }
        }
    }
}
