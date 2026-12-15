package io.github.connerkward.animalfeeders;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registry ids used by the pre-release builds of this mod (namespace {@code animalfeederplus}). Registered as
 * aliases so worlds saved with the old ids load with the new ones. Plain strings only (no Minecraft classes),
 * so it can be unit tested.
 */
public final class LegacyIds {
    private LegacyIds() {}

    public static final String OLD_NAMESPACE = "animalfeederplus";

    private static final String[] WOODS = {"spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
            "bamboo", "crimson", "warped"};

    /** Old path -> new path for blocks and items (same paths for both). */
    public static Map<String, String> blocksAndItems() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("animal_trough", "oak_feeder");
        for (String w : WOODS) m.put(w + "_animal_feeder", w + "_feeder");
        return m;
    }

    public static final String OLD_BLOCK_ENTITY = "trough";
    public static final String NEW_BLOCK_ENTITY = "feeder";
    public static final String OLD_MENU = "animal_trough";
    public static final String NEW_MENU = "feeder";
}
