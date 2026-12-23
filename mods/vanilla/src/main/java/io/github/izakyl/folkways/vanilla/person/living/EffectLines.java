package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.effect.Stats;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

final class EffectLines {
    private static final List<Stat> SHOWN = List.of(Stats.WORK_SPEED, Stats.MOVE_SPEED, Stats.REST_RATE,
        Stats.FATIGUE, Stats.LEISURE_RATE, Stats.APPETITE, Stats.DISCOMFORT, Stats.SOCIAL_RECOVERY, Stats.PROFICIENCY);

    static List<Component> components(Effects effects, Mood mood) {
        List<Component> result = new ArrayList<>(statComponents(effects));
        result.addAll(moodComponents(mood));
        return result;
    }

    /**
     * Each figure as one total without its sources: work speed always, the rest only where something moves them, as
     * the card over a head shows them.
     */
    static List<Component> totals(Effects effects) {
        List<Component> result = new ArrayList<>();
        for (var stat : SHOWN) {
            for (var breakdown : effects.breakdowns(stat)) {
                if (stat != Stats.WORK_SPEED && breakdown.parts().stream().noneMatch(EffectLines::changesRate)) {
                    continue;
                }
                result.add(Component.translatable("folkways.effect.stat." + stat.id().getPath(),
                    percent(breakdown.total())));
                break;
            }
        }
        return result;
    }

    /** The mood's total, then its strongest memories with what each is worth, no more than {@code most} of them. */
    static Component moodSummary(Mood mood, int most) {
        MutableComponent line = Component.translatable("folkways.effect.mood_total", Math.round(mood.value));
        mood.experiences.stream().filter(memory -> memory.amount() != 0)
            .sorted(Comparator.comparingInt((Mood.Contribution memory) -> Math.abs(memory.amount())).reversed())
            .limit(most)
            .forEach(memory -> line.append(" · ").append(Component.translatable(memory.key(), signed(memory.amount()))));
        return line;
    }

    private static List<Component> statComponents(Effects effects) {
        return statComponents(effects, SHOWN);
    }

    static List<Component> statComponents(Effects effects, List<Stat> stats) {
        List<Component> result = new ArrayList<>();
        for (var stat : stats) {
            for (var breakdown : effects.breakdowns(stat)) {
                if (stat != Stats.WORK_SPEED && breakdown.parts().stream().noneMatch(EffectLines::changesRate)) {
                    continue;
                }
                var row = Component.translatable("folkways.effect.stat." + stat.id().getPath(),
                    percent(breakdown.total()));
                if (breakdown.trade() != null) {
                    row.append(" (").append(Component.translatableWithFallback(
                        "folkways.vocation." + breakdown.trade().replace(':', '.'), breakdown.trade())).append(")");
                }
                if (breakdown.activity() != null) {
                    row.append(" (").append(Component.translatable("folkways.activity." + breakdown.activity().split(":")[1])).append(")");
                }
                result.add(row);
                for (var part : breakdown.parts()) {
                    if (!changesRate(part)) {
                        continue;
                    }
                    String source = part.source();
                    Component label = source.startsWith("trait/")
                        ? Component.translatableWithFallback("folkways.trait." + source.substring(source.indexOf(':') + 1), source)
                        : source.equals("mood") || source.startsWith("room/")
                        || source.startsWith("space/")
                        || source.startsWith("field/") || source.startsWith("social/")
                        ? Component.translatable("folkways.effect.source." + source.replace('/', '.'))
                        : Component.translatableWithFallback("folkways.perk." + source, source);
                    double change = part.op().equals("multiply") ? part.value() - 1 : part.value();
                    boolean lessIsBetter = stat == Stats.APPETITE || stat == Stats.DISCOMFORT;
                    boolean better = lessIsBetter ? change < 0 : change > 0;
                    Component amount = Component.literal(signedPercent(change)).withStyle(
                        change == 0 ? ChatFormatting.GRAY : better ? ChatFormatting.GREEN : ChatFormatting.RED);
                    result.add(Component.literal("  · ").append(label).append(" ").append(amount));
                }
            }
        }
        return result;
    }

    private static List<Component> moodComponents(Mood mood) {
        List<Component> result = new ArrayList<>();
        result.add(Component.translatable("folkways.effect.mood_total", Math.round(mood.value)));
        for (var part : mood.situations) {
            if (part.amount() != 0) {
                result.add(Component.translatable(part.key(), signed(part.amount())));
            }
        }
        for (var memory : mood.experiences) {
            result.add(Component.translatable("folkways.effect.memory",
                Component.translatable(memory.key(), signed(memory.amount())), memory.remaining()));
        }
        return result;
    }

    private static String signed(int amount) {
        return amount > 0 ? "+" + amount : Integer.toString(amount);
    }

    private static boolean changesRate(Effects.Change part) {
        return Math.abs(part.op().equals("multiply") ? part.value() - 1 : part.value()) >= 0.0005;
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.0f%%", value * 100);
    }

    private static String signedPercent(double value) {
        return String.format(Locale.ROOT, "%+.1f%%", value * 100);
    }


    private EffectLines() {
    }
}
