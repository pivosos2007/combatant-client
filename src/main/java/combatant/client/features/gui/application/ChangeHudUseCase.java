/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.HudEditPort;
import combatant.client.features.gui.application.port.HudQueryPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.hud.HudEdit;
import combatant.client.features.gui.domain.hud.HudElementKind;
import combatant.client.features.gui.domain.hud.HudElementSnapshot;
import java.util.Objects;
import java.util.Optional;

/** Applies typed HUD state/layout edits with availability checks, persistence and receipts. */
public final class ChangeHudUseCase {
    private final HudQueryPort query;
    private final HudEditPort editor;
    public ChangeHudUseCase(HudQueryPort query, HudEditPort editor) {
        this.query = Objects.requireNonNull(query, "query");
        this.editor = Objects.requireNonNull(editor, "editor");
    }
    public EditReceipt change(HudEdit edit) {
        if (edit == null || edit.elementId() == null || edit.elementId().isBlank()) {
            return EditReceipt.invalid(GuiProblem.of("gui.hud.invalid_request"));
        }
        final Optional<HudElementSnapshot> found;
        try { found = query.element(edit.elementId()); }
        catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.hud.lookup_failed", edit.elementId()), null);
        }
        if (found == null || found.isEmpty()) {
            return EditReceipt.invalid(GuiProblem.of("gui.hud.missing", edit.elementId()));
        }
        HudElementSnapshot element = found.get();
        if (!element.available()) {
            return EditReceipt.prohibited(element.unavailableReason() != null
                    ? element.unavailableReason() : GuiProblem.of("gui.hud.unavailable", element.id()));
        }
        if (!(edit instanceof HudEdit.SetLayout setLayout)) {
            return EditReceipt.invalid(GuiProblem.of("gui.hud.unknown_edit", element.id()));
        }
        if (element.descriptor().kind() != HudElementKind.DRAGGABLE) {
            return EditReceipt.invalid(GuiProblem.of("gui.hud.not_draggable", element.id()));
        }
        EditReceipt layoutProblem = validateLayoutLink(query, element.id(), setLayout.layout());
        if (layoutProblem != null) return layoutProblem;
        if (alreadyMatches(element, edit)) return EditReceipt.unchanged();
        final EditReceipt result;
        try { result = editor.apply(edit); }
        catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.hud.edit_exception", element.id()), null);
        }
        if (result == null) return EditReceipt.failed(GuiProblem.of("gui.hud.null_receipt", element.id()), null);
        if (result.outcome() != EditOutcome.APPLIED) return result;
        try { editor.persist(element.id()); }
        catch (RuntimeException failure) {
            return EditReceipt.failedAfterChange(GuiProblem.of("gui.hud.persist_failed", element.id()), null);
        }
        return result;
    }
    private static EditReceipt validateLayoutLink(HudQueryPort query, String elementId,
                                                    combatant.client.features.gui.domain.hud.HudLayout layout) {
        String parentId = layout.parentId();
        if (parentId == null) return null;
        if (parentId.equals(elementId)) {
            return EditReceipt.invalid(GuiProblem.of("gui.hud.layout_parent_self", elementId));
        }
        String current = parentId;
        int depth = 0;
        while (current != null && depth++ < 64) {
            final Optional<HudElementSnapshot> found;
            try { found = query.element(current); }
            catch (RuntimeException failure) {
                return EditReceipt.failed(GuiProblem.of("gui.hud.lookup_failed", current), null);
            }
            if (found == null || found.isEmpty()) {
                return EditReceipt.invalid(GuiProblem.of("gui.hud.layout_parent_missing", current));
            }
            HudElementSnapshot parent = found.get();
            if (parent.descriptor().kind() != HudElementKind.DRAGGABLE) {
                return EditReceipt.invalid(GuiProblem.of("gui.hud.layout_parent_static", current));
            }
            String next = parent.layout().parentId();
            if (next == null) return null;
            if (next.equals(elementId) || next.equals(current)) {
                return EditReceipt.invalid(GuiProblem.of("gui.hud.layout_parent_cycle", elementId));
            }
            current = next;
        }
        return depth >= 64
                ? EditReceipt.invalid(GuiProblem.of("gui.hud.layout_parent_cycle", elementId)) : null;
    }

    private static boolean alreadyMatches(HudElementSnapshot element, HudEdit edit) {
        return edit instanceof HudEdit.SetLayout set && element.layout().equals(set.layout());
    }
}
