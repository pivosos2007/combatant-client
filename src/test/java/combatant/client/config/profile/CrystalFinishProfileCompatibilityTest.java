/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigObject;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.ModuleConfigView;
import combatant.client.config.ConfigTestSupport;
import combatant.client.features.module.modules.visuals.TargetESP;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CrystalFinishProfileCompatibilityTest {
    private static final String OWNER_ID = "hud.test:targetesp_crystal_finish";

    @TempDir
    Path directory;

    @Test
    void incompatibleSavedFinishIsRejectedWhileLegacyAliasResolvesAgainstCurrentEnum() throws Exception {
        ClientRuntime.markActive("CrystalFinishProfileCompatibilityTest setup");
        FailureIsolation.clearSession();
        TargetESP target = null;
        ConfigProfileSource source = null;
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            target = new TargetESP();
            TargetESP owner = target;
            source = new ConfigProfileSource() {
                @Override
                public List<Owner> owners(ConfigProfileType type) {
                    return type == ConfigProfileType.HUD
                            ? List.of(new Owner(OWNER_ID, "TargetESP", ModuleConfigView.of(owner)))
                            : List.of();
                }

                @Override
                public ConfigObject resolveOwner(String ownerId) {
                    return OWNER_ID.equals(ownerId) ? ModuleConfigView.of(owner) : null;
                }
            };
            ConfigProfileCatalogs.register(source);
            assertEquals("FRESNEL", target.getConfigValue("targetEspCrystalFinish").get().toString());
            ConfigProfileMeta meta = new ConfigProfileMeta("crystal-finish", "Crystal Finish",
                    ConfigProfileType.HUD, "tester", 1L, 1L, ConfigProfileBinaryCodec.VERSION);

            ConfigProfileSnapshot incompatible = new ConfigProfileSnapshot(meta, List.of(new ConfigProfileEntry(
                    OWNER_ID, "TargetESP", Map.of(
                    "targetEspCrystalFinish", "LEGACY_GLASS",
                    "targetEspMode", "crystals"))));
            ConfigProfileApplier.Inspection inspection = ConfigProfileService.INSTANCE.inspect(incompatible);
            assertEquals(1, inspection.knownOwners());
            assertEquals(0, inspection.unknownOwners());
            assertEquals(2, inspection.knownValues());
            assertEquals(0, inspection.unknownValues());

            ConfigProfileApplier.ApplyResult rejected = ConfigProfileService.INSTANCE.applySnapshot(incompatible);
            assertEquals(1, rejected.appliedOwners());
            assertEquals(0, rejected.missingOwners());
            assertEquals(0, rejected.missingValues());
            assertEquals(1, rejected.rejectedValues());
            assertEquals(0, rejected.preservedIntentValues());
            assertEquals("FRESNEL", target.getConfigValue("targetEspCrystalFinish").get().toString());
            assertEquals("crystals", target.getConfigValue("targetEspMode").get());
            Path modulesRoot = directory.resolve("combatant").resolve("modules");
            assertFalse(Files.exists(modulesRoot),
                    "rejected profile values must not schedule a module rewrite");

            ConfigProfileSnapshot legacyAlias = new ConfigProfileSnapshot(meta.withUpdatedAt(2L),
                    List.of(new ConfigProfileEntry(OWNER_ID, "TargetESP",
                            Map.of("targetEspCrystalFinish", "FACETED"))));
            ConfigProfileApplier.ApplyResult aliasAccepted = ConfigProfileService.INSTANCE.applySnapshot(legacyAlias);
            assertEquals(1, aliasAccepted.appliedOwners());
            assertEquals(0, aliasAccepted.rejectedValues());
            assertEquals(0, aliasAccepted.preservedIntentValues());
            assertEquals("FRESNEL", target.getConfigValue("targetEspCrystalFinish").get().toString());

            ConfigProfileSnapshot emissive = new ConfigProfileSnapshot(meta.withUpdatedAt(3L),
                    List.of(new ConfigProfileEntry(OWNER_ID, "TargetESP",
                            Map.of("targetEspCrystalFinish", "EMISSIVE"))));
            ConfigProfileApplier.ApplyResult accepted = ConfigProfileService.INSTANCE.applySnapshot(emissive);
            assertEquals(1, accepted.appliedOwners());
            assertEquals(0, accepted.rejectedValues());
            assertEquals(0, accepted.preservedIntentValues());
            assertEquals("EMISSIVE", target.getConfigValue("targetEspCrystalFinish").get().toString());
            ConfigSerializer.flushPending();
            Path saved = modulesRoot.resolve("visuals").resolve("targetesp.json");
            assertTrue(Files.isRegularFile(saved));
            assertTrue(Files.readString(saved).contains("\"targetEspCrystalFinish\": \"emissive\""));

            ConfigProfileSnapshot legacyFaceted = new ConfigProfileSnapshot(meta.withUpdatedAt(4L),
                    List.of(new ConfigProfileEntry(OWNER_ID, "TargetESP",
                            Map.of("targetEspCrystalFinish", "faceted", "targetEspCrystalCount", 5))));
            ConfigProfileApplier.ApplyResult migrated = ConfigProfileService.INSTANCE.applySnapshot(legacyFaceted);
            assertEquals(1, migrated.appliedOwners());
            assertEquals(0, migrated.rejectedValues());
            assertEquals(0, migrated.preservedIntentValues());
            assertEquals("FRESNEL", target.getConfigValue("targetEspCrystalFinish").get().toString());
            assertEquals(5, target.getConfigValue("targetEspCrystalCount").get());
            ConfigSerializer.flushPending();
            assertTrue(Files.readString(saved).contains("\"targetEspCrystalFinish\": \"fresnel\""));
            assertTrue(Files.readString(saved).contains("\"targetEspCrystalCount\": 5"));
        } finally {
            if (source != null) ConfigProfileCatalogs.unregister(source);
            if (target != null) {
                target.toggleBind().detach();
                ErrorHandler.unregister(target);
            }
            FailureIsolation.clearSession();
            ClientRuntime.markActive("CrystalFinishProfileCompatibilityTest cleanup");
        }
    }
}
