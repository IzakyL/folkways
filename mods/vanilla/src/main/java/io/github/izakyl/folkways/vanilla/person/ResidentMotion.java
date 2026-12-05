package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.vanilla.person.fear.FearContent;
import java.util.List;
import java.util.Locale;

/** The presentation of what a resident is actually doing, not the job they are walking toward. */
public enum ResidentMotion {
    NONE, HOEING, HARVESTING, GATHERING, CHOPPING_WOOD, HERDING, FISHING, CHOPPING, COOKING,
    PREPARING, SERVING, CRAFTING, PATROLLING, FLEEING,
    DINING, DRINKING, PETTING, RELAXING, SLEEPING;

    public String id() {
        return this == NONE ? "" : name().toLowerCase(Locale.ROOT);
    }

    /** Which way a directed motion reaches: down to the ground, ahead at chest height, or up overhead. */
    public enum Reach {
        LOW, LEVEL, HIGH;

        // Measured from the feet to the middle of the cell reached for: a bush or an egg at the feet is stooped
        // to, a branch at the face is reached ahead, anything above the head is reached up for.
        public static Reach of(double rise) {
            return rise < 0.9 ? LOW : rise < 2.0 ? LEVEL : HIGH;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Whether the motion is one gesture played toward a direction, with a clip for each way it reaches. */
    public boolean directed() {
        return this == GATHERING;
    }

    /** The clip that shows this motion reaching the given way. */
    public String clip(Reach reach) {
        return directed() ? id() + "_" + reach.id() : id();
    }

    /** Every clip of every motion. */
    public static List<String> allClips() {
        return java.util.Arrays.stream(values()).flatMap(motion -> motion.clips().stream()).toList();
    }

    /** Every clip this motion is shown with. */
    public List<String> clips() {
        if (this == NONE) {
            return List.of();
        }
        return directed() ? java.util.Arrays.stream(Reach.values()).map(this::clip).toList() : List.of(id());
    }

    public static ResidentMotion named(String id) {
        for (ResidentMotion motion : values()) {
            if (motion.id().equals(id)) {
                return motion;
            }
        }
        return NONE;
    }

    public static ResidentMotion from(Doing doing, WorkGesture gesture, String leisureMotion,
            boolean sleeping, boolean casting) {
        if (sleeping || gesture == WorkGesture.LIE) {
            return SLEEPING;
        }
        ResidentMotion leisure = switch (leisureMotion) {
            case "strolling" -> NONE;
            default -> named(leisureMotion);
        };
        if (leisure != NONE) {
            return leisure;
        }
        if (casting || gesture == WorkGesture.CAST) {
            return FISHING;
        }
        if (gesture == WorkGesture.GATHER) {
            return GATHERING;
        }
        if (doing == null) {
            return NONE;
        }
        String namespace = doing.what().getNamespace();
        if (!namespace.equals("folkways_core") && !namespace.equals("folkways_vanilla")) {
            return NONE;
        }
        // A flight is all running: the walk toward the escape point is the whole of it.
        if (doing.toward().orElse(doing.what()).equals(FearContent.FLEEING)) {
            return FLEEING;
        }
        String path = doing.what().getPath();
        // Putting goods in and taking them out, loading a furnace or smoker included, and stoking or operating a
        // machine show only the arm swing each action sends; a bespoke clip is kept for work that has its own.
        return switch (path) {
            case "walking" -> NONE;
            case "tilling", "planting", "weeding", "restoring_grass" -> HOEING;
            case "harvesting", "foraging", "gleaning", "gathering_seeds" -> HARVESTING;
            case "felling", "clearing" -> CHOPPING_WOOD;
            case "feeding", "shearing", "milking", "culling", "harvesting_honey" -> HERDING;
            case "fishing" -> FISHING;
            case "chopping_food" -> CHOPPING;
            case "cooking_food" -> COOKING;
            case "preparing_food" -> PREPARING;
            case "serving_food", "setting_table" -> SERVING;
            case "crafting" -> CRAFTING;
            case "patrolling", "keeping_post" -> PATROLLING;
            case "eating", "dining_eating" -> DINING;
            case "dining_drinking" -> DRINKING;
            case "petting" -> PETTING;
            case "relaxing" -> RELAXING;
            case "sleeping" -> SLEEPING;
            default -> NONE;
        };
    }
}
