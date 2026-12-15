package io.github.connerkward.animalfeeders;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Global settings (TOML: config/tradewind_animal_feeders-common.toml).
 */
public final class FeederConfig {
    private FeederConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue FEEDING_RADIUS;
    public static final ModConfigSpec.IntValue CHECK_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue MAX_ANIMALS_PER_CYCLE;
    public static final ModConfigSpec.BooleanValue ENABLE_BREEDING;
    public static final ModConfigSpec.BooleanValue ALLOW_HOPPER_INPUT;
    public static final ModConfigSpec.BooleanValue ALLOW_HOPPER_EXTRACTION;
    public static final ModConfigSpec.BooleanValue REQUIRE_LINE_OF_SIGHT;
    public static final ModConfigSpec.BooleanValue SHOW_PARTICLES;
    public static final ModConfigSpec.BooleanValue PLAY_SOUNDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        FEEDING_RADIUS = b.comment("Default reach of a feeder in blocks (a cube around the feeder). Per-feeder custom range overrides it.")
                .defineInRange("feedingRadius", 6.0, 1.0, 32.0);
        CHECK_INTERVAL_TICKS = b.comment("Ticks between two feeding passes of one feeder.")
                .defineInRange("checkIntervalTicks", 40, 20, 1200);
        MAX_ANIMALS_PER_CYCLE = b.comment("Animals one feeder may feed per pass (a breeding pair counts as 2).")
                .defineInRange("maximumAnimalsPerCycle", 2, 1, 16);
        ENABLE_BREEDING = b.comment("Master switch for adult breeding from feeders.").define("enableBreeding", true);
        ALLOW_HOPPER_INPUT = b.comment("Hoppers and pipes may insert food.").define("allowHopperInput", true);
        ALLOW_HOPPER_EXTRACTION = b.comment("Hoppers and pipes may pull food out.").define("allowHopperExtraction", false);
        REQUIRE_LINE_OF_SIGHT = b.comment("Only animals the feeder can 'see' (no solid block in between) are called.")
                .define("requireLineOfSight", false);
        SHOW_PARTICLES = b.define("showParticles", true);
        PLAY_SOUNDS = b.define("playSounds", true);
        SPEC = b.build();
    }

    public static int radius() {
        return (int) Math.round(FEEDING_RADIUS.get());
    }
}
