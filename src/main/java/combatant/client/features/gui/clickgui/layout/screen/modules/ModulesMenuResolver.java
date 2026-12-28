/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.features.gui.chat.diagnostics.FailureDiagnostics;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;

import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.sound.GuiModuleToggle;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import net.minecraft.locale.Language;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingErrorView;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleSubcategoryDefinition;
import combatant.client.features.module.ModuleSubcategoryRegistry;
import combatant.client.features.gui.preview.VisualPreviewRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

// TODO: Keep module discovery, category mapping, filtering and ordering as data/model resolution for shared module collection components.
enum ModulesMenuResolver {
    ;

    static boolean isModuleBound(Module module) {
        if (module == null || module.toggleBind() == null) return false;
        String serialized = module.toggleBind().serialized();
        return serialized != null && !serialized.isBlank() && !"NONE".equalsIgnoreCase(serialized);
    }

    /** Cache membership, ordering and matched aliases. Enabled, bound and failure states are read live. */
    static final class Rows {
        private static final String NO_ALIAS = "";

        private final ModulesMenuCategory category;
        private final List<Module> results = new ArrayList<>();
        private final List<Module> filteredResults = new ArrayList<>();
        private final Map<Module, String> aliasCache = new IdentityHashMap<>();
        private long registration;
        private long assignments;
        private Language language;
        private long queryVersion = Long.MIN_VALUE;
        private long aliasQueryVersion = Long.MIN_VALUE;
        private ModuleSubcategoryDefinition filter;

        Rows(ModulesMenuCategory category) {
            this.category = category;
        }

        List<Module> resolve(ModuleSubcategoryDefinition filter) {
            return resolve(ModuleManager.getModules(), ModuleManager.registrationRevision(), filter);
        }

        List<Module> resolve(List<Module> modules, long registration, ModuleSubcategoryDefinition filter) {
            long assignments = ModuleSubcategoryRegistry.revision();
            Language language = Language.getInstance();
            long queryVersion = ClickGuiSearch.queryVersion();
            if (this.registration != registration || this.assignments != assignments
                    || this.language != language || this.filter != filter || this.queryVersion != queryVersion) {
                results.clear();
                for (Module module : modules) {
                    if (!module.isListedInModulesTab() || !category.matches(module.getCategory())) continue;
                    if (filter != null && !filter.equals(ModuleSubcategoryRegistry.resolve(module))) continue;
                    if (ClickGuiSearch.matches(module.getDisplayName(), module.getAliases())) results.add(module);
                }
                results.sort(Comparator.comparing(Module::getDisplayName, String.CASE_INSENSITIVE_ORDER));
                this.registration = registration;
                this.assignments = assignments;
                this.language = language;
                this.filter = filter;
                this.queryVersion = queryVersion;
            }

            if (ClickGuiSearch.filterMode() == ClickGuiSearch.FilterMode.ALL) {
                return results;
            }
            filteredResults.clear();
            for (Module module : results) {
                if (ClickGuiSearch.matchesState(module.isEnabled(), isModuleBound(module))) {
                    filteredResults.add(module);
                }
            }
            return filteredResults;
        }

        /** Cached alias explanation for the current query version (zero alloc on repeat frames). */
        String matchedAlias(Module module) {
            if (module == null) return null;
            if (!ClickGuiSearch.hasQuery()) return null;
            long version = ClickGuiSearch.queryVersion();
            if (aliasQueryVersion != version) {
                aliasCache.clear();
                aliasQueryVersion = version;
            }
            String cached = aliasCache.get(module);
            if (cached != null) return cached == NO_ALIAS ? null : cached;
            String resolved = ClickGuiSearch.matchingAlias(module.getAliases());
            aliasCache.put(module, resolved == null || resolved.isBlank() ? NO_ALIAS : resolved);
            return resolved == null || resolved.isBlank() ? null : resolved;
        }
    }

    static void toggleEntry(String id) {
        Module module = moduleById(id);
        if (module == null) return;
        if (ErrorHandler.blocked(module)) { FailureDiagnostics.showSummaryFor(module); return; }
        GuiModuleToggle.toggle(module);
    }

    static void beginBind(String id) {
        Module module = moduleById(id);
        if (module == null || module.toggleBind() == null) return;
        ClickGuiRenderer.beginKeyBind(ModuleSettings.toggleBind(module));
    }

    static void toggleModuleListVisibility(String id) {
        Module module = moduleById(id);
        if (module == null) return;
        module.toggleShownInModuleList();
    }

    static ResolvedSettings resolveSettings(String id) {
        Module module = moduleById(id);
        if (module == null) return null;
        List<Setting> settings = SettingErrorView.withDiagnostics(module, ModuleSettings.get(module));
        if ((settings == null || settings.isEmpty()) && !VisualPreviewRegistry.supports(module)) return null;
        if (settings == null) settings = List.of();
        for (Setting setting : settings) {
            if (setting == null) continue;
            setting.preflightI18n();
        }
        return new ResolvedSettings(module.name(), module.getDisplayName(), settings);
    }

    static Module moduleById(String id) {
        if (id == null || id.isBlank()) return null;
        return ModuleManager.get(id);
    }

    static boolean supportsPreview(String id) {
        return VisualPreviewRegistry.supports(moduleById(id));
    }

    static boolean openPreview(String id) {
        return VisualPreviewRegistry.open(moduleById(id));
    }

    static List<VisualPreviewRegistry.PreviewAction> previewActions(String id) {
        return VisualPreviewRegistry.actions(moduleById(id));
    }

    static boolean openPreview(String id, String actionId) {
        return VisualPreviewRegistry.open(moduleById(id), actionId);
    }

    record ResolvedSettings(String id, String title, List<Setting> settings) {
        public String getId() {
            return id;
        }
    }
}
