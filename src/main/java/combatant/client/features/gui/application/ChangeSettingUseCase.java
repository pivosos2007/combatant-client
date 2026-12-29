/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.Objects;

/** Applies one interactive setting edit, persists successful writes and reports authoritative receipts. */
public final class ChangeSettingUseCase {

    private final SettingEditPort port;

    public ChangeSettingUseCase(SettingEditPort port) {
        this.port = Objects.requireNonNull(port, "port");
    }

    public EditReceipt change(SettingEdit edit) {
        if (edit == null || edit.key() == null) {
            return EditReceipt.invalid(GuiProblem.of("gui.edit.invalid_request"));
        }
        final EditReceipt result;
        try {
            result = port.apply(edit);
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.edit.exception"), null);
        }
        if (result == null) {
            return EditReceipt.failed(GuiProblem.of("gui.edit.null_receipt"), null);
        }
        if (result.outcome() != EditOutcome.APPLIED) return result;
        try {
            port.persistSetting(edit.key());
        } catch (RuntimeException failure) {
            return EditReceipt.failedAfterChange(GuiProblem.of("gui.edit.persist_failed"), null);
        }
        return result;
    }
}
