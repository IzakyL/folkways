package io.github.izakyl.folkways.vanilla.person.look;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentMotion;
import io.github.izakyl.folkways.vanilla.person.ResidentMotionClips;
import io.github.izakyl.folkways.vanilla.person.fear.FearContent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3f;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ResidentMotionGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentMotionGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void actualDoingAndLifeMotions(GameTestHelper helper) {
        Map<ResidentMotion, String> paths = Map.ofEntries(
            Map.entry(ResidentMotion.HOEING, "tilling planting weeding restoring_grass"),
            Map.entry(ResidentMotion.HARVESTING, "harvesting gathering_seeds foraging gleaning"),
            Map.entry(ResidentMotion.CHOPPING_WOOD, "felling folkways_core:clearing"),
            Map.entry(ResidentMotion.HERDING, "feeding shearing milking harvesting_honey culling"),
            Map.entry(ResidentMotion.FISHING, "fishing"),
            Map.entry(ResidentMotion.CHOPPING, "chopping_food"),
            Map.entry(ResidentMotion.COOKING, "cooking_food"),
            Map.entry(ResidentMotion.PREPARING, "preparing_food"),
            Map.entry(ResidentMotion.SERVING, "serving_food setting_table"),
            Map.entry(ResidentMotion.CRAFTING, "crafting"),
            Map.entry(ResidentMotion.FLEEING, "fleeing"),
            Map.entry(ResidentMotion.PATROLLING, "patrolling keeping_post"),
            Map.entry(ResidentMotion.DINING, "eating dining_eating"),
            Map.entry(ResidentMotion.DRINKING, "dining_drinking"),
            Map.entry(ResidentMotion.PETTING, "petting"),
            Map.entry(ResidentMotion.RELAXING, "relaxing"),
            Map.entry(ResidentMotion.SLEEPING, "sleeping"));
        paths.forEach((motion, names) -> {
            for (String path : names.split(" ")) {
                ResourceLocation id = ResourceLocation.parse(path.contains(":") ? path : "folkways_vanilla:" + path);
                helper.assertValueEqual(ResidentMotion.from(Doing.open(id), WorkGesture.NONE, "", false, false),
                    motion, id.toString());
            }
        });
        // Putting in and taking out, at a store or a furnace, smoker or blast furnace, stoking and operating show
        // only the arm swing each action sends.
        for (String plain : ("folkways_core:fetching folkways_core:stowing folkways_core:picking_up picking_up "
                + "collecting loading unloading fueling folkways_core:operating composting packing tidying "
                + "refilling clearing_station taking_supplies keeping_seeds patrol_resupplying brewing "
                + "folkways_core:building folkways_core:mending repairing breathing").split(" ")) {
            ResourceLocation id = ResourceLocation.parse(plain.contains(":") ? plain : "folkways_vanilla:" + plain);
            helper.assertValueEqual(ResidentMotion.from(Doing.open(id), WorkGesture.NONE, "", false, false),
                ResidentMotion.NONE, id + " shows the plain swing");
        }
        helper.assertValueEqual(ResidentMotion.from(Doing.heading(FearContent.FLEEING, Optional.empty(),
            Doing.Wares.NONE), WorkGesture.NONE, "", false, false), ResidentMotion.FLEEING, "running from danger");
        Doing walking = Doing.heading(ResourceLocation.parse("folkways_vanilla:chopping_food"),
            Optional.empty(), Doing.Wares.NONE);
        helper.assertValueEqual(ResidentMotion.from(walking, WorkGesture.NONE, "", false, false),
            ResidentMotion.NONE, "heading for work is not doing work");
        helper.assertValueEqual(ResidentMotion.from(null, WorkGesture.CAST, "", false, false),
            ResidentMotion.FISHING, "casting gesture");
        helper.assertValueEqual(ResidentMotion.from(Doing.open(ResourceLocation.parse("folkways_vanilla:harvesting")),
            WorkGesture.GATHER, "", false, false), ResidentMotion.GATHERING, "picking by hand gathers");
        helper.assertValueEqual(List.of(ResidentMotion.Reach.of(0.5), ResidentMotion.Reach.of(1.5),
            ResidentMotion.Reach.of(3.5)), List.of(ResidentMotion.Reach.LOW, ResidentMotion.Reach.LEVEL,
            ResidentMotion.Reach.HIGH), "a bush at the feet, a branch at the face, the crown overhead");
        helper.assertValueEqual(ResidentMotion.GATHERING.clips(), List.of("gathering_low", "gathering_level",
            "gathering_high"), "one gathering clip for each way it reaches");
        helper.assertValueEqual(ResidentMotion.from(null, WorkGesture.NONE, "relaxing", false, false),
            ResidentMotion.RELAXING, "leisure gesture");
        helper.assertValueEqual(ResidentMotion.from(null, WorkGesture.NONE, "dining", true, false),
            ResidentMotion.SLEEPING, "sleep takes precedence");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void originalClipsFilterSafely(GameTestHelper helper) {
        JsonObject source = MaidAssets.residentMotions();
        helper.assertValueEqual(source.get("format_version").getAsString(), "1.8.0", "Bedrock format");
        JsonObject clips = source.getAsJsonObject("animations");
        helper.assertValueEqual(clips.size(), ResidentMotion.allClips().size(), "a clip for every motion and way");
        for (String motion : ResidentMotion.allClips()) {
            JsonObject clip = clips.getAsJsonObject(motion);
            double length = clip.get("animation_length").getAsDouble();
            helper.assertTrue(clip.get("loop").getAsBoolean() && length > 0, "loop and length for " + motion);
            clip.getAsJsonObject("bones").entrySet().forEach(bone -> {
                JsonObject channels = bone.getValue().getAsJsonObject();
                helper.assertTrue(channels.keySet().stream().allMatch(name -> name.equals("rotation")
                    || name.equals("position") && bone.getKey().equals("AllBody")),
                    motion + ": rotations, and a position only for the whole body");
                channels.entrySet().forEach(channel -> {
                    var keys = channel.getValue().getAsJsonObject();
                    helper.assertTrue(keys.has("0.0"), motion + " " + bone.getKey() + " starts at 0");
                    helper.assertValueEqual(keys.getAsJsonArray("0.0"), keys.getAsJsonArray(fmt(length)),
                        motion + " " + bone.getKey() + " loops seamlessly");
                    keys.entrySet().forEach(key ->
                        helper.assertValueEqual(key.getValue().getAsJsonArray().size(), 3, "a vector key"));
                });
            });
        }
        JsonObject target = new JsonObject();
        JsonObject authored = new JsonObject();
        authored.addProperty("loop", false);
        target.add("maid.test.folkways.hoeing", authored);
        Set<String> core = Set.of("UpperBody", "RightArm", "RightForeArm", "LeftArm", "LeftForeArm");
        MaidAssets.supplement(target, source, Set.of("Head", "RightArm"), "maid.test.");
        helper.assertValueEqual(target.size(), 1, "unrelated rig untouched");
        MaidAssets.supplement(target, source, core, "maid.test.");
        helper.assertValueEqual(target.size(), ResidentMotion.allClips().size(),
            "compatible rig receives the motion library");
        helper.assertTrue(target.get("maid.test.folkways.hoeing") == authored, "authored animation preserved");
        JsonObject filtered = target.getAsJsonObject("maid.test.folkways.chopping").getAsJsonObject("bones");
        helper.assertValueEqual(filtered.keySet(), core, "absent optional bones filtered");
        helper.assertTrue(clips.getAsJsonObject("chopping").getAsJsonObject("bones").has("LeftHand"),
            "source is unchanged for the next model");
        // Kneeling lowers the whole body and bends the legs to match; without the body bone, the legs stay put.
        Set<String> legged = new java.util.HashSet<>(core);
        legged.addAll(Set.of("LeftLeg", "LeftLowerLeg", "RightLeg", "RightLowerLeg"));
        JsonObject kneeling = new JsonObject();
        MaidAssets.supplement(kneeling, source, legged, "");
        helper.assertTrue(!kneeling.getAsJsonObject("folkways.petting").getAsJsonObject("bones").has("LeftLeg"),
            "no kneeling legs on a rig that cannot lower its body");
        legged.add("AllBody");
        kneeling = new JsonObject();
        MaidAssets.supplement(kneeling, source, legged, "");
        helper.assertTrue(kneeling.getAsJsonObject("folkways.petting").getAsJsonObject("bones").has("LeftLeg"),
            "kneeling legs on a rig that lowers its body");
        helper.assertTrue(!MaidAssets.hasBones(new JsonObject()), "empty authored animation is not a gesture");
        helper.succeed();
    }

    // Each motion is posed on its own, not one template with different numbers: sampled across its cycle, every
    // pair of motions differs clearly somewhere in the arms, torso or head.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void motionsAreDistinctKeyPoses(GameTestHelper helper) {
        var clips = ResidentMotionClips.all();
        helper.assertValueEqual(clips.size(), ResidentMotion.allClips().size(), "the skin samples every motion");
        List<String> bones = List.of("UpBody", "UpperBody", "Head", "RightArm", "RightForeArm", "LeftArm",
            "LeftForeArm");
        Map<String, float[]> poses = new java.util.LinkedHashMap<>();
        clips.forEach((motion, clip) -> {
            float[] pose = new float[bones.size() * 3 * 8];
            var value = new Vector3f();
            for (int step = 0; step < 8; step++) {
                for (int bone = 0; bone < bones.size(); bone++) {
                    clip.rotation(bones.get(bone), clip.length() * step / 8, value);
                    int at = (step * bones.size() + bone) * 3;
                    pose[at] = value.x;
                    pose[at + 1] = value.y;
                    pose[at + 2] = value.z;
                }
            }
            poses.put(motion, pose);
            var start = clip.rotation("RightArm", 0, new Vector3f());
            helper.assertTrue(start.distance(clip.rotation("RightArm", clip.length(), new Vector3f())) < 0.01F,
                motion + " loops");
            float travel = 0;
            for (int step = 1; step <= 40; step++) {
                travel += clip.rotation("RightArm", clip.length() * step / 40, new Vector3f())
                    .distance(clip.rotation("RightArm", clip.length() * (step - 1) / 40, new Vector3f()));
            }
            helper.assertTrue(motion.equals(ResidentMotion.SLEEPING.id()) ? travel > 1 : travel > 15,
                motion + " moves the working arm, " + travel);
        });
        List<String> names = List.copyOf(poses.keySet());
        for (var a : poses.entrySet()) {
            for (var b : poses.entrySet()) {
                if (names.indexOf(a.getKey()) >= names.indexOf(b.getKey())) {
                    continue;
                }
                float worst = 0;
                for (int index = 0; index < a.getValue().length; index++) {
                    worst = Math.max(worst, Math.abs(a.getValue()[index] - b.getValue()[index]));
                }
                helper.assertTrue(worst > 20, a.getKey() + " and " + b.getKey() + " differ by only " + worst);
            }
        }
        var petting = clips.get(ResidentMotion.PETTING.id());
        helper.assertTrue(petting.position(0, new Vector3f()).y < -5 && petting.keys("LeftLeg"),
            "petting kneels down");
        helper.assertTrue(Math.abs(petting.rotation("UpBody", 0, new Vector3f()).x) < 15,
            "petting kneels with the back upright");
        var relaxing = clips.get(ResidentMotion.RELAXING.id());
        helper.assertTrue(relaxing.position(0, new Vector3f()).y < -12 && relaxing.keys("LeftLeg")
            && relaxing.rotation("LeftLeg", 0, new Vector3f()).x < -70, "relaxing sits on the ground, legs out");
        var fleeing = clips.get(ResidentMotion.FLEEING.id());
        helper.assertTrue(!fleeing.keys("LeftLeg") && !fleeing.keys("RightLeg") && fleeing.position() == null
            && fleeing.rotation("UpBody", 0, new Vector3f()).x > 10, "fleeing hunches over the running legs");
        float glance = 0;
        for (int step = 0; step < 32; step++) {
            glance = Math.max(glance, Math.abs(fleeing.rotation("Head", fleeing.length() * step / 32, new Vector3f()).y));
        }
        helper.assertTrue(glance > 50, "fleeing looks back over the shoulder, " + glance);
        var sleeping = clips.get(ResidentMotion.SLEEPING.id());
        helper.assertTrue(sleeping.position(0, new Vector3f()).lengthSquared() == 0 && !sleeping.keys("AllBody"),
            "a sleeper lies where the bed lays it, neither turned nor shifted");
        // Gathering is one gesture turned three ways: crouched to the ground, ahead, and up into the crown.
        var low = clips.get("gathering_low");
        var level = clips.get("gathering_level");
        var high = clips.get("gathering_high");
        helper.assertTrue(low.position(0, new Vector3f()).y < -4 && low.keys("LeftLeg")
            && low.rotation("UpBody", 0, new Vector3f()).x > 20, "gathering low crouches and bends over");
        helper.assertTrue(!level.keys("LeftLeg") && !high.keys("LeftLeg"), "gathering ahead and up stands");
        float lowArm = low.rotation("RightArm", 0, new Vector3f()).x;
        float levelArm = level.rotation("RightArm", 0, new Vector3f()).x;
        float highArm = high.rotation("RightArm", 0, new Vector3f()).x;
        helper.assertTrue(highArm < -140 && levelArm < lowArm && highArm < levelArm,
            "the reaching arm rises with the way it reaches, " + lowArm + " " + levelArm + " " + highArm);
        helper.assertTrue(low.length() == level.length() && level.length() == high.length(),
            "every way keeps the gesture's timing");
        helper.succeed();
    }

    private static String fmt(double time) {
        String text = String.format(java.util.Locale.ROOT, "%.4f", time).replaceAll("0+$", "");
        return text.endsWith(".") ? text + "0" : text;
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void residentUpdatesAndClearsMotion(GameTestHelper helper) {
        var resident = PersonBody.RESIDENT.get().create(helper.getLevel());
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.NONE, "new resident");
        resident.setDoing(Doing.open(ResourceLocation.parse("folkways_vanilla:chopping_food")));
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.CHOPPING, "setDoing publishes motion");
        resident.setDoing(Doing.open(Doings.WALKING));
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.NONE, "walking resets work motion");
        resident.presentCastLine(Optional.of(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)));
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.FISHING, "cast line publishes motion");
        resident.clearHandPresentation();
        resident.clearDoing();
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.NONE, "cleared task and cast");
        // Serving holds out the dish the work names, not the bowl it is taken out with.
        resident.presentHeldItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOWL));
        resident.setDoing(Doing.open(ResourceLocation.parse("folkways_vanilla:serving_food"))
            .about(Optional.of(net.minecraft.world.item.Items.MUSHROOM_STEW.getDescriptionId())));
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.SERVING, "serving publishes motion");
        helper.assertTrue(resident.getMainHandItem().is(net.minecraft.world.item.Items.MUSHROOM_STEW),
            "serving shows the served dish in hand, " + resident.getMainHandItem());
        resident.clearHandPresentation();
        resident.clearDoing();
        resident.workGesture(WorkGesture.GATHER);
        resident.presentReach(Optional.of(resident.blockPosition().above(3)));
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.GATHERING, "gathering publishes motion");
        helper.assertValueEqual(resident.workClip(), "gathering_high", "fruit overhead is reached up for");
        resident.presentReach(Optional.of(resident.blockPosition()));
        helper.assertValueEqual(resident.workClip(), "gathering_low", "a bush at the feet is stooped to");
        resident.clearHandPresentation();
        resident.clearDoing();
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.NONE, "gathering clears with the work");
        resident.leisureMotion("petting");
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.PETTING, "leisure publishes motion");
        resident.leisureMotion("");
        helper.assertValueEqual(resident.workMotion(), ResidentMotion.NONE, "leisure resets");
        helper.succeed();
    }
}
