package io.github.izakyl.folkways.vanilla.person.look;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.library.Shelves;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// The looks a server carries to its players: models out of folders, and plain skins out of single pngs.
public record ModelLibrary(
        String fingerprint,
        Map<ResourceLocation, ResidentLook> entries,
        Map<String, byte[]> assets,
        List<String> rejected,
        List<String> skinsRejected,
        Map<ResourceLocation, String> packs) {

    public static final ModelLibrary EMPTY =
        new ModelLibrary("", Map.of(), Map.of(), List.of(), List.of(), Map.of());

    public static final Shelves.Shelf SHELF = new Shelves.Shelf("resident_model");
    public static final Shelves.Shelf SKINS = new Shelves.Shelf("resident_skin");

    static final int MAX_ASSET_BYTES = 8 * 1024 * 1024;
    static final int MAX_LIBRARY_BYTES = 32 * 1024 * 1024;

    public static final String FOLDER = SHELF.folder();
    public static final String SKIN_FOLDER = SKINS.folder();

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-models");

    private static final String GEOMETRY_FILE = "main.json";
    private static final String ANIMATION_FILE = "main.animation.json";
    private static final String TEXTURE_DIR = "textures";
    private static final String MANIFEST_FILE = "folkways.json";
    private static final String PNG_SUFFIX = ".png";

    private static final String YSM_IDLE = "idle";
    private static final String YSM_WALK = "walk";
    private static final String YSM_WORK = "swing_hand";
    private static final String YSM_RIDE = "ride";
    private static final String YSM_SIT = "sit";

    public ModelLibrary {
        entries = Map.copyOf(entries);
        assets = Map.copyOf(assets);
        rejected = List.copyOf(rejected);
        skinsRejected = List.copyOf(skinsRejected);
        packs = Map.copyOf(packs);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public static ModelLibrary scan(ResourceManager resources) {
        Map<ResourceLocation, IoSupplier<InputStream>> files = new LinkedHashMap<>();
        Map<ResourceLocation, String> packs = new LinkedHashMap<>();
        for (String folder : List.of(FOLDER, SKIN_FOLDER)) {
            resources.listResources(folder, path -> true).forEach((id, resource) -> {
                files.put(id, resource::open);
                packs.put(id, resource.sourcePackId());
            });
        }
        return read(files, packs);
    }

    public static ModelLibrary read(Map<ResourceLocation, IoSupplier<InputStream>> files) {
        return read(files, Map.of());
    }

    // packs names the pack each file came from, for the shelf to say where each entry was found.
    public static ModelLibrary read(Map<ResourceLocation, IoSupplier<InputStream>> files,
            Map<ResourceLocation, String> packs) {
        Map<ResourceLocation, Map<String, IoSupplier<InputStream>>> byModel = new TreeMap<>();
        Map<ResourceLocation, IoSupplier<InputStream>> skins = new TreeMap<>();
        for (Map.Entry<ResourceLocation, IoSupplier<InputStream>> file : files.entrySet()) {
            String path = file.getKey().getPath();
            if (path.startsWith(SKIN_FOLDER + "/")) {
                skins.put(file.getKey(), file.getValue());
                continue;
            }
            if (!path.startsWith(FOLDER + "/")) {
                continue;
            }
            String inFolder = path.substring(FOLDER.length() + 1);
            int slash = inFolder.indexOf('/');
            if (slash <= 0) {
                continue;
            }
            ResourceLocation model = PlatformIds.of(
                file.getKey().getNamespace(), inFolder.substring(0, slash));
            byModel.computeIfAbsent(model, key -> new TreeMap<>()).put(inFolder.substring(slash + 1), file.getValue());
        }
        Map<ResourceLocation, ResidentLook> entries = new LinkedHashMap<>();
        Map<String, byte[]> assets = new TreeMap<>();
        List<String> rejected = new ArrayList<>();
        Map<ResourceLocation, String> from = new LinkedHashMap<>();
        byModel.forEach((model, contents) -> {
            Set<ResourceLocation> before = Set.copyOf(entries.keySet());
            readModel(model, contents, entries, assets, rejected);
            String pack = packs.getOrDefault(model.withPath(FOLDER + "/" + model.getPath() + "/" + GEOMETRY_FILE), "");
            entries.keySet().stream().filter(id -> !before.contains(id)).forEach(id -> from.put(id, pack));
        });
        List<String> skinsRejected = new ArrayList<>();
        ResidentSkins.read(skins, packs, entries, assets, skinsRejected, from);
        return new ModelLibrary(fingerprintOf(assets), entries, assets, rejected, skinsRejected, from);
    }

    private static void readModel(ResourceLocation model, Map<String, IoSupplier<InputStream>> contents,
            Map<ResourceLocation, ResidentLook> entries, Map<String, byte[]> assets, List<String> rejected) {
        String label = model.toString();
        String name = model.getPath();
        byte[] geometry = read(contents, GEOMETRY_FILE, label, rejected);
        byte[] animations = read(contents, ANIMATION_FILE, label, rejected);
        if (geometry == null || animations == null) {
            return;
        }
        Set<String> animationNames = animationNamesIn(animations);
        if (animationNames.isEmpty()) {
            rejected.add(label + ": " + ANIMATION_FILE + " declares no animations");
            return;
        }
        Manifest manifest = readManifest(contents, model, rejected);
        if (manifest == null) {
            return;
        }
        String missing = firstMissing(animationNames, manifest);
        if (missing != null) {
            rejected.add(label + ": " + MANIFEST_FILE + " names animation '" + missing + "', which "
                + ANIMATION_FILE + " does not have; it has " + animationNames);
            return;
        }
        for (String animation : manifest.leisureAnimations().values()) {
            if (!animationNames.contains(animation)) {
                rejected.add(label + ": leisure animation is missing: " + animation);
                return;
            }
        }
        String idle = pick(manifest.idleAnimation(), YSM_IDLE, animationNames);
        String walk = pick(manifest.walkAnimation(), YSM_WALK, animationNames);
        JsonObject authored = JsonParser.parseString(new String(animations, StandardCharsets.UTF_8))
            .getAsJsonObject().getAsJsonObject("animations");
        // Some YSM packs leave walk as a controller placeholder and author the actual gait
        // under walk_slow. Explicit manifest choices always take precedence.
        if (manifest.walkAnimation().isEmpty() && !hasBones(authored, walk) && hasBones(authored, "walk_slow")) {
            walk = "walk_slow";
        }
        Optional<String> work = manifest.workAnimation().isPresent()
            ? manifest.workAnimation()
            : Optional.of(YSM_WORK).filter(animationNames::contains);
        // YSM sit is a floor pose; ride bends the legs for a chair or vehicle seat.
        Optional<String> seated = manifest.seatedAnimation().or(() ->
            java.util.stream.Stream.of(YSM_RIDE, YSM_SIT).filter(animationNames::contains).findFirst());
        Map<String, String> leisure = new LinkedHashMap<>(manifest.leisureAnimations());
        for (String motion : List.of("dining", "drinking")) {
            String named = motion.equals("dining") ? "use_mainhand:eat" : "use_mainhand:drink";
            String gesture = hasBones(authored, named) ? named : "use_mainhand";
            if (!leisure.containsKey(motion) && hasBones(authored, gesture)) {
                leisure.put(motion, gesture);
                if (seated.isPresent() && hasBones(authored, seated.get())) {
                    String composed = "folkways." + motion + "_seated";
                    authored.add(composed, MaidAssets.seatedGesture(authored.getAsJsonObject(seated.get()),
                        authored.getAsJsonObject(gesture)));
                    leisure.putIfAbsent(motion + "_seated", composed);
                }
            }
        }
        // Local model packs use their own names. Only compatible rigs get the same optional supplement.
        try {
            MaidAssets.supplement(authored, MaidAssets.residentMotions(),
                Set.copyOf(MaidAssets.boneNames(JsonParser.parseString(
                    new String(geometry, StandardCharsets.UTF_8)).getAsJsonObject())), "");
        } catch (RuntimeException ignored) {
            // Keep the existing model validation/fallback for geometry that cannot be interpreted here.
        }
        List<String> textures = texturesIn(contents, label, rejected);
        if (textures.isEmpty()) {
            return;
        }

        ResourceLocation geometryAt = model.withPath("geo/resident_models/" + name + ".geo.json");
        ResourceLocation animationsAt = model.withPath("animations/resident_models/" + name + ".animation.json");
        Map<String, byte[]> staged = new TreeMap<>();
        staged.put(packPath(geometryAt), geometry);
        staged.put(packPath(animationsAt), portableAnimations(authored));
        Map<ResourceLocation, ResidentLook> stagedEntries = new LinkedHashMap<>();
        for (String texture : textures) {
            String stem = texture.substring(TEXTURE_DIR.length() + 1, texture.length() - PNG_SUFFIX.length());
            byte[] pixels = read(contents, texture, label, rejected);
            if (pixels == null) {
                return;
            }
            ResourceLocation textureAt =
                model.withPath("textures/entity/resident_models/" + name + "/" + stem + PNG_SUFFIX);
            staged.put(packPath(textureAt), pixels);
            stagedEntries.put(
                model.withPath("model/" + name + "/" + stem),
                new ResidentLook(
                    new ResidentLook.Model(geometryAt, animationsAt, textureAt, idle, walk, work, seated,
                        manifest.fallback().orElse(ResidentLooks.FALLBACK.appearance().skin()), 1.0F, leisure),
                    manifest.weight()));
        }

        int already = assets.values().stream().mapToInt(bytes -> bytes.length).sum();
        int adding = staged.values().stream().mapToInt(bytes -> bytes.length).sum();
        if (already + adding > MAX_LIBRARY_BYTES) {
            rejected.add(label + ": the models are past " + MAX_LIBRARY_BYTES + " bytes in total; this model "
                + "(" + adding + " bytes) is not carried");
            return;
        }
        assets.putAll(staged);
        entries.putAll(stagedEntries);
    }

    private static boolean hasBones(JsonObject animations, String name) {
        return animations.get(name) instanceof JsonObject animation
            && animation.get("bones") instanceof JsonObject bones && bones.size() > 0;
    }

    // YSM-only queries and shorthand conditionals occur in walking and item-use clips too.
    // Translate every bone channel; an unsupported expression can reject the whole animation file.
    private static byte[] portableAnimations(JsonObject animations) {
        animations.entrySet().forEach(entry -> {
            if (entry.getValue() instanceof JsonObject animation
                    && animation.get("bones") instanceof JsonObject bones) {
                bones.entrySet().forEach(bone -> {
                    if (bone.getValue() instanceof JsonObject channels) {
                        for (String channel : List.of("rotation", "position", "scale")) {
                            if (channels.has(channel)) {
                                channels.add(channel, portableChannel(channels.get(channel)));
                            }
                        }
                    }
                });
            }
        });
        JsonObject written = new JsonObject();
        written.addProperty("format_version", "1.8.0");
        written.add("animations", animations);
        return written.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static JsonElement portableChannel(JsonElement value) {
        if (value.isJsonArray()) {
            var out = new com.google.gson.JsonArray();
            value.getAsJsonArray().forEach(part -> out.add(portableChannel(part)));
            return out;
        }
        if (value.isJsonObject()) {
            var out = new com.google.gson.JsonObject();
            value.getAsJsonObject().entrySet().forEach(part -> out.add(part.getKey(),
                List.of("easing", "lerp_mode").contains(part.getKey()) ? part.getValue() : portableChannel(part.getValue())));
            return out;
        }
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
            ? new com.google.gson.JsonPrimitive(Molang.portable(value.getAsString())) : value;
    }

    private static String firstMissing(Set<String> animationNames, Manifest manifest) {
        for (Optional<String> asked : List.of(manifest.idleAnimation(), manifest.walkAnimation(),
                manifest.workAnimation(), manifest.seatedAnimation())) {
            if (asked.isPresent() && !animationNames.contains(asked.get())) {
                return asked.get();
            }
        }
        return null;
    }

    private static String pick(Optional<String> asked, String preferred, Set<String> names) {
        if (asked.isPresent()) {
            return asked.get();
        }
        if (names.contains(preferred)) {
            return preferred;
        }
        return names.stream().filter(name -> name.contains(preferred)).findFirst()
            .orElseGet(() -> names.iterator().next());
    }

    private static List<String> texturesIn(Map<String, IoSupplier<InputStream>> contents, String model,
            List<String> rejected) {
        List<String> found = contents.keySet().stream()
            .filter(path -> path.startsWith(TEXTURE_DIR + "/") && path.endsWith(PNG_SUFFIX)
                && path.indexOf('/', TEXTURE_DIR.length() + 1) < 0)
            .sorted()
            .toList();
        if (found.isEmpty()) {
            rejected.add(model + ": " + TEXTURE_DIR + "/ holds no .png, so the model has no skin to wear");
        }
        return found;
    }

    private static Set<String> animationNamesIn(byte[] animations) {
        try {
            JsonElement parsed = JsonParser.parseString(new String(animations, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                return Set.of();
            }
            JsonElement declared = parsed.getAsJsonObject().get("animations");
            if (declared == null || !declared.isJsonObject()) {
                return Set.of();
            }
            return new LinkedHashSet<>(declared.getAsJsonObject().keySet());
        } catch (RuntimeException exception) {
            return Set.of();
        }
    }

    private static Manifest readManifest(Map<String, IoSupplier<InputStream>> contents, ResourceLocation model,
            List<String> rejected) {
        if (!contents.containsKey(MANIFEST_FILE)) {
            return Manifest.DEFAULT;
        }
        byte[] bytes = read(contents, MANIFEST_FILE, model.toString(), rejected);
        if (bytes == null) {
            return null;
        }
        ResourceLocation at = model.withPath(FOLDER + "/" + model.getPath() + "/" + MANIFEST_FILE);
        return manifest(bytes, at, Manifest.CODEC, Manifest.DEFAULT, rejected);
    }

    // Resource authors can supply malformed JSON. Never adopt a partial manifest: keep the same defaults
    // as an absent manifest, and report the full resource path so its author can correct it.
    static <T> T manifest(byte[] bytes, ResourceLocation at, Codec<T> codec, T fallback, List<String> rejected) {
        try {
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            var result = codec.parse(JsonOps.INSTANCE, parsed);
            return result.result().orElseThrow(() ->
                new IllegalArgumentException(result.error().orElseThrow().message()));
        } catch (RuntimeException invalid) {
            String error = at + ": " + invalid.getMessage();
            rejected.add(error);
            LOGGER.error("[folkways-models] {}", error);
            return fallback;
        }
    }

    static byte[] read(Map<String, IoSupplier<InputStream>> contents, String file, String model,
            List<String> rejected) {
        IoSupplier<InputStream> opener = contents.get(file);
        if (opener == null) {
            rejected.add(model + ": no " + file);
            return null;
        }
        try (InputStream stream = opener.get()) {
            byte[] bytes = stream.readNBytes(MAX_ASSET_BYTES + 1);
            if (bytes.length > MAX_ASSET_BYTES) {
                rejected.add(model + ": " + file + " is past the " + MAX_ASSET_BYTES + " bytes a single file may be");
                return null;
            }
            return bytes;
        } catch (IOException exception) {
            rejected.add(model + ": " + file + " is unreadable (" + exception.getMessage() + ")");
            return null;
        }
    }

    public static String packPath(ResourceLocation asset) {
        return "assets/" + asset.getNamespace() + "/" + asset.getPath();
    }

    private static String fingerprintOf(Map<String, byte[]> assets) {
        if (assets.isEmpty()) {
            return "";
        }
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the platform", exception);
        }
        assets.forEach((path, bytes) -> {
            digest.update(path.getBytes(StandardCharsets.UTF_8));
            digest.update(bytes);
        });
        StringBuilder hex = new StringBuilder();
        for (byte value : digest.digest()) {
            hex.append(Character.forDigit((value >> 4) & 0xF, 16)).append(Character.forDigit(value & 0xF, 16));
        }
        return hex.toString();
    }

    record Manifest(
            Optional<String> idleAnimation,
            Optional<String> walkAnimation,
            Optional<String> workAnimation,
            Optional<String> seatedAnimation,
            int weight,
            Optional<ResidentLook.Skin> fallback,
            Map<String, String> leisureAnimations) {

        Manifest(Optional<String> idleAnimation, Optional<String> walkAnimation, Optional<String> workAnimation,
                Optional<String> seatedAnimation, int weight, Optional<ResidentLook.Skin> fallback) {
            this(idleAnimation, walkAnimation, workAnimation, seatedAnimation, weight, fallback, Map.of());
        }

        static final Manifest DEFAULT = new Manifest(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), 1, Optional.empty());

        static final Codec<Manifest> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("idle_animation").forGetter(Manifest::idleAnimation),
            Codec.STRING.optionalFieldOf("walk_animation").forGetter(Manifest::walkAnimation),
            Codec.STRING.optionalFieldOf("work_animation").forGetter(Manifest::workAnimation),
            Codec.STRING.optionalFieldOf("seated_animation").forGetter(Manifest::seatedAnimation),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Manifest::weight),
            ResidentLook.Skin.CODEC.codec().optionalFieldOf("fallback").forGetter(Manifest::fallback),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("leisure_animations", Map.of())
                .forGetter(Manifest::leisureAnimations)
        ).apply(instance, Manifest::new));
    }

}
