/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.model.MutationResult;
import combatant.client.config.subsystem.InventoryConfig;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.clickgui.layout.screen.settings.subsystem.InventorySettingsContributor;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapPolicy;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class InventoryConfigRevampTest {
    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void settingsDefinitionsAreCachedOrderedAndPolicyAware() {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            InventoryConfig config = InventoryConfig.get();
            Map<String, Object> original = snapshot(config);
            try {
                InventorySettingsContributor contributor = new InventorySettingsContributor();
                List<combatant.client.config.SettingDef> defs = contributor.settingDefs();
                assertSame(config.getSettingDefs(), defs, "definitions must be cached so visibility rules are added once");
                assertEquals(List.of(
                        "inventorySwapPolicy",
                        "inventorySwapScope",
                        "inventorySwapPreferHotbar",
                        "inventorySwapRestore",
                        "inventorySwapVisibility",
                        "inventorySwapLegitWaitTicks",
                        "inventorySwapStrictInventoryWaitTicks",
                        "inventorySwapStrictMovementLockTicks",
                        "multitask",
                        "inventorySwapQueueMaxPending",
                        "inventorySwapQueueMinTicks",
                        "inventorySwapQueueMaxTicks",
                        "inventorySwapActionTimeoutTicks"
                ), defs.stream().map(combatant.client.config.SettingDef::id).toList());

                // NONE skips the movement lock, so lock/multitask and staged delays are not meaningful.
                config.setInventorySwapPolicy(InventorySwapPolicy.NONE);
                assertFalse(visible(config, "inventorySwapLegitWaitTicks"));
                assertFalse(visible(config, "inventorySwapStrictInventoryWaitTicks"));
                assertFalse(visible(config, "inventorySwapStrictMovementLockTicks"));
                assertFalse(visible(config, "multitask"));

                config.setInventorySwapPolicy(InventorySwapPolicy.VULCAN);
                assertFalse(visible(config, "inventorySwapLegitWaitTicks"));
                assertFalse(visible(config, "inventorySwapStrictInventoryWaitTicks"));
                assertTrue(visible(config, "inventorySwapStrictMovementLockTicks"));
                assertTrue(visible(config, "multitask"));

                config.setInventorySwapPolicy(InventorySwapPolicy.LEGIT);
                assertTrue(visible(config, "inventorySwapLegitWaitTicks"));
                assertFalse(visible(config, "inventorySwapStrictInventoryWaitTicks"));
                assertTrue(visible(config, "inventorySwapStrictMovementLockTicks"));

                config.setInventorySwapPolicy(InventorySwapPolicy.GRIM_STRICT);
                assertFalse(visible(config, "inventorySwapLegitWaitTicks"));
                assertTrue(visible(config, "inventorySwapStrictInventoryWaitTicks"));
                assertTrue(visible(config, "inventorySwapStrictMovementLockTicks"));
            } finally {
                restore(config, original);
            }
        }
    }

    @Test
    void scopeRestoreAndQueueDependenciesDriveVisibility() {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            InventoryConfig config = InventoryConfig.get();
            Map<String, Object> original = snapshot(config);
            try {
                config.setInventorySwapScope(InventorySearchScope.FULL);
                config.setInventorySwapRestore(true);
                config.setInventorySwapVisibility(InventorySwapVisibility.SILENT);
                config.setInventorySwapQueueMaxPending(4);
                assertTrue(visible(config, "inventorySwapPreferHotbar"));
                assertTrue(visible(config, "inventorySwapVisibility"));
                assertTrue(visible(config, "inventorySwapQueueMinTicks"));
                assertTrue(visible(config, "inventorySwapQueueMaxTicks"));
                assertTrue(visible(config, "inventorySwapActionTimeoutTicks"));

                config.setInventorySwapScope(InventorySearchScope.HOTBAR);
                assertFalse(visible(config, "inventorySwapPreferHotbar"));
                assertTrue(visible(config, "inventorySwapVisibility"));

                config.setInventorySwapScope(InventorySearchScope.INVENTORY);
                assertFalse(visible(config, "inventorySwapPreferHotbar"));
                assertFalse(visible(config, "inventorySwapVisibility"));
                config.setInventorySwapScope(InventorySearchScope.FULL);
                assertTrue(visible(config, "inventorySwapVisibility"));

                config.setInventorySwapRestore(false);
                assertFalse(visible(config, "inventorySwapVisibility"));
                config.setInventorySwapRestore(true);
                assertTrue(visible(config, "inventorySwapVisibility"));

                config.setInventorySwapQueueMaxPending(0);
                assertFalse(visible(config, "inventorySwapQueueMinTicks"));
                assertFalse(visible(config, "inventorySwapQueueMaxTicks"));
                assertFalse(visible(config, "inventorySwapActionTimeoutTicks"));
            } finally {
                restore(config, original);
            }
        }
    }

    @Test
    void legacyConfigLoadsAndSelfCorrectsContradictoryValues() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            InventoryConfig config = InventoryConfig.get();
            Map<String, Object> original = snapshot(config);
            try {
                Path file = ConfigPaths.subsystemFile("inventory", ".json");
                Files.createDirectories(file.getParent());
                Files.writeString(file, """
                        {
                          "inventorySwapPolicy": "grim_strict",
                          "inventorySwapScope": "inventory",
                          "inventorySwapVisibility": "normal",
                          "inventorySwapRestore": false,
                          "inventorySwapPreferHotbar": false,
                          "inventorySwapLegitWaitTicks": 0,
                          "inventorySwapStrictInventoryWaitTicks": 99,
                          "inventorySwapStrictMovementLockTicks": 0,
                          "inventorySwapQueueMinTicks": 9,
                          "inventorySwapQueueMaxTicks": 2,
                          "multitask": true
                        }
                        """);
                ConfigSerializer.load(config);
                config.applyInventorySwapSettings();

                assertEquals(InventorySwapPolicy.GRIM_STRICT, config.getInventorySwapPolicy());
                assertEquals(InventorySearchScope.INVENTORY, config.getInventorySwapScope());
                assertEquals(InventorySwapVisibility.NORMAL, config.getInventorySwapVisibility());
                assertFalse(config.isInventorySwapRestore());
                assertFalse(config.isInventorySwapPreferHotbar());
                assertEquals(1, config.getInventorySwapLegitWaitTicks());
                assertEquals(10, config.getInventorySwapStrictInventoryWaitTicks());
                assertEquals(1, config.getInventorySwapStrictMovementLockTicks());
                assertEquals(2, config.getInventorySwapQueueMinTicks(), "min must clamp to max");
                assertEquals(2, config.getInventorySwapQueueMaxTicks());
                assertTrue(config.isMultitask());

                String state = InventorySwap.INSTANCE.diagnosticState();
                assertTrue(state.contains("policy=GRIM_STRICT"), state);
                assertTrue(state.contains("scope=INVENTORY"), state);
                assertTrue(state.contains("visibility=NORMAL"), state);
                assertTrue(state.contains("restoreDefault=false"), state);
                assertTrue(state.contains("preferHotbar=false"), state);
                assertTrue(state.contains("legitWaitTicks=1"), state);
                assertTrue(state.contains("strictInventoryWaitTicks=10"), state);
                assertTrue(state.contains("strictMovementLockTicks=1"), state);
                assertTrue(state.contains("queueRange=2-2"), state);
                assertTrue(state.contains("multitask=true"), state);

                // Saving writes the self-corrected values back under the original persisted keys.
                ConfigSerializer.save(config);
                JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                assertEquals(2, saved.get("inventorySwapQueueMinTicks").getAsInt());
                assertEquals("grim_strict", saved.get("inventorySwapPolicy").getAsString());
                assertTrue(saved.has("inventorySwapQueueMaxPending"));
                assertTrue(saved.has("inventorySwapActionTimeoutTicks"));
            } finally {
                restore(config, original);
            }
        }
    }

    @Test
    void settersAndRawValueEditsNormalizeQueueRangeAndPersistNewControls() {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            InventoryConfig config = InventoryConfig.get();
            Map<String, Object> original = snapshot(config);
            try {
                config.setInventorySwapQueueMaxTicks(3);
                config.setInventorySwapQueueMinTicks(8);
                assertEquals(3, config.getInventorySwapQueueMinTicks());
                assertEquals(3, config.getInventorySwapQueueMaxTicks());
                assertEquals(3, InventorySwap.INSTANCE.queuedMinTicks());
                assertEquals(3, InventorySwap.INSTANCE.queuedMaxTicks());

                config.setInventorySwapQueueMinTicks(1);
                config.setInventorySwapQueueMaxTicks(6);
                assertEquals(1, config.getInventorySwapQueueMinTicks());
                assertEquals(6, config.getInventorySwapQueueMaxTicks());

                // UI widgets mutate the ConfigValue directly and then call parent.saveConfig().
                MutationResult minResult = config.inventorySwapQueueMinTicksValue().set(9);
                assertTrue(minResult.isApplied());
                MutationResult maxResult = config.inventorySwapQueueMaxTicksValue().set(4);
                assertTrue(maxResult.isApplied());
                config.saveConfig();
                assertEquals(4, config.getInventorySwapQueueMinTicks());
                assertEquals(4, config.getInventorySwapQueueMaxTicks());

                config.setInventorySwapQueueMaxPending(5);
                config.setInventorySwapActionTimeoutTicks(45);
                config.setInventorySwapLegitWaitTicks(7);
                config.setInventorySwapStrictInventoryWaitTicks(8);
                config.setInventorySwapStrictMovementLockTicks(9);
                assertEquals(5, InventorySwap.INSTANCE.maxQueuedActions());
                assertEquals(45, InventorySwap.INSTANCE.actionTimeoutTicks());
                config.setInventorySwapPolicy(InventorySwapPolicy.LEGIT);
                assertTrue(InventorySwap.INSTANCE.diagnosticState().contains("legitWaitTicks=7"));

                Path file = ConfigPaths.subsystemFile("inventory", ".json");
                ConfigSerializer.save(config);

                // Clear the live values without saving, then reload and verify persisted names round-trip.
                config.inventorySwapQueueMaxPendingValue().set(0);
                config.inventorySwapActionTimeoutTicksValue().set(10);
                config.inventorySwapQueueMinTicksValue().set(0);
                config.inventorySwapQueueMaxTicksValue().set(0);
                config.inventorySwapPolicyValue().set(InventorySwapPolicy.NONE);
                ConfigSerializer.load(config);
                config.applyInventorySwapSettings();
                assertEquals(5, config.getInventorySwapQueueMaxPending());
                assertEquals(45, config.getInventorySwapActionTimeoutTicks());
                assertEquals(4, config.getInventorySwapQueueMinTicks());
                assertEquals(4, config.getInventorySwapQueueMaxTicks());
                assertEquals(InventorySwapPolicy.LEGIT, config.getInventorySwapPolicy());
                assertEquals(5, InventorySwap.INSTANCE.maxQueuedActions());
                assertEquals(45, InventorySwap.INSTANCE.actionTimeoutTicks());
                assertTrue(Files.isRegularFile(file));

                // Out of range writes clamp into configured bounds deterministically.
                config.setInventorySwapQueueMaxPending(99);
                config.setInventorySwapActionTimeoutTicks(1);
                config.setInventorySwapQueueMinTicks(99);
                config.setInventorySwapQueueMaxTicks(1);
                assertEquals(16, config.getInventorySwapQueueMaxPending());
                assertEquals(10, config.getInventorySwapActionTimeoutTicks());
                assertEquals(1, config.getInventorySwapQueueMinTicks());
                assertEquals(1, config.getInventorySwapQueueMaxTicks());
            } finally {
                restore(config, original);
            }
        }
    }

    private static boolean visible(InventoryConfig config, String id) {
        for (combatant.client.config.SettingDef def : config.getSettingDefs()) {
            if (def.id().equals(id)) return def.value().isVisible();
        }
        throw new AssertionError("Missing setting: " + id);
    }

    private static Map<String, Object> snapshot(InventoryConfig config) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (combatant.client.config.SettingDef def : config.getSettingDefs()) {
            if (def.value() != null) out.put(def.id(), def.value().get());
        }
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restore(InventoryConfig config, Map<String, Object> originals) {
        for (combatant.client.config.SettingDef def : config.getSettingDefs()) {
            ConfigValue value = def.value();
            if (value == null || !originals.containsKey(def.id())) continue;
            value.set(originals.get(def.id()));
        }
        config.applyInventorySwapSettings();
    }
}
