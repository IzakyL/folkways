package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** A half-open interval in Minecraft day ticks. Two reserved pairs represent schedules without endpoints. */
public record WorkingHours(int start, int end) {
    public static final int DAY = 24000;
    public static final int STEP = 500;
    public static final int MINIMUM = 1000;
    public static final WorkingHours INHERIT = new WorkingHours(-1, -1);
    public static final WorkingHours FLEXIBLE = new WorkingHours(-2, -2);
    public static final WorkingHours DEFAULT = new WorkingHours(23500, 12500);

    public WorkingHours {
        boolean mode = start == end && (start == -1 || start == -2);
        if (!mode) {
            int work = Math.floorMod(end - start, DAY);
            if (!endpoint(start) || !endpoint(end) || work < MINIMUM || DAY - work < MINIMUM) {
                throw new IllegalArgumentException("Invalid working hours " + start + " to " + end);
            }
        }
    }

    private static boolean endpoint(int tick) {
        return tick >= 0 && tick < DAY && tick % STEP == 0;
    }

    public boolean fixed() {
        return start >= 0;
    }

    public int duration() {
        return Math.floorMod(end - start, DAY);
    }

    public boolean contains(long dayTime) {
        int tick = Math.floorMod(dayTime, DAY);
        return Math.floorMod(tick - start, DAY) < duration();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("start", start);
        tag.putInt("end", end);
        return tag;
    }

    public static WorkingHours read(CompoundTag tag) {
        if (tag.size() != 2 || !tag.contains("start", Tag.TAG_INT) || !tag.contains("end", Tag.TAG_INT)) {
            throw new IllegalArgumentException("Expected two integer working hours endpoints");
        }
        return new WorkingHours(tag.getInt("start"), tag.getInt("end"));
    }

    @Override
    public String toString() {
        return fixed() ? start + "-" + end : equals(FLEXIBLE) ? "flexible" : "inherit";
    }

    public static WorkingHours parse(String text) {
        if (text.equals("flexible")) {
            return FLEXIBLE;
        }
        if (text.equals("inherit")) {
            return INHERIT;
        }
        if (!text.matches("[0-9]{1,5}-[0-9]{1,5}")) {
            throw new IllegalArgumentException("Invalid working hours " + text);
        }
        String[] parts = text.split("-");
        return new WorkingHours(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }
}
