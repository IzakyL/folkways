package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.DefinedFacilities.Entry;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;

/**
 * Calls and lets go of facility crews, and lets a crew go once its facility has stood idle long enough. A player
 * facility's crew is every post that serves it: called, each is offered until let go; let go, a standing post waits
 * like an on-demand one until a run asks for it.
 */
final class FacilityCrews {

    enum Call {
        NONE,
        BOARDED,
        LEFT
    }

    private static final String NO_POSTS = "folkways.rts.facility.error.no_posts";

    private final DefinedFacilities service;
    private final Posts posts;

    FacilityCrews(DefinedFacilities service, Posts posts) {
        this.service = service;
        this.posts = posts;
    }

    Crew of(Entry entry, Optional<RuntimeFacilities.RuntimeFacility> runtime) {
        return runtime.flatMap(RuntimeFacilities.RuntimeFacility::crew).orElseGet(() -> new Defined(entry));
    }

    /** Share one survey between crew calls and duty offers. Discard it before any duty can change the world. */
    void refresh(Collection<Entry> entries, Iterable<ServerLevel> levels) {
        Map<ServerLevel, List<Post>> available = new LinkedHashMap<>();
        Map<ServerLevel, List<Post>> sourced = new LinkedHashMap<>();
        for (ServerLevel level : levels) {
            available.put(level, new ArrayList<>());
            sourced.put(level, posts.sourced(level));
        }
        Set<PostKey> called = new HashSet<>();
        Set<PostKey> dismissed = new HashSet<>();
        for (Entry entry : entries) {
            var facility = entry.facility;
            if (facility.posts().isEmpty() && (entry.call == Call.NONE || !Posts.hasSources())) {
                continue;
            }
            ServerLevel level = service.loaded(facility);
            if (level == null || facility.posts().isEmpty() && sourced.get(level).isEmpty()) {
                continue;
            }
            var fittings = facility.fittings(level);
            boolean valid = !facility.posts().isEmpty() && facility.invalidReason(level, fittings).isEmpty();
            if (!valid && entry.call == Call.NONE) {
                continue;
            }
            var controls = FacilityDefinition.controls(fittings);
            var declared = Posts.declared(level, facility, controls);
            if (valid) {
                available.get(level).addAll(declared);
            }
            // Even a damaged facility can still call an external post through a surviving control.
            if (entry.call != Call.NONE) {
                Set<PostKey> keys = entry.call == Call.BOARDED ? called : dismissed;
                declared.forEach(post -> keys.add(post.key()));
                Posts.covering(level, sourced.get(level), controls).forEach(post -> keys.add(post.key()));
            }
        }
        sourced.forEach((level, found) -> available.get(level).addAll(found));
        posts.refresh(available, called, dismissed);
    }

    /** Counts each crew's idle time and lets it go once it has stood idle for {@link Crew#IDLE_TICKS}. */
    void release(Collection<Entry> entries, Function<Entry, Crew> crews) {
        for (Entry entry : entries) {
            ServerLevel level = service.loaded(entry.facility);
            Crew crew = level == null ? null : crews.apply(entry);
            if (crew == null || !crew.releaseIdle() || !crew.idle(level) || crew.staffed(level) == 0) {
                entry.idleTicks = 0;
                continue;
            }
            if (++entry.idleTicks >= Crew.IDLE_TICKS) {
                entry.idleTicks = 0;
                crew.leave(level);
            }
        }
    }

    private final class Defined implements Crew {
        private final Entry entry;

        Defined(Entry entry) {
            this.entry = entry;
        }

        @Override
        public int posts(ServerLevel level) {
            return posts.resolve(level, entry.facility).size();
        }

        @Override
        public int staffed(ServerLevel level) {
            return (int) posts.resolve(level, entry.facility).stream().filter(post -> posts.staffed(level, post)).count();
        }

        @Override
        public Optional<String> board(ServerLevel level) {
            if (posts(level) == 0) {
                return Optional.of(NO_POSTS);
            }
            change(Call.BOARDED);
            return Optional.empty();
        }

        @Override
        public Optional<String> leave(ServerLevel level) {
            change(Call.LEFT);
            posts.resolve(level, entry.facility).forEach(post -> posts.dismiss(post.key()));
            return Optional.empty();
        }

        /** No run in the plan or a script's hands, and no trigger request waiting its turn. */
        @Override
        public boolean idle(ServerLevel level) {
            return entry.runs.isEmpty() && entry.scripts.isEmpty()
                && posts.resolve(level, entry.facility).stream().noneMatch(posts::requested)
                && entry.requests.values().stream().allMatch(request -> request.stalled != null);
        }

        @Override
        public boolean releaseIdle() {
            return entry.releaseIdle;
        }

        @Override
        public void releaseIdle(boolean on) {
            if (entry.releaseIdle != on) {
                entry.releaseIdle = on;
                entry.idleTicks = 0;
                service.saveIfOwned(entry);
            }
        }

        private void change(Call call) {
            entry.idleTicks = 0;
            if (entry.call != call) {
                entry.call = call;
                service.saveIfOwned(entry);
            }
        }
    }
}
