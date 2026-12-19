package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.base.ConfigBuilder;
import java.util.function.Supplier;

public abstract class TalkSettings {
    static final ConfigBuilder BUILDER = new ConfigBuilder();

    static final Supplier<Boolean> RESIDENT_TALK = BUILDER
        .translation("folkways.talk.settings.resident_talk")
        .comment("Show resident conversations as speech bubbles.")
        .define("residentTalk", true);
    static final Supplier<Boolean> AI = BUILDER
        .translation("folkways.talk.settings.ai")
        .comment("Automatically sends visible speakers' state to the jpi-mini profile chosen for resident talk.")
        .define("generateWithAi", false);
    static final Supplier<Integer> CONCURRENT = BUILDER
        .translation("folkways.talk.settings.concurrent").defineInRange("maxConcurrentRequests", 3, 1, 8);
    static final Supplier<Integer> DAILY_CAP = BUILDER
        .translation("folkways.talk.settings.daily_cap").defineInRange("dailyRequestCap", 200, 0, 100000);
    static final Supplier<Boolean> FALLBACK = BUILDER
        .comment("Show templates when AI generation does not return a usable result.")
        .define("fallbackToTemplates", true);
    static final Supplier<Integer> WAIT = BUILDER
        .comment("Maximum real seconds to wait for AI generation.")
        .defineInRange("generationWaitSeconds", 8, 1, 30);

    static {
        BUILDER.finish();
    }

    TalkSettings() {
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
