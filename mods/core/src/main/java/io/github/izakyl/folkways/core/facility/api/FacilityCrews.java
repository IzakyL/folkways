package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.DefinedFacilities.Entry;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import java.util.Collection;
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

    /** The posts called or let go by their facility's crew, for the posts' next refresh. */
    void calls(Collection<Entry> entries, Set<PostKey> called, Set<PostKey> dismissed) {
        for (Entry entry : entries) {
            if (entry.call == Call.NONE) {
                continue;
            }
            ServerLevel level = service.loaded(entry.facility);
            if (level != null) {
                posts.resolve(level, entry.facility).forEach(post ->
                    (entry.call == Call.BOARDED ? called : dismissed).add(post.key()));
            }
        }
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
            posts.resolve(level, entry.facility).forEach(post -> posts.withdraw(post.key()));
            return Optional.empty();
        }

        /** No run in the plan or a script's hands, and no trigger request waiting its turn. */
        @Override
        public boolean idle(ServerLevel level) {
            return entry.runs.isEmpty() && entry.scripts.isEmpty()
                && !service.runtime(entry.facility.id()).map(RuntimeFacilities.RuntimeFacility::operating).orElse(false)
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
