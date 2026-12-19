package io.github.izakyl.folkways.talk;

import net.minecraftforge.common.ForgeConfigSpec;

public final class TalkConfig extends TalkSettings {
    public static final ForgeConfigSpec.BooleanValue RESIDENT_TALK = (ForgeConfigSpec.BooleanValue) TalkSettings.RESIDENT_TALK;
    public static final ForgeConfigSpec.BooleanValue AI = (ForgeConfigSpec.BooleanValue) TalkSettings.AI;
    public static final ForgeConfigSpec.IntValue CONCURRENT = (ForgeConfigSpec.IntValue) TalkSettings.CONCURRENT;
    public static final ForgeConfigSpec.IntValue DAILY_CAP = (ForgeConfigSpec.IntValue) TalkSettings.DAILY_CAP;
    public static final ForgeConfigSpec.BooleanValue FALLBACK = (ForgeConfigSpec.BooleanValue) TalkSettings.FALLBACK;
    public static final ForgeConfigSpec.IntValue WAIT = (ForgeConfigSpec.IntValue) TalkSettings.WAIT;
    public static final ForgeConfigSpec SPEC = BUILDER.spec();

    private TalkConfig() {
    }
}
