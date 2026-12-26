package io.github.izakyl.folkways.core.resident.api;

import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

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

    /** Whether time passes here. Where it stands still a shift would never change, so nobody is ever off duty. */
    public static boolean clocked(ServerLevel level) {
        return !level.dimensionType().hasFixedTime() && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    public boolean onDuty(boolean clocked, long dayTime) {
        return !clocked || !fixed() || contains(dayTime);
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

    /** The time of day on a midnight-to-midnight clock; day tick 0 is six in the morning. */
    public static int clock(int tick) {
        return (tick + DAY / 4) % DAY;
    }

    private static String time(int tick) {
        return String.format(Locale.ROOT, "%02d:%02d", clock(tick) / 1000, clock(tick) % 1000 * 60 / 1000);
    }

    /** The hours without their length, for a cell of a table. */
    public Component brief() {
        return fixed() ? Component.literal(time(start) + "–" + time(end)) : words();
    }

    /** The hours as a player reads them. */
    public Component words() {
        if (!fixed()) {
            return Component.translatable("folkways.hours." + this);
        }
        String length = duration() / 1000 + (duration() % 1000 == 0 ? "" : ".5");
        return Component.translatable("folkways.hours.range", time(start), time(end), length);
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
