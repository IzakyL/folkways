package io.github.izakyl.folkways.core.resident.internal;

import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Licence;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.api.Licences.Trade;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

public final class ResidentLicences implements Licences {

    private static final String TAG_RULES = "rules";
    // A save from before settings were inherited: its rules are all the resident's own until they are first compared.
    private static final String TAG_UNSETTLED = "unsettled";

    private static final AtomicLong REVISIONS = new AtomicLong();

    private final ResourceLocation body;
    private final Map<ResourceLocation, WorkRule> rules = new LinkedHashMap<>();
    private final Supplier<Optional<Above>> above;
    private Above seen;
    private boolean unsettled;
    private volatile long revision;
    private Supplier<Licences> existing;
    private Supplier<Licences> assign;
    private Runnable changed = () -> { };

    /** The levels a resident follows; compared to tell whether what they set may have changed. */
    public record Above(ResidentSettings settings, UUID resident) {
        public static Optional<Above> of(Entity entity) {
            return entity.level() instanceof ServerLevel level ? Bodies.colonyOf(entity)
                .flatMap(id -> Colonies.of(level.getServer(), id))
                .map(colony -> new Above(ResidentSettings.read(colony), entity.getUUID())) : Optional.empty();
        }

        private WorkRule rule(Vocation vocation) {
            return settings.work(resident, vocation.id());
        }
    }

    public ResidentLicences(ResourceLocation body) {
        this(body, Optional::empty, () -> { });
    }

    public ResidentLicences(ResourceLocation body, Supplier<Optional<Above>> above, Runnable changed) {
        this.body = body;
        this.above = above;
        this.changed = changed;
    }

    public ResidentLicences(ResourceLocation body, Supplier<Optional<Above>> above, Supplier<Licences> existing,
            Supplier<Licences> assign) {
        this(body, above, () -> { });
        this.existing = existing;
        this.assign = assign;
    }

    private ResidentLicences state() {
        Licences licences = existing == null ? null : existing.get();
        return licences == null ? this : (ResidentLicences) licences;
    }

    public Optional<Trade> trade(Vocation vocation) {
        return stands(vocation.id()) == Participation.NONE
            ? Optional.empty()
            : Optional.of(new Trade(vocation));
    }

    public Optional<Licence> of(Vocation vocation) {
        return trade(vocation)
            .filter(this::allows)
            .map(trade -> new Licence(trade.vocation(), keennessOf(trade)));
    }

    public boolean allows(Trade trade) {
        return stands(trade.vocation().id()) == Participation.ALWAYS
            || rule(trade.vocation()).allowed().orElse(trade.vocation().defaultAllowed());
    }

    // The resident's own rule over what its groups and colony set.
    private WorkRule rule(Vocation vocation) {
        ResidentLicences state = state();
        Optional<Above> levels = above.get();
        levels.ifPresent(state::settle);
        WorkRule own = state.rules.getOrDefault(vocation.id(), WorkRule.FOLLOW);
        return levels.map(level -> own.over(level.rule(vocation))).orElse(own);
    }

    // An old save set every vocation. What matches the levels above follows them from now on; the rest stays as it was.
    private void settle(Above levels) {
        if (!unsettled) {
            return;
        }
        unsettled = false;
        for (Vocation vocation : Vocations.all()) {
            WorkRule own = rules.getOrDefault(vocation.id(), WorkRule.FOLLOW);
            WorkRule set = levels.rule(vocation);
            boolean allowed = own.allowed().orElse(vocation.defaultAllowed());
            Keenness priority = own.priority().orElse(vocation.defaultPriority());
            put(vocation.id(), new WorkRule(
                allowed == set.allowed().orElse(vocation.defaultAllowed()) ? Optional.empty() : Optional.of(allowed),
                priority == set.priority().orElse(vocation.defaultPriority()) ? Optional.empty() : Optional.of(priority)));
        }
        touched();
    }

    private void put(ResourceLocation vocation, WorkRule rule) {
        if (rule.follows()) {
            rules.remove(vocation);
        } else {
            rules.put(vocation, rule);
        }
    }

    private Participation stands(ResourceLocation vocation) {
        return Participations.between(body, Stake.vocation(vocation));
    }

    public void allow(Trade trade, boolean allowed) {
        setOwn(trade, own(trade).allow(allowed));
    }

    public Keenness keennessOf(Trade trade) {
        return rule(trade.vocation()).priority().orElse(trade.vocation().defaultPriority());
    }

    public void setKeenness(Trade trade, Keenness how) {
        setOwn(trade, own(trade).rank(how));
    }

    @Override
    public WorkRule own(Trade trade) {
        above.get().ifPresent(state()::settle);
        return state().rules.getOrDefault(trade.vocation().id(), WorkRule.FOLLOW);
    }

    @Override
    public void setOwn(Trade trade, WorkRule rule) {
        if (assign != null) {
            assign.get().setOwn(trade, rule);
            return;
        }
        put(trade.vocation().id(), rule);
        touched();
    }

    @Override
    public void follow() {
        if (assign != null) {
            assign.get().follow();
            return;
        }
        rules.clear();
        unsettled = false;
        touched();
    }

    public long revision() {
        ResidentLicences state = state();
        Above now = above.get().orElse(null);
        if (!Objects.equals(state.seen, now)) {
            state.seen = now;
            state.revision = REVISIONS.incrementAndGet();
        }
        return state.revision;
    }

    private void touched() {
        revision = REVISIONS.incrementAndGet();
        changed.run();
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        if (state() != this) {
            return state().serializeNBT(provider);
        }
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_RULES, WorkRule.save(rules));
        if (unsettled) {
            tag.putBoolean(TAG_UNSETTLED, true);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        if (assign != null) {
            assign.get().deserializeNBT(provider, tag);
            return;
        }
        Map<ResourceLocation, WorkRule> read = WorkRule.read(Required.compound(tag, TAG_RULES));
        rules.clear();
        rules.putAll(read);
        unsettled = tag.getBoolean(TAG_UNSETTLED);
        touched();
    }
}
