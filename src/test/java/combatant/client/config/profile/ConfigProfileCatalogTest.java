/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigObject;
import combatant.client.config.ConfigProfileAppliedOwner;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfigProfileCatalogTest {
    private static final String OWNER_ID = "hud.test:profile_owner";

    private static final class TestOwner implements ConfigObject, ConfigProfileAppliedOwner {
        private final BooleanValue flag = new BooleanValue("flag", false);
        private boolean applied;
        private boolean lastAllowSave;

        @Override
        public List<ConfigValue<?>> getConfigValues() {
            return List.of(flag);
        }

        @Override
        public void afterProfileApplied(boolean allowSave) {
            applied = true;
            lastAllowSave = allowSave;
        }
    }

    @Test
    void catalogSourceCapturesAppliesAndResolvesOwnerUntilUnregistered() {
        TestOwner owner = new TestOwner();
        ConfigProfileSource source = new ConfigProfileSource() {
            @Override
            public List<Owner> owners(ConfigProfileType type) {
                return type == ConfigProfileType.HUD
                        ? List.of(new Owner(OWNER_ID, "Test Owner", owner))
                        : List.of();
            }

            @Override
            public ConfigObject resolveOwner(String ownerId) {
                return OWNER_ID.equals(ownerId) ? owner : null;
            }
        };

        ConfigProfileCatalogs.register(source);
        try {
            List<ConfigProfileEntry> entries = new ConfigProfileCollector().collectEntries(ConfigProfileType.HUD);
            ConfigProfileEntry entry = entries.stream()
                    .filter(candidate -> OWNER_ID.equals(candidate.ownerId()))
                    .findFirst()
                    .orElseThrow();
            assertEquals("Test Owner", entry.displayName());
            assertEquals(false, entry.values().get("flag"));

            ConfigProfileSnapshot snapshot = new ConfigProfileSnapshot(new ConfigProfileMeta(
                    "hud-test", "HUD Test", ConfigProfileType.HUD, "tester", 1L, 1L, 1),
                    List.of(new ConfigProfileEntry(OWNER_ID, "Test Owner", java.util.Map.of("flag", true))));

            ConfigProfileApplier.Inspection inspection = new ConfigProfileApplier().inspect(snapshot);
            assertEquals(1, inspection.knownOwners());
            assertEquals(0, inspection.unknownOwners());

            ConfigProfileApplier.ApplyResult result = new ConfigProfileApplier().apply(snapshot);
            assertEquals(1, result.appliedOwners());
            assertEquals(0, result.missingOwners());
            assertEquals(0, result.rejectedValues());
            assertTrue(owner.flag.get());
            assertTrue(owner.applied);
            assertTrue(owner.lastAllowSave);
        } finally {
            assertTrue(ConfigProfileCatalogs.unregister(source));
        }

        ConfigProfileApplier.Inspection afterUnregister = new ConfigProfileApplier().inspect(new ConfigProfileSnapshot(
                new ConfigProfileMeta("hud-test", "HUD Test", ConfigProfileType.HUD, "tester", 1L, 1L, 1),
                List.of(new ConfigProfileEntry(OWNER_ID, "Test Owner", java.util.Map.of("flag", false)))));
        assertEquals(0, afterUnregister.knownOwners());
        assertEquals(1, afterUnregister.unknownOwners());
        assertFalse(ConfigProfileCatalogs.unregister(source));
    }
}
