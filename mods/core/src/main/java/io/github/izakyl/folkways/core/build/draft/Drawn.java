package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.card.api.notice.Notice;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public sealed interface Drawn {

    record Ready(BlockPos corner, Draft draft, Map<String, Double> reports, List<BlockPos> resolvedPath,
            List<ResourceLocation> missing, List<ShapeTrace> shapes, List<DesignPreview.Part> placed)
            implements Drawn {

        public Ready {
            corner = corner.immutable();
            Objects.requireNonNull(draft, "draft");
            reports = Map.copyOf(reports);
            resolvedPath = List.copyOf(resolvedPath);
            missing = List.copyOf(missing);
            shapes = List.copyOf(shapes);
            placed = List.copyOf(placed);
        }

        public Ready(BlockPos corner, Draft draft) {
            this(corner, draft, Map.of(), List.of(), List.of(), List.of(), List.of());
        }

        Ready joining(Draft joined) {
            return new Ready(corner, joined, reports, resolvedPath, missing, shapes, placed);
        }

        Ready withDetails(Derivation drawing) {
            return new Ready(corner, draft, drawing.reports(), drawing.resolvedPath(), drawing.missing(),
                drawing.shapes(), drawing.placed());
        }
    }

    record Refused(DraftRefusal why, String detail, Optional<Notice> explanation) implements Drawn {

        public Refused {
            Objects.requireNonNull(why, "why");
            detail = detail == null ? "" : detail;
            Objects.requireNonNull(explanation, "explanation");
        }

        public Refused(DraftRefusal why, String detail) {
            this(why, detail, Optional.empty());
        }

        public Component component() {
            return Component.translatable(why.translationKey(), explanation.map(PatternText::component)
                .orElseGet(() -> Component.literal(detail)));
        }
    }

    static Drawn refused(DraftRefusal why) {
        return new Refused(why, "");
    }

    static Drawn refused(DraftRefusal why, String detail) {
        return new Refused(why, detail);
    }
}
