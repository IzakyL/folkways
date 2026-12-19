package io.github.izakyl.folkways.core.front.api;

import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import java.util.List;

public sealed interface Endorsed {

    record Joins(List<Body> bodies) implements Endorsed {

        public Joins(Body body) {
            this(List.of(body));
        }

        public Joins {
            bodies = List.copyOf(bodies);
        }
    }

    record Leaves(Body body) implements Endorsed {
    }

    record Refused(Notice why) implements Endorsed {
    }

    record Pending() implements Endorsed {
    }
}
