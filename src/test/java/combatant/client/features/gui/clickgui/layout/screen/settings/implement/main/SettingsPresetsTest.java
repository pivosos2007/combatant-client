/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SettingsPresetsTest {

    private enum Policy implements EnumValue.IdProvider {
        NONE("none"), GRIM_STRICT("grim_strict"), LEGIT("legit");

        private final String id;

        Policy(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private static final class FakeTarget implements SettingsPresets.ScopeTarget {
        final Map<String, ConfigValue<?>> values = new HashMap<>();
        int saves;

        FakeTarget put(String id, ConfigValue<?> value) {
            values.put(id, value);
            return this;
        }

        @Override
        public ConfigValue<?> value(String settingId) {
            return values.get(settingId);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class FakeResolver implements SettingsPresets.ScopeResolver {
        final Map<SettingsPresets.Scope, FakeTarget> targets = new EnumMap<>(SettingsPresets.Scope.class);
        final List<SettingsPresets.Scope> requested = new ArrayList<>();

        FakeTarget target(SettingsPresets.Scope scope) {
            return targets.computeIfAbsent(scope, ignored -> new FakeTarget());
        }

        @Override
        public SettingsPresets.ScopeTarget resolve(SettingsPresets.Scope scope) {
            requested.add(scope);
            return targets.get(scope);
        }
    }

    private static FakeResolver inventoryAndSecurityTargets() {
        FakeResolver resolver = new FakeResolver();
        FakeTarget inventory = resolver.target(SettingsPresets.Scope.INVENTORY);
        inventory
                .put("inventorySwapPolicy", new EnumValue<>("inventorySwapPolicy", Policy.NONE, Policy.class))
                .put("inventorySwapScope", new ModeValue("inventorySwapScope", "inventory", "full", "inventory", "hotbar"))
                .put("inventorySwapVisibility", new ModeValue("inventorySwapVisibility", "normal", "normal", "silent"))
                .put("inventorySwapRestore", new BooleanValue("inventorySwapRestore", true))
                .put("inventorySwapPreferHotbar", new BooleanValue("inventorySwapPreferHotbar", true))
                .put("inventorySwapLegitWaitTicks", new NumberValue<>("inventorySwapLegitWaitTicks", 2, 0, 20))
                .put("inventorySwapStrictInventoryWaitTicks", new NumberValue<>("inventorySwapStrictInventoryWaitTicks", 1, 0, 20))
                .put("inventorySwapStrictMovementLockTicks", new NumberValue<>("inventorySwapStrictMovementLockTicks", 2, 0, 20))
                .put("inventorySwapQueueMinTicks", new NumberValue<>("inventorySwapQueueMinTicks", 1, 0, 20))
                .put("inventorySwapQueueMaxTicks", new NumberValue<>("inventorySwapQueueMaxTicks", 4, 0, 20))
                .put("multitask", new BooleanValue("multitask", false))
                .put("unrelated", new BooleanValue("unrelated", false));
        ((BooleanValue) inventory.values.get("multitask")).set(true);
        ((BooleanValue) inventory.values.get("unrelated")).set(true);

        FakeTarget security = resolver.target(SettingsPresets.Scope.SECURITY);
        security
                .put("backdoorProtection", new BooleanValue("backdoorProtection", true))
                .put("backdoorTranslationFilter", new BooleanValue("backdoorTranslationFilter", true))
                .put("backdoorKeybindFilter", new BooleanValue("backdoorKeybindFilter", true))
                .put("backdoorLocalHttpGuard", new BooleanValue("backdoorLocalHttpGuard", true))
                .put("backdoorPackCacheIsolation", new BooleanValue("backdoorPackCacheIsolation", true));
        ((BooleanValue) security.values.get("backdoorTranslationFilter")).set(false);
        ((BooleanValue) security.values.get("backdoorKeybindFilter")).set(false);
        return resolver;
    }

    @Test
    void registryExposesTheDocumentedPresetsAndScopes() {
        assertEquals(List.of("grim_safe", "legit", "visual"),
                SettingsPresets.ALL.stream().map(SettingsPresets.Preset::id).toList());
        assertSame(SettingsPresets.GRIM_SAFE, SettingsPresets.byId(" GRIM_SAFE "));
        assertSame(SettingsPresets.LEGIT, SettingsPresets.byId("legit"));
        assertSame(SettingsPresets.VISUAL, SettingsPresets.byId("visual"));
        assertNull(SettingsPresets.byId("missing"));
        for (SettingsPresets.Preset preset : SettingsPresets.ALL) {
            assertFalse(preset.titleKey().isBlank());
            assertFalse(preset.fallbackTitle().isBlank());
            assertFalse(preset.changes().isEmpty());
            var seen = new java.util.HashSet<String>();
            for (SettingsPresets.Change change : preset.changes()) {
                assertTrue(seen.add(change.scope() + ":" + change.settingId()), "duplicate change " + change);
            }
        }
        assertTrue(SettingsPresets.GRIM_SAFE.changes().stream()
                .allMatch(c -> c.scope() == SettingsPresets.Scope.INVENTORY || c.scope() == SettingsPresets.Scope.SECURITY));
        assertTrue(SettingsPresets.LEGIT.changes().stream()
                .allMatch(c -> c.scope() == SettingsPresets.Scope.INVENTORY || c.scope() == SettingsPresets.Scope.SECURITY));
        assertTrue(SettingsPresets.VISUAL.changes().stream()
                .allMatch(c -> c.scope() == SettingsPresets.Scope.VISUAL || c.scope() == SettingsPresets.Scope.FOOD));
    }

    @Test
    void grimSafeAppliesOnlyDocumentedScopeIsDeterministicAndIdempotent() {
        FakeResolver resolver = inventoryAndSecurityTargets();
        FakeTarget inventory = resolver.target(SettingsPresets.Scope.INVENTORY);
        FakeTarget security = resolver.target(SettingsPresets.Scope.SECURITY);

        SettingsPresets.ApplyResult first = SettingsPresets.apply(SettingsPresets.GRIM_SAFE, resolver);
        assertFalse(first.anyFailure(), first.failures().toString());
        assertEquals(11, first.changed());
        assertEquals(5, first.unchanged());
        assertEquals(0, first.skipped());
        assertTrue(first.changedAnything());
        assertEquals(1, inventory.saves);
        assertEquals(1, security.saves);
        assertEquals(2, resolver.requested.size());

        assertEquals(Policy.GRIM_STRICT, inventory.values.get("inventorySwapPolicy").get());
        assertEquals("full", inventory.values.get("inventorySwapScope").get());
        assertEquals("silent", inventory.values.get("inventorySwapVisibility").get());
        assertEquals(true, inventory.values.get("inventorySwapRestore").get());
        assertEquals(true, inventory.values.get("inventorySwapPreferHotbar").get());
        assertEquals(3, inventory.values.get("inventorySwapLegitWaitTicks").get());
        assertEquals(2, inventory.values.get("inventorySwapStrictInventoryWaitTicks").get());
        assertEquals(3, inventory.values.get("inventorySwapStrictMovementLockTicks").get());
        assertEquals(2, inventory.values.get("inventorySwapQueueMinTicks").get());
        assertEquals(6, inventory.values.get("inventorySwapQueueMaxTicks").get());
        assertEquals(false, inventory.values.get("multitask").get());
        assertEquals(true, inventory.values.get("unrelated").get(), "unrelated inventory setting must be preserved");
        for (String key : List.of("backdoorProtection", "backdoorTranslationFilter", "backdoorKeybindFilter",
                "backdoorLocalHttpGuard", "backdoorPackCacheIsolation")) {
            assertEquals(true, security.values.get(key).get());
        }

        SettingsPresets.ApplyResult second = SettingsPresets.apply(SettingsPresets.GRIM_SAFE, resolver);
        assertFalse(second.anyFailure(), second.failures().toString());
        assertEquals(0, second.changed());
        assertEquals(16, second.unchanged());
        assertEquals(1, inventory.saves, "unchanged re-apply must not save again");
        assertEquals(1, security.saves);
    }

    @Test
    void legitPresetUpdatesInventoryWithoutTouchingUnrelatedValues() {
        FakeResolver resolver = inventoryAndSecurityTargets();
        FakeTarget inventory = resolver.target(SettingsPresets.Scope.INVENTORY);
        SettingsPresets.ApplyResult result = SettingsPresets.apply(SettingsPresets.LEGIT, resolver);
        assertFalse(result.anyFailure(), result.failures().toString());
        assertEquals(Policy.LEGIT, inventory.values.get("inventorySwapPolicy").get());
        assertEquals("full", inventory.values.get("inventorySwapScope").get());
        assertEquals("normal", inventory.values.get("inventorySwapVisibility").get());
        assertEquals(4, inventory.values.get("inventorySwapLegitWaitTicks").get());
        assertEquals(4, inventory.values.get("inventorySwapQueueMinTicks").get());
        assertEquals(8, inventory.values.get("inventorySwapQueueMaxTicks").get());
        assertEquals(false, inventory.values.get("multitask").get());
        assertEquals(1, inventory.values.get("inventorySwapStrictInventoryWaitTicks").get(),
                "strict waits are outside the legit preset scope");
        assertEquals(true, inventory.values.get("unrelated").get());
        assertTrue(result.changed() > 0);
    }

    @Test
    void visualPresetOnlyTouchesVisualAndFoodDisplayValues() {
        FakeResolver resolver = new FakeResolver();
        FakeTarget visual = resolver.target(SettingsPresets.Scope.VISUAL);
        visual
                .put("boldText", new BooleanValue("boldText", false))
                .put("themeWave", new BooleanValue("themeWave", true))
                .put("combatantMainMenu", new BooleanValue("combatantMainMenu", true))
                .put("menuClockShowSeconds", new BooleanValue("menuClockShowSeconds", false))
                .put("modernSodiumGui", new BooleanValue("modernSodiumGui", true))
                .put("taaFxaa", new BooleanValue("taaFxaa", true))
                .put("taaSharpen", new BooleanValue("taaSharpen", true))
                .put("primaryTextFamily", new ModeValue("primaryTextFamily", "default", "default", "custom"));
        ((BooleanValue) visual.values.get("boldText")).set(true);
        ((BooleanValue) visual.values.get("themeWave")).set(false);
        ((ModeValue) visual.values.get("primaryTextFamily")).set("custom");

        FakeTarget food = resolver.target(SettingsPresets.Scope.FOOD);
        food
                .put("enabled", new BooleanValue("enabled", false))
                .put("showSaturationHudOverlay", new BooleanValue("showSaturationHudOverlay", false))
                .put("showFoodValuesHudOverlay", new BooleanValue("showFoodValuesHudOverlay", false))
                .put("showFoodExhaustionHudUnderlay", new BooleanValue("showFoodExhaustionHudUnderlay", false))
                .put("showFoodHealthHudOverlay", new BooleanValue("showFoodHealthHudOverlay", false))
                .put("showFoodValuesInTooltip", new BooleanValue("showFoodValuesInTooltip", false));

        SettingsPresets.ApplyResult result = SettingsPresets.apply(SettingsPresets.VISUAL, resolver);
        assertFalse(result.anyFailure(), result.failures().toString());
        assertEquals(Set.of(SettingsPresets.Scope.VISUAL, SettingsPresets.Scope.FOOD), Set.copyOf(resolver.requested));
        assertEquals(false, visual.values.get("boldText").get());
        assertEquals(true, visual.values.get("themeWave").get());
        assertEquals(true, visual.values.get("menuClockShowSeconds").get());
        assertEquals("custom", visual.values.get("primaryTextFamily").get(), "typography choices stay untouched");
        for (String key : List.of("showSaturationHudOverlay", "showFoodValuesHudOverlay",
                "showFoodExhaustionHudUnderlay", "showFoodHealthHudOverlay", "showFoodValuesInTooltip")) {
            assertEquals(true, food.values.get(key).get());
        }
        assertEquals(false, food.values.get("enabled").get(), "food feature switch is outside the visual preset");
        assertEquals(1, visual.saves);
        assertEquals(1, food.saves);
    }

    @Test
    void missingValuesInvalidOptionsAndNullResolverAreReportedSafely() {
        FakeResolver resolver = new FakeResolver();
        FakeTarget inventory = resolver.target(SettingsPresets.Scope.INVENTORY);
        inventory.put("policy", new ModeValue("policy", "off", "off", "on"));
        inventory.put("flag", new BooleanValue("flag", false));
        SettingsPresets.Preset custom = new SettingsPresets.Preset("custom", "k", "Custom", "d", "Desc", List.of(
                new SettingsPresets.Change(SettingsPresets.Scope.INVENTORY, "policy", "missing_option"),
                new SettingsPresets.Change(SettingsPresets.Scope.INVENTORY, "flag", true),
                new SettingsPresets.Change(SettingsPresets.Scope.INVENTORY, "missing", true)
        ));
        SettingsPresets.ApplyResult result = SettingsPresets.apply(custom, resolver);
        assertEquals(1, result.changed());
        assertEquals(1, result.skipped());
        assertEquals(1, result.failures().size());
        assertTrue(result.failures().get(0).contains("policy"));
        assertEquals(true, inventory.values.get("flag").get());
        assertEquals("off", inventory.values.get("policy").get());
        assertEquals(1, inventory.saves);

        SettingsPresets.ApplyResult nullResolver = SettingsPresets.apply(SettingsPresets.VISUAL, null);
        assertEquals(0, nullResolver.changed());
        assertEquals(SettingsPresets.VISUAL.changes().size(), nullResolver.skipped());
        assertTrue(nullResolver.anyFailure());

        SettingsPresets.ApplyResult missingTarget = SettingsPresets.apply(SettingsPresets.VISUAL, scope -> null);
        assertEquals(0, missingTarget.changed());
        assertEquals(SettingsPresets.VISUAL.changes().size(), missingTarget.skipped());
        assertFalse(missingTarget.anyFailure());
    }
}
