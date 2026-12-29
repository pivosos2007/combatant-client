/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.ThemeCommandPort;
import combatant.client.features.gui.application.port.ThemeQueryPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.theme.ThemeCatalog;
import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;
import combatant.client.features.gui.domain.theme.ThemeReceipt;

import java.util.Objects;

/** Theme persistence/apply operations with validation and explicit receipts. */
public final class ThemeEditorUseCase {
    private final ThemeQueryPort query;
    private final ThemeCommandPort port;

    public ThemeEditorUseCase(ThemeQueryPort query, ThemeCommandPort port) {
        this.query = Objects.requireNonNull(query, "query");
        this.port = Objects.requireNonNull(port, "port");
    }

    public ThemeReceipt save(ThemeDraft draft, boolean select) {
        if (draft == null || draft.name().isBlank()) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.name_required"), null);
        }
        try {
            ThemeDescriptor saved = port.saveDraft(draft, select);
            return saved == null ? ThemeReceipt.failed(GuiProblem.of("gui.theme.save_failed"), null)
                    : ThemeReceipt.applied(saved);
        } catch (Exception failure) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.save_failed"), null);
        }
    }

    public ThemeReceipt delete(String id) {
        if (id == null || id.isBlank()) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.id_required"), null);
        }
        try {
            boolean removed = port.deleteCustom(id.trim());
            return removed ? ThemeReceipt.applied(null)
                    : new ThemeReceipt(EditOutcome.UNCHANGED, null, null, null);
        } catch (Exception failure) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.delete_failed", id), null);
        }
    }

    public ThemeReceipt activate(String id) {
        if (id == null || id.isBlank()) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.id_required"), null);
        }
        String normalized = id.trim();
        ThemeCatalog catalog = query.catalog();
        ThemeDescriptor target = catalog == null ? null : catalog.find(normalized);
        if (target == null) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.missing", normalized), null);
        }
        if (normalized.equals(catalog.activeThemeId())) return ThemeReceipt.unchanged(target);
        try {
            port.activate(normalized);
            return ThemeReceipt.applied(target);
        } catch (Exception failure) {
            return ThemeReceipt.failed(GuiProblem.of("gui.theme.activate_failed", normalized), null);
        }
    }
}
