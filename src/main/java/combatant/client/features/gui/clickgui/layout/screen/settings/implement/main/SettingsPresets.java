/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.Selection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in Main Settings presets. Presets are pure data over public config value APIs so
 * they can be verified without Minecraft and only touch their documented scope.
 */
public final class SettingsPresets {
    private SettingsPresets() { }

    public enum Scope {
        INVENTORY,
        VISUAL,
        SECURITY,
        RUNTIME,
        FOOD
    }

    public record Change(Scope scope, String settingId, Object value) { }

    public record Preset(String id, String titleKey, String fallbackTitle,
                         String descriptionKey, String fallbackDescription, List<Change> changes) {
        public Preset {
            changes = changes == null ? List.of() : List.copyOf(changes);
        }
    }

    public interface ScopeTarget {
        ConfigValue<?> value(String settingId);

        void save();
    }

    public interface ScopeResolver {
        ScopeTarget resolve(Scope scope);
    }

    public record ApplyResult(String presetId, int changed, int unchanged, int skipped, List<String> failures) {
        public ApplyResult {
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public boolean anyFailure() {
            return !failures.isEmpty();
        }

        public boolean changedAnything() {
            return changed > 0;
        }
    }

    public static final String KEY_TITLE = "clickgui.settings.main.presets.title";
    public static final String KEY_HINT = "clickgui.settings.main.presets.hint";
    public static final String KEY_APPLIED = "clickgui.settings.main.preset.applied";
    public static final String KEY_UNCHANGED = "clickgui.settings.main.preset.unchanged";
    public static final String KEY_PARTIAL = "clickgui.settings.main.preset.partial";
    public static final String KEY_FAILED = "clickgui.settings.main.preset.failed";

    public static final Preset GRIM_SAFE = new Preset(
            "grim_safe",
            "clickgui.settings.main.preset.grim_safe.title",
            "Grim-safe",
            "clickgui.settings.main.preset.grim_safe.description",
            "Strict, silent inventory swaps with conservative delays and full backdoor protection.",
            List.of(
                    new Change(Scope.INVENTORY, "inventorySwapPolicy", "grim_strict"),
                    new Change(Scope.INVENTORY, "inventorySwapScope", "full"),
                    new Change(Scope.INVENTORY, "inventorySwapVisibility", "silent"),
                    new Change(Scope.INVENTORY, "inventorySwapRestore", true),
                    new Change(Scope.INVENTORY, "inventorySwapPreferHotbar", true),
                    new Change(Scope.INVENTORY, "inventorySwapLegitWaitTicks", 3),
                    new Change(Scope.INVENTORY, "inventorySwapStrictInventoryWaitTicks", 2),
                    new Change(Scope.INVENTORY, "inventorySwapStrictMovementLockTicks", 3),
                    new Change(Scope.INVENTORY, "inventorySwapQueueMinTicks", 2),
                    new Change(Scope.INVENTORY, "inventorySwapQueueMaxTicks", 6),
                    new Change(Scope.INVENTORY, "multitask", false),
                    new Change(Scope.SECURITY, "backdoorProtection", true),
                    new Change(Scope.SECURITY, "backdoorTranslationFilter", true),
                    new Change(Scope.SECURITY, "backdoorKeybindFilter", true),
                    new Change(Scope.SECURITY, "backdoorLocalHttpGuard", true),
                    new Change(Scope.SECURITY, "backdoorPackCacheIsolation", true)
            )
    );

    public static final Preset LEGIT = new Preset(
            "legit",
            "clickgui.settings.main.preset.legit.title",
            "Legit",
            "clickgui.settings.main.preset.legit.description",
            "Legit swap policy with human-like delays, visible swaps and backdoor protection.",
            List.of(
                    new Change(Scope.INVENTORY, "inventorySwapPolicy", "legit"),
                    new Change(Scope.INVENTORY, "inventorySwapScope", "full"),
                    new Change(Scope.INVENTORY, "inventorySwapVisibility", "normal"),
                    new Change(Scope.INVENTORY, "inventorySwapRestore", true),
                    new Change(Scope.INVENTORY, "inventorySwapPreferHotbar", true),
                    new Change(Scope.INVENTORY, "inventorySwapLegitWaitTicks", 4),
                    new Change(Scope.INVENTORY, "inventorySwapQueueMinTicks", 4),
                    new Change(Scope.INVENTORY, "inventorySwapQueueMaxTicks", 8),
                    new Change(Scope.INVENTORY, "multitask", false),
                    new Change(Scope.SECURITY, "backdoorProtection", true),
                    new Change(Scope.SECURITY, "backdoorTranslationFilter", true),
                    new Change(Scope.SECURITY, "backdoorKeybindFilter", true),
                    new Change(Scope.SECURITY, "backdoorLocalHttpGuard", true),
                    new Change(Scope.SECURITY, "backdoorPackCacheIsolation", true)
            )
    );

    public static final Preset VISUAL = new Preset(
            "visual",
            "clickgui.settings.main.preset.visual.title",
            "Visual",
            "clickgui.settings.main.preset.visual.description",
            "Cleaner visuals: theme wave, clock seconds, crisper text and food overlays.",
            List.of(
                    new Change(Scope.VISUAL, "boldText", false),
                    new Change(Scope.VISUAL, "themeWave", true),
                    new Change(Scope.VISUAL, "combatantMainMenu", true),
                    new Change(Scope.VISUAL, "menuClockShowSeconds", true),
                    new Change(Scope.VISUAL, "modernSodiumGui", true),
                    new Change(Scope.VISUAL, "taaFxaa", true),
                    new Change(Scope.VISUAL, "taaSharpen", true),
                    new Change(Scope.FOOD, "showSaturationHudOverlay", true),
                    new Change(Scope.FOOD, "showFoodValuesHudOverlay", true),
                    new Change(Scope.FOOD, "showFoodExhaustionHudUnderlay", true),
                    new Change(Scope.FOOD, "showFoodHealthHudOverlay", true),
                    new Change(Scope.FOOD, "showFoodValuesInTooltip", true)
            )
    );

    public static final List<Preset> ALL = List.of(GRIM_SAFE, LEGIT, VISUAL);

    public static Preset byId(String id) {
        if (id == null) return null;
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (Preset preset : ALL) {
            if (preset.id().equals(normalized)) return preset;
        }
        return null;
    }

    public static ApplyResult apply(Preset preset, ScopeResolver resolver) {
        if (preset == null) return new ApplyResult("", 0, 0, 0, List.of("preset:null"));
        if (resolver == null) return new ApplyResult(preset.id(), 0, 0, preset.changes().size(), List.of("resolver:null"));
        Map<Scope, List<Change>> byScope = new EnumMap<>(Scope.class);
        for (Change change : preset.changes()) {
            if (change == null || change.scope() == null) continue;
            byScope.computeIfAbsent(change.scope(), ignored -> new ArrayList<>()).add(change);
        }
        int changed = 0;
        int unchanged = 0;
        int skipped = 0;
        List<String> failures = new ArrayList<>();
        for (Map.Entry<Scope, List<Change>> entry : byScope.entrySet()) {
            Scope scope = entry.getKey();
            ScopeTarget target;
            try {
                target = resolver.resolve(scope);
            } catch (RuntimeException failure) {
                skipped += entry.getValue().size();
                failures.add(scope + ":resolve");
                continue;
            }
            if (target == null) {
                skipped += entry.getValue().size();
                continue;
            }
            int changedInScope = 0;
            for (Change change : entry.getValue()) {
                ConfigValue<?> value;
                try {
                    value = target.value(change.settingId());
                } catch (RuntimeException failure) {
                    skipped++;
                    failures.add(scope + "." + change.settingId() + ":lookup");
                    continue;
                }
                if (value == null) {
                    skipped++;
                    continue;
                }
                MutationResult result;
                try {
                    result = applyValue(value, change.value());
                } catch (ClassCastException mismatch) {
                    failures.add(scope + "." + change.settingId() + ":unsupported");
                    continue;
                } catch (RuntimeException failure) {
                    failures.add(scope + "." + change.settingId() + ":failed");
                    continue;
                }
                if (result == null) {
                    failures.add(scope + "." + change.settingId() + ":failed");
                    continue;
                }
                switch (result.outcome()) {
                    case APPLIED -> {
                        changed++;
                        changedInScope++;
                    }
                    case UNCHANGED -> unchanged++;
                    case PROHIBITED, INVALID, FAILED -> failures.add(scope + "." + change.settingId() + ":"
                            + (result.reason() != null ? result.reason().code() : result.outcome().name().toLowerCase(Locale.ROOT)));
                }
            }
            if (changedInScope > 0) {
                try {
                    target.save();
                } catch (RuntimeException failure) {
                    failures.add(scope + ":save");
                }
            }
        }
        return new ApplyResult(preset.id(), changed, unchanged, skipped, failures);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static MutationResult applyValue(ConfigValue value, Object candidate) {
        if (candidate instanceof String optionId && value instanceof Selection selection) {
            return selection.select(optionId);
        }
        return value.set(candidate);
    }
}
