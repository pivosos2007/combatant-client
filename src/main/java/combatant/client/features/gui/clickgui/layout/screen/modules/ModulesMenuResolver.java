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
import java.util.List;

// TODO: Keep module discovery, category mapping, filtering and ordering as data/model resolution for shared module collection components.
enum ModulesMenuResolver {
    ;

    /** Cache membership and ordering only. Enabled, bound and failure states are read live. */
    static final class Rows {
        private final ModulesMenuCategory category;
        private final List<Module> results = new ArrayList<>();
        private long registration;
        private long assignments;
        private Language language;
        private String query;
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
            String query = ClickGuiSearch.getText();
            if (this.registration == registration && this.assignments == assignments
                    && this.language == language && this.filter == filter && query.equals(this.query)) {
                return results;
            }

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
            this.query = query;
            return results;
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
