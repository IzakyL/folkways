package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import java.util.Locale;
import java.util.Optional;

// What one more settler asks the colony for, and how much of it is there.
public record SettlerNeed(LivingNeed kind, double have, double each, Per per,
                          Optional<ItemSpec> counts, boolean complete) {

    public enum Per {

        SETTLER,

        RESIDENT
    }

    public SettlerNeed(LivingNeed kind, double have, double each, Per per, Optional<ItemSpec> counts) {
        this(kind, have, each, per, counts, true);
    }

    public SettlerNeed(LivingNeed kind, double have, double each) {
        this(kind, have, each, Per.SETTLER, Optional.empty());
    }

    public static SettlerNeed counting(LivingNeed kind, ItemSpec what, int each, Per per) {
        return new SettlerNeed(kind, 0, each, per, Optional.of(what));
    }

    public SettlerNeed filled(long held) {
        return filled(held, complete);
    }

    public SettlerNeed filled(long held, boolean complete) {
        return new SettlerNeed(kind, (int) Math.min(held, Integer.MAX_VALUE), each, per, counts, complete);
    }

    public SettlerNeed plus(int more) {
        return new SettlerNeed(kind, have + more, each, per, counts, complete);
    }

    public double want(int residents) {
        return want(residents, 1);
    }

    public double want(int residents, int arrivals) {
        return per == Per.RESIDENT ? each * (Math.max(0, residents) + arrivals)
            : kind == LivingNeed.BED
                ? each * arrivals : each;
    }

    public boolean met(int residents) {
        return met(residents, 1);
    }

    public boolean met(int residents, int arrivals) {
        return complete && have >= want(residents, arrivals);
    }

    public Notice asRefusal(int residents) {
        return Notice.of(kind, number(have), number(want(residents)));
    }

    private static Notice.Arg number(double value) {
        return value == Math.floor(value) ? Notice.count((long) value)
            : Notice.text(String.format(Locale.ROOT, "%.1f", value));
    }
}
