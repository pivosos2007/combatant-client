/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.ConfigLang;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Concise help text for Main Settings sections and settings. Existing translation keys are
 * preferred; built-in fallbacks and humanized ids keep the help line useful before keys land.
 */
public final class MainSettingsText {
    private MainSettingsText() { }

    private static final Map<String, String> SECTION_FALLBACKS = new LinkedHashMap<>();
    private static final Map<String, String> SETTING_FALLBACKS = new LinkedHashMap<>();

    static {
        SECTION_FALLBACKS.put("visual", "Appearance, typography, anti-aliasing and menu effects.");
        SECTION_FALLBACKS.put("security", "Backdoor protection for untrusted packs, translations, keybinds and local HTTP.");
        SECTION_FALLBACKS.put("inventory", "Inventory swap policy, delays, visibility and search scope.");
        SECTION_FALLBACKS.put("runtime", "Debug logging, PvP behavior, narrator and Discord presence.");
        SECTION_FALLBACKS.put("food", "Food value overlays, saturation and tooltips.");
        SECTION_FALLBACKS.put("geardiff", "Gear comparison rules and display options.");

        // Visual
        SETTING_FALLBACKS.put("visual.antialiasing3d", "World anti-aliasing mode; MSAA and TAA are mutually exclusive.");
        SETTING_FALLBACKS.put("visual.msaa3dSamples", "Number of MSAA samples used when MSAA is selected.");
        SETTING_FALLBACKS.put("visual.taaFxaa", "Apply FXAA after temporal anti-aliasing.");
        SETTING_FALLBACKS.put("visual.taaSharpen", "Sharpen the image after temporal anti-aliasing.");
        SETTING_FALLBACKS.put("visual.taaSharpeningIntensity", "Strength of TAA image sharpening.");
        SETTING_FALLBACKS.put("visual.themeWave", "Play the theme transition wave when the theme changes.");
        SETTING_FALLBACKS.put("visual.combatantMainMenu", "Use the Combatant main menu background.");
        SETTING_FALLBACKS.put("visual.menuClockShowSeconds", "Show seconds on the main menu clock.");
        SETTING_FALLBACKS.put("visual.modernSodiumGui", "Use the modern Sodium-style interface.");
        SETTING_FALLBACKS.put("visual.boldText", "Render interface text with a heavier weight.");
        SETTING_FALLBACKS.put("visual.primaryTextFamily", "Primary font family used for interface text.");
        SETTING_FALLBACKS.put("visual.primaryTextPath", "Custom font file used when the primary family is set to file.");
        // Security
        SETTING_FALLBACKS.put("security.backdoorProtection", "Master switch for untrusted pack and server protection.");
        SETTING_FALLBACKS.put("security.backdoorTranslationFilter", "Scan server translation packs for hidden commands or links.");
        SETTING_FALLBACKS.put("security.backdoorKeybindFilter", "Block untrusted keybind overrides from servers or packs.");
        SETTING_FALLBACKS.put("security.backdoorLocalHttpGuard", "Block non-local HTTP requests triggered by untrusted content.");
        SETTING_FALLBACKS.put("security.backdoorPackCacheIsolation", "Keep resource-pack caches isolated between servers.");
        SETTING_FALLBACKS.put("security.backdoorAllowLocalHttpWhenServerLocal", "Allow local HTTP while connected to a local server.");
        SETTING_FALLBACKS.put("security.backdoorAllowedTranslationPacks", "Translation pack ids always allowed by the filter.");
        SETTING_FALLBACKS.put("security.backdoorAllowedKeybinds", "Keybind ids always allowed by the filter.");
        // Inventory
        SETTING_FALLBACKS.put("inventory.multitask", "Keep inventory actions running while other modules are active.");
        SETTING_FALLBACKS.put("inventory.inventorySwapPolicy", "Swap timing policy matched to the server's anti-cheat.");
        SETTING_FALLBACKS.put("inventory.inventorySwapScope", "Which inventory areas may be searched for items.");
        SETTING_FALLBACKS.put("inventory.inventorySwapVisibility", "Whether swaps are silent or show a visible swap.");
        SETTING_FALLBACKS.put("inventory.inventorySwapRestore", "Restore the previously held item after a swap.");
        SETTING_FALLBACKS.put("inventory.inventorySwapPreferHotbar", "Prefer swapping items through the hotbar.");
        SETTING_FALLBACKS.put("inventory.inventorySwapLegitWaitTicks", "Extra delay before a legit swap starts.");
        SETTING_FALLBACKS.put("inventory.inventorySwapStrictInventoryWaitTicks", "Wait ticks before strict inventory swaps.");
        SETTING_FALLBACKS.put("inventory.inventorySwapStrictMovementLockTicks", "Ticks of movement lock after a strict swap.");
        SETTING_FALLBACKS.put("inventory.inventorySwapQueueMinTicks", "Minimum delay between queued inventory actions.");
        SETTING_FALLBACKS.put("inventory.inventorySwapQueueMaxTicks", "Maximum delay between queued inventory actions.");
        // Runtime
        SETTING_FALLBACKS.put("runtime.debug", "Logging verbosity for client diagnostics.");
        SETTING_FALLBACKS.put("runtime.forcePvp", "Force PvP mode regardless of server settings.");
        SETTING_FALLBACKS.put("runtime.disableNarrator", "Mute the vanilla narrator.");
        SETTING_FALLBACKS.put("runtime.discordPresence", "Publish Combatant Rich Presence to Discord.");
        SETTING_FALLBACKS.put("runtime.discordShowServer", "Show the server address in Discord presence.");
        SETTING_FALLBACKS.put("runtime.discordShowName", "Show your player name in Discord presence.");
        // Food
        SETTING_FALLBACKS.put("food.enabled", "Enable food value helpers.");
        SETTING_FALLBACKS.put("food.showSaturationHudOverlay", "Show saturation values on the HUD.");
        SETTING_FALLBACKS.put("food.showFoodValuesHudOverlay", "Show hunger and food values on the HUD.");
        SETTING_FALLBACKS.put("food.showFoodExhaustionHudUnderlay", "Show the food exhaustion underlay on the HUD.");
        SETTING_FALLBACKS.put("food.showFoodHealthHudOverlay", "Show food health overlay on the HUD.");
        SETTING_FALLBACKS.put("food.showFoodValuesInTooltip", "Show food values in item tooltips.");
        // GearDiff
        SETTING_FALLBACKS.put("geardiff.enabled", "Enable gear comparison helpers.");
        SETTING_FALLBACKS.put("geardiff.requireShift", "Only show gear comparison while holding Shift.");
        SETTING_FALLBACKS.put("geardiff.compareWithEmptySlot", "Compare hovered gear against an empty slot.");
        SETTING_FALLBACKS.put("geardiff.showTotals", "Show total stat differences in gear comparison.");
        SETTING_FALLBACKS.put("geardiff.hideUnchanged", "Hide stats that are identical between items.");
    }

    public static List<String> builtInSectionIds() {
        return List.copyOf(SECTION_FALLBACKS.keySet());
    }

    public static Map<String, String> settingFallbacks() {
        return java.util.Collections.unmodifiableMap(SETTING_FALLBACKS);
    }

    public static String sectionDescriptionKey(String sectionId) {
        return "clickgui.settings.main." + normalizePart(sectionId) + ".description";
    }

    public static String sectionDescription(String sectionId, String fallbackTitle) {
        String id = normalizePart(sectionId);
        String fallback = SECTION_FALLBACKS.get(id);
        if (fallback == null || fallback.isBlank()) fallback = humanize(fallbackTitle);
        return ClickGuiI18n.tr(sectionDescriptionKey(id), fallback);
    }

    public static String settingDescriptionKey(String sectionId, String settingName) {
        return "clickgui.settings.main.setting." + normalizePart(sectionId) + "." + settingName + ".description";
    }

    public static String fallbackSettingDescription(String sectionId, String settingName) {
        if (settingName == null || settingName.isBlank()) return "";
        String key = normalizePart(sectionId) + "." + settingName;
        String curated = SETTING_FALLBACKS.get(key);
        if (curated != null) return curated;
        if (settingName.startsWith("textFamily_")) {
            return "Font family used for " + humanize(settingName.substring("textFamily_".length())) + " text.";
        }
        if (settingName.startsWith("textPath_")) {
            return "Custom font file used for " + humanize(settingName.substring("textPath_".length())) + " text.";
        }
        return humanize(settingName);
    }

    public static String settingDescription(String sectionId, Setting setting) {
        if (setting == null) return "";
        try {
            for (String key : setting.text().translationKeys()) {
                if (key == null || key.isBlank()) continue;
                String translated = ClickGuiI18n.tr(key + ".description", "");
                if (!translated.isBlank()) return translated;
            }
            ConfigValue<?> value = setting.getConfigValue();
            if (value != null) {
                String legacy = ConfigLang.getDesc(value);
                if (legacy != null && !legacy.isBlank()) return legacy;
            }
        } catch (RuntimeException ignored) {
            // Fall through to humanized fallback when localization is unavailable.
        }
        String name = setting.getName() == null ? "" : setting.getName();
        String fallback = fallbackSettingDescription(sectionId, name);
        if (fallback == null || fallback.isBlank()) fallback = humanize(name);
        return ClickGuiI18n.tr(settingDescriptionKey(sectionId, name), fallback);
    }

    /** Converts camelCase and separator-delimited ids into a readable sentence-case label. */
    public static String humanize(String raw) {
        if (raw == null) return "";
        List<String> tokens = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean separator = c == '_' || c == '-' || c == '.' || c == '/' || c == ':' || Character.isWhitespace(c);
            if (separator) {
                flushToken(current, tokens);
                continue;
            }
            if (current.length() > 0 && Character.isUpperCase(c)) {
                char previous = current.charAt(current.length() - 1);
                boolean nextLower = i + 1 < raw.length() && Character.isLowerCase(raw.charAt(i + 1));
                if (Character.isLowerCase(previous) || Character.isDigit(previous) || nextLower) {
                    flushToken(current, tokens);
                }
            }
            current.append(c);
        }
        flushToken(current, tokens);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            boolean acronym = token.length() > 1 && token.equals(token.toUpperCase(Locale.ROOT));
            String word = acronym ? token : token.toLowerCase(Locale.ROOT);
            if (i == 0 && !word.isEmpty() && !acronym) {
                word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
            }
            if (!out.isEmpty()) out.append(' ');
            out.append(word);
        }
        return out.toString();
    }

    private static void flushToken(StringBuilder current, List<String> tokens) {
        if (current.length() == 0) return;
        tokens.add(current.toString());
        current.setLength(0);
    }

    private static String normalizePart(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
