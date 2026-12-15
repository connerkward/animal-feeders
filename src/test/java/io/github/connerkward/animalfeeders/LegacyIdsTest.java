package io.github.connerkward.animalfeeders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class LegacyIdsTest {
    @Test
    void everyWoodHasAnAlias() {
        Map<String, String> m = LegacyIds.blocksAndItems();
        assertEquals(11, m.size());
        assertEquals("oak_feeder", m.get("animal_trough"));
        assertEquals("dark_oak_feeder", m.get("dark_oak_animal_feeder"));
        assertEquals("warped_feeder", m.get("warped_animal_feeder"));
    }

    @Test
    void aliasTargetsAreRegisteredWoods() throws Exception {
        // No Minecraft bootstrap in unit tests: check against the shipped blockstates and the Registry source.
        String src = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/github/connerkward/animalfeeders/Registry.java"));
        for (String id : LegacyIds.blocksAndItems().values()) {
            assertTrue(src.contains("Wood(\"" + id + "\""), id);
            assertTrue(java.nio.file.Files.exists(java.nio.file.Path.of(
                    "src/main/resources/assets/tradewind_animal_feeders/blockstates/" + id + ".json")), id);
        }
    }
}
