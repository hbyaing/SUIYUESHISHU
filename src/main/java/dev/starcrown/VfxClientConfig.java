package dev.starcrown;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/** Client rendering budgets only; no server damage, timing or radius changes. */
public final class VfxClientConfig {
    private static final ForgeConfigSpec.Builder BUILDER=new ForgeConfigSpec.Builder();
    public enum HuangwuMode { LITE, LEGACY, BASIC, OFF }
    public static final ForgeConfigSpec.EnumValue<HuangwuMode> HUANGWU_MODE=BUILDER
        .comment("LITE = 12-sample procedural fog (default); LEGACY = original layered volume; BASIC = vanilla geometry; OFF = no Huangwu visuals. Reload resources (F3+T) after changing mode.")
        .defineEnum("huangwuMode",HuangwuMode.LITE);
    public static final ForgeConfigSpec.IntValue HUANGWU_MAX_PIXELS=BUILDER
        .comment("Maximum integration pixels for LITE, shared reusable target. Limits close-up and high-resolution GPU cost; does not limit game FPS.")
        .defineInRange("huangwuLiteMaxPixels",360000,57600,8294400);
    public static final ForgeConfigSpec.DoubleValue HUANGWU_RESOLUTION=BUILDER
        .comment("Huangwu integration width/height relative to the window. 0.5 = balanced, 0.33 = low GPU, 1.0 = native (LITE also respects its pixel cap). Skill logic is unchanged.")
        .defineInRange("huangwuVolumeResolution",0.5,0.25,1.0);
    public static final ForgeConfigSpec.BooleanValue EXCALIBUR_RELEASE_CAMERA=BUILDER
        .comment("Use the vanilla rear third-person perspective during your Excalibur chant and release.")
        .define("excaliburReleaseCamera",false);
    public static final ForgeConfigSpec.DoubleValue EXCALIBUR_IMPACT_SHAKE=BUILDER
        .comment("Camera shake from nearby Excalibur block impacts. Set to 0 to disable.")
        .defineInRange("excaliburImpactShake",1.0,0.0,1.0);
    public static final ForgeConfigSpec.DoubleValue EXCALIBUR_LIGHT=BUILDER
        .comment("Local night sky and reflected light during Excalibur. Set to 0 to keep the regular environment.")
        .defineInRange("excaliburLight",1.0,0.0,1.0);
    public static final ForgeConfigSpec.DoubleValue EA_RELEASE_SHAKE=BUILDER
        .comment("Shake on Ea release, sustained pressure and terminal detonation. Set to 0 to disable.")
        .defineInRange("eaReleaseShake",1.0,0.0,1.0);
    public static final ForgeConfigSpec.DoubleValue EA_ATMOSPHERE=BUILDER
        .comment("Local eclipse and sky vortex during the Key and Ea chant. 0 restores the normal sky.")
        .defineInRange("eaAtmosphere",1.0,0.0,1.0);
    public static final ForgeConfigSpec.DoubleValue EA_THUNDER_VOLUME=BUILDER
        .comment("Ea lightning thunder gain before chant ducking. 0 mutes thunder only.")
        .defineInRange("eaThunderVolume",.65,0.0,1.0);
    public enum TooltipSkin { AUTO, FRAME, HOST }
    public static final ForgeConfigSpec.EnumValue<TooltipSkin> ETERNAL_RETURN_TOOLTIP = BUILDER
        .comment("Eternal Return tooltip only: AUTO respects custom colors and Legendary Tooltips; FRAME prefers the gold skin on the Forge pipeline; HOST keeps the pack's renderer entirely. None replace tooltip text.")
        .defineEnum("eternalReturnTooltipSkin", TooltipSkin.AUTO);
    private static final ForgeConfigSpec SPEC=BUILDER.build();
    public static void register(){ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,SPEC,"starcrowndoll-client.toml");}
}
