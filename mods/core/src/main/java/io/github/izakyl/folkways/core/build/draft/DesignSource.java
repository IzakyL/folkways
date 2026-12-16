package io.github.izakyl.folkways.core.build.draft;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.StructureNbt;
import io.github.izakyl.folkways.core.script.api.Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.starlark.java.eval.Starlark;
import net.starlark.java.syntax.AssignmentStatement;
import net.starlark.java.syntax.CallExpression;
import net.starlark.java.syntax.DefStatement;
import net.starlark.java.syntax.DictExpression;
import net.starlark.java.syntax.Expression;
import net.starlark.java.syntax.ListExpression;
import net.starlark.java.syntax.ParserInput;
import net.starlark.java.syntax.ReturnStatement;
import net.starlark.java.syntax.StarlarkFile;
import net.starlark.java.syntax.StringLiteral;

/** A drawing made from whole pattern calls. Its only saved form is the ordinary draw function below. */
public final class DesignSource {
    private static final String HEADER = "accepts = [\"zone\"]\n\ndef draw(site):\n";

    private DesignSource() {
    }

    public record Instance(ResourceLocation id, String source, Blueprint blueprint, CompoundTag knobs, Vec3i size,
            BlockPos origin, Direction facing, List<BlockPos> path) {
        public Instance {
            knobs = knobs.copy();
            path = List.copyOf(path);
        }
    }

    public record Composition(List<Instance> parts, boolean route) {
        public Composition {
            parts = List.copyOf(parts);
        }
    }

    public static String write(List<Instance> parts) {
        return write(parts, true);
    }

    public static String write(List<Instance> parts, boolean route) {
        StringBuilder text = new StringBuilder(HEADER);
        StringJoiner names = new StringJoiner(", ");
        for (int i = 0; i < parts.size(); i++) {
            Instance part = parts.get(i);
            String name = "part_" + (i + 1);
            names.add(name);
            text.append("    ").append(name).append(" = instance(").append(Starlark.repr(part.id().toString()))
                .append(", at = ").append(point(part.origin()));
            if (part.blueprint() != null) {
                text.append(", blueprint = ").append(Starlark.repr(encode(part.blueprint())));
            } else {
                if (part.path().isEmpty()) {
                    text.append(", size = ").append(point(part.size()));
                } else {
                    text.append(", path = ").append(part.path().stream().map(DesignSource::point)
                        .collect(Collectors.joining(", ", "[", "]")));
                }
                text.append(", facing = ").append(Starlark.repr(part.facing().getName()))
                    .append(", knobs = ").append(knobs(part.knobs()));
                if (part.source() != null) {
                    text.append(", source = '''").append(part.source().replace("\\", "\\\\")
                        .replace("'", "\\'").replace("\r", "\\r")).append("'''");
                }
            }
            text.append(")\n");
        }
        text.append("    return [").append(names);
        if (route && !parts.isEmpty()) {
            text.append(", route([").append(names).append("])");
        }
        return text.append("]\n").toString();
    }

    private static String point(Vec3i at) {
        return "point(" + at.getX() + ", " + at.getY() + ", " + at.getZ() + ")";
    }

    public static String knobs(CompoundTag saved) {
        StringJoiner fields = new StringJoiner(", ", "{", "}");
        for (String key : saved.getAllKeys().stream().sorted().toList()) {
            String value = switch (saved.getTagType(key)) {
                case Tag.TAG_BYTE -> saved.getBoolean(key) ? "True" : "False";
                case Tag.TAG_INT -> Integer.toString(saved.getInt(key));
                case Tag.TAG_STRING -> Starlark.repr(saved.getString(key));
                case Tag.TAG_COMPOUND -> Starlark.repr(saved.getCompound(key).toString());
                default -> throw new IllegalArgumentException(key);
            };
            fields.add(Starlark.repr(key) + ": " + value);
        }
        return fields.toString();
    }

    public static Optional<List<Instance>> read(String source) {
        return parse(source).filter(Composition::route).map(Composition::parts);
    }

    /** Only take ownership when re-emitting the calls preserves every token, including user comments. */
    public static Optional<Composition> parse(String source) {
        if (!source.startsWith(HEADER) || source.length() > Profile.MAX_PATTERN_SOURCE) {
            return Optional.empty();
        }
        try {
            var file = StarlarkFile.parse(ParserInput.fromString(source, "design.star"));
            if (!file.ok() || file.getStatements().size() != 2
                    || !(file.getStatements().get(1) instanceof DefStatement draw)) {
                return Optional.empty();
            }
            List<Instance> parts = new ArrayList<>();
            var body = draw.getBody();
            for (int i = 0; i + 1 < body.size(); i++) {
                if (!(body.get(i) instanceof AssignmentStatement statement)
                        || !(statement.getRHS() instanceof CallExpression call)) {
                    return Optional.empty();
                }
                parts.add(instance(call));
            }
            String original = source.endsWith("\n") ? source : source + "\n";
            if (!(body.getLast() instanceof ReturnStatement returned)
                    || !(returned.getResult() instanceof ListExpression outputs)) {
                return Optional.empty();
            }
            boolean routed = outputs.getElements().size() == parts.size() + 1;
            if (!parts.isEmpty() && write(parts, routed).equals(original)) {
                return Optional.of(new Composition(parts, routed));
            }
        } catch (RuntimeException | CommandSyntaxException invalid) {
            // Computed arguments and hand-written functions stay in the normal script editor.
        }
        return Optional.empty();
    }

    private static Instance instance(CallExpression call) throws CommandSyntaxException {
        var args = call.getArguments();
        ResourceLocation id = ResourceLocation.parse(string(args.get(0).getValue()));
        BlockPos origin = point(args.get(1).getValue());
        if ("blueprint".equals(args.get(2).getName())) {
            Blueprint blueprint = decode(string(args.get(2).getValue()));
            return new Instance(id, null, blueprint, new CompoundTag(), blueprint.volume().size(), origin,
                Direction.NORTH, List.of());
        }
        var dimensions = args.get(2).getValue();
        List<BlockPos> path = dimensions instanceof ListExpression points
            ? points.getElements().stream().map(DesignSource::point).toList() : List.of();
        Vec3i size = path.isEmpty() ? point(dimensions) : new Vec3i(1, 1, 1);
        Direction facing = Direction.byName(string(args.get(3).getValue()));
        CompoundTag values = new CompoundTag();
        for (var entry : ((DictExpression) args.get(4).getValue()).getEntries()) {
            String key = string(entry.getKey());
            Expression value = entry.getValue();
            if (value instanceof StringLiteral literal) {
                String written = literal.getValue();
                if (written.startsWith("{")) {
                    values.put(key, TagParser.parseTag(written));
                } else {
                    values.putString(key, written);
                }
            } else if (value.toString().equals("True") || value.toString().equals("False")) {
                values.putBoolean(key, value.toString().equals("True"));
            } else {
                values.putInt(key, Integer.parseInt(value.toString()));
            }
        }
        String source = args.size() == 6 ? string(args.get(5).getValue()) : null;
        return new Instance(id, source, null, values, size, origin, facing, path);
    }

    private static String string(Expression value) {
        return ((StringLiteral) value).getValue();
    }

    private static BlockPos point(Expression value) {
        var args = ((CallExpression) value).getArguments();
        return new BlockPos(Integer.parseInt(args.get(0).getValue().toString()),
            Integer.parseInt(args.get(1).getValue().toString()), Integer.parseInt(args.get(2).getValue().toString()));
    }

    private static String encode(Blueprint blueprint) {
        var file = DraftTemplate.of(DesignPreview.blueprint(blueprint),
            SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        try (var bytes = new ByteArrayOutputStream()) {
            NbtIo.writeCompressed(file, bytes);
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException error) {
            throw new IllegalArgumentException("Invalid blueprint", error);
        }
    }

    static Blueprint decode(String encoded) {
        if (encoded.length() > Profile.MAX_PATTERN_SOURCE) {
            throw new IllegalArgumentException("Blueprint exceeds pattern size limit");
        }
        try (var bytes = new ByteArrayInputStream(Base64.getDecoder().decode(encoded))) {
            CompoundTag file = NbtIo.readCompressed(bytes, NbtAccounter.create(TemplateLibraryPacket.MOST_BYTES));
            Blueprint blueprint = StructureNbt.toBlueprint(file,
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
                java.util.UUID.nameUUIDFromBytes(encoded.getBytes(java.nio.charset.StandardCharsets.US_ASCII)),
                "blueprint", 0, StructureNbt.AirMeaning.EXCAVATE, FolkwaysConfig.maxBuildCells())
                .orElseThrow(() -> new IllegalArgumentException("Invalid blueprint"));
            blueprint.compatible();
            return blueprint;
        } catch (IOException error) {
            throw new IllegalArgumentException("Invalid blueprint", error);
        }
    }
}
