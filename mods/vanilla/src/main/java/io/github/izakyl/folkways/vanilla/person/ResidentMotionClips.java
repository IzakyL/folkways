package io.github.izakyl.folkways.vanilla.person;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;

/**
 * The key-posed work and life clips, one per {@link ResidentMotion} and one per way a directed motion reaches, as authored in
 * Blender. Model looks receive them as GeckoLib supplement clips;
 * skin looks sample them here. Values are Bedrock degrees and reference-rig pixels, keyed linearly.
 */
public final class ResidentMotionClips {
    public static final String RESOURCE = "/assets/folkways_vanilla/resident_motion/winefox.animation.json";

    private static volatile Map<String, Clip> clips;

    private ResidentMotionClips() {
    }

    /** The clip of the given name, as {@link ResidentMotion#clip} names it. */
    public static Optional<Clip> of(String clip) {
        return Optional.ofNullable(all().get(clip));
    }

    public static Map<String, Clip> all() {
        Map<String, Clip> loaded = clips;
        if (loaded == null) {
            loaded = parse(file());
            clips = loaded;
        }
        return loaded;
    }

    /** The clip file as shipped, or an empty file if it cannot be read. */
    public static JsonObject file() {
        try (var stream = ResidentMotionClips.class.getResourceAsStream(RESOURCE)) {
            if (stream != null) {
                return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } catch (java.io.IOException | RuntimeException exception) {
            LoggerFactory.getLogger("folkways-models").warn("Resident motion library is unreadable", exception);
        }
        return new JsonObject();
    }

    static Map<String, Clip> parse(JsonObject file) {
        Map<String, Clip> parsed = new java.util.LinkedHashMap<>();
        if (!(file.get("animations") instanceof JsonObject animations)) {
            return parsed;
        }
        for (String name : ResidentMotion.allClips()) {
            if (!(animations.get(name) instanceof JsonObject clip) || !(clip.get("bones") instanceof JsonObject bones)) {
                continue;
            }
            Map<String, Channel> rotations = new HashMap<>();
            Channel position = null;
            for (var bone : bones.entrySet()) {
                if (!(bone.getValue() instanceof JsonObject channels)) {
                    continue;
                }
                if (channels.get("rotation") instanceof JsonObject keys) {
                    rotations.put(bone.getKey(), Channel.of(keys));
                }
                if (bone.getKey().equals("AllBody") && channels.get("position") instanceof JsonObject keys) {
                    position = Channel.of(keys);
                }
            }
            float length = clip.has("animation_length") ? clip.get("animation_length").getAsFloat() : 1;
            parsed.put(name, new Clip(Math.max(length, 0.05F), Map.copyOf(rotations), position));
        }
        return parsed;
    }

    /** One looping clip. */
    public record Clip(float length, Map<String, Channel> rotations, Channel position) {
        public boolean keys(String bone) {
            return rotations.containsKey(bone);
        }

        /** The bone's rotation offset in degrees at a time in seconds, looping; zero if the clip leaves it alone. */
        public Vector3f rotation(String bone, float seconds, Vector3f into) {
            Channel channel = rotations.get(bone);
            return channel == null ? into.zero() : channel.sample(wrap(seconds), into);
        }

        private float wrap(float seconds) {
            float time = seconds % length;
            return time < 0 ? time + length : time;
        }

        /** The whole body's offset in reference-rig pixels, y up; zero if the clip does not move it. */
        public Vector3f position(float seconds, Vector3f into) {
            return position == null ? into.zero() : position.sample(wrap(seconds), into);
        }
    }

    /** Keyframes of one channel, interpolated linearly as GeckoLib does for plain keys. */
    public record Channel(float[] times, float[] values) {
        static Channel of(JsonObject keys) {
            List<float[]> frames = new ArrayList<>();
            for (var key : keys.entrySet()) {
                JsonElement value = key.getValue();
                var vector = value.isJsonArray() ? value.getAsJsonArray()
                    : value.getAsJsonObject().getAsJsonArray("post");
                frames.add(new float[] {Float.parseFloat(key.getKey()),
                    vector.get(0).getAsFloat(), vector.get(1).getAsFloat(), vector.get(2).getAsFloat()});
            }
            frames.sort((a, b) -> Float.compare(a[0], b[0]));
            float[] times = new float[frames.size()];
            float[] values = new float[frames.size() * 3];
            for (int index = 0; index < frames.size(); index++) {
                times[index] = frames.get(index)[0];
                System.arraycopy(frames.get(index), 1, values, index * 3, 3);
            }
            return new Channel(times, values);
        }

        Vector3f sample(float seconds, Vector3f into) {
            int last = times.length - 1;
            if (seconds <= times[0]) {
                return into.set(values[0], values[1], values[2]);
            }
            if (seconds >= times[last]) {
                return into.set(values[last * 3], values[last * 3 + 1], values[last * 3 + 2]);
            }
            int high = 1;
            while (times[high] < seconds) {
                high++;
            }
            int low = high - 1;
            float part = (seconds - times[low]) / (times[high] - times[low]);
            return into.set(
                values[low * 3] + (values[high * 3] - values[low * 3]) * part,
                values[low * 3 + 1] + (values[high * 3 + 1] - values[low * 3 + 1]) * part,
                values[low * 3 + 2] + (values[high * 3 + 2] - values[low * 3 + 2]) * part);
        }
    }
}
