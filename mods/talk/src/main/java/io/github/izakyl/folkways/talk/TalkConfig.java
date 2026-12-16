package io.github.izakyl.folkways.talk;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class TalkConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue RESIDENT_TALK = BUILDER
        .translation("folkways.talk.settings.resident_talk")
        .comment("Show resident conversations as speech bubbles.")
        .define("residentTalk", true);
    private static final ModConfigSpec.BooleanValue AI = BUILDER
        .translation("folkways.talk.settings.ai")
        .comment("Automatically sends visible speakers' state to the jpi-mini profile chosen for resident talk.")
        .define("generateWithAi", false);
    private static final ModConfigSpec.IntValue CONCURRENT = BUILDER
        .translation("folkways.talk.settings.concurrent").defineInRange("maxConcurrentRequests", 3, 1, 8);
    private static final ModConfigSpec.IntValue DAILY_CAP = BUILDER
        .translation("folkways.talk.settings.daily_cap").defineInRange("dailyRequestCap", 200, 0, 100000);
    private static final ModConfigSpec.BooleanValue FALLBACK = BUILDER
        .comment("Show templates when AI generation does not return a usable result.")
        .define("fallbackToTemplates", true);
    private static final ModConfigSpec.IntValue WAIT = BUILDER
        .comment("Maximum real seconds to wait for AI generation.")
        .defineInRange("generationWaitSeconds", 8, 1, 30);
    public static final ModConfigSpec SPEC = BUILDER.build();

    private TalkConfig() {
    }

    public static boolean fallbackToTemplates() {
        return FALLBACK.get();
    }

    public static int generationWaitSeconds() {
        return WAIT.get();
    }

    public static boolean ai() {
        return AI.get();
    }

    public static int maxConcurrentRequests() {
        return CONCURRENT.get();
    }

    public static int dailyCap() {
        return DAILY_CAP.get();
    }

    public static boolean residentTalk() {
        return RESIDENT_TALK.get();
    }
}
