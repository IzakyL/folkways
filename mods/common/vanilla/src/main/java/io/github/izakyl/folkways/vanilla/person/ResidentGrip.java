package io.github.izakyl.folkways.vanilla.person;

import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

// A weapon follows the arm pose, while ordinary tools prefer the pack's hand locator.
final class ResidentGrip<B> {
    B hand;
    B otherHand;
    float gripOffset;
    float otherGripOffset;

    ResidentGrip(Iterable<B> bones, Function<B, String> names, Predicate<B> hidden, boolean weapon) {
        int other = Integer.MAX_VALUE;
        int best = Integer.MAX_VALUE;
        for (B bone : bones) {
            if (hidden.test(bone)) continue;
            String name = names.apply(bone).replace("_", "").toLowerCase(Locale.ROOT);
            int rank = switch (name) {
                case "righthandlocator", "rightitem", "itemright" -> weapon ? 4 : 0;
                case "righthand", "handright" -> 1;
                case "rightforearm", "forearmright" -> 2;
                case "rightarm", "armright", "rarm" -> weapon ? 0 : 3;
                default -> Integer.MAX_VALUE;
            };
            if (rank < best) {
                hand = bone;
                best = rank;
                gripOffset = switch (name) {
                    case "rightarm", "armright", "rarm" -> 10;
                    case "rightforearm", "forearmright" -> 5;
                    default -> 0;
                };
            }
            int otherRank = switch (name) {
                case "lefthand", "handleft" -> 1;
                case "leftforearm", "forearmleft" -> 2;
                case "leftarm", "armleft", "larm" -> 3;
                default -> Integer.MAX_VALUE;
            };
            if (otherRank < other) {
                otherHand = bone;
                other = otherRank;
                otherGripOffset = otherRank == 3 ? 10 : otherRank == 2 ? 5 : 0;
            }
        }
    }
}
