/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.model.SettingStatus;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.Selection;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.SettingAvailability;
import combatant.client.features.gui.domain.setting.SettingOption;
import combatant.client.features.gui.domain.setting.SettingOptionState;

import java.util.ArrayList;
import java.util.List;

final class ConfigSettingSupport {

    private ConfigSettingSupport() { }

    static SettingKey key(ConfigBinding binding, String localId) {
        return new SettingKey(binding.owner(), localId);
    }

    static SettingAvailability availability(ConfigValue<?> value) {
        SettingStatus status = value.status();
        return new SettingAvailability(
                status.visible(),
                status.hiddenReason() == null ? null : problem(status.hiddenReason()),
                status.editable(),
                status.editRefusal() == null ? null : problem(status.editRefusal()),
                status.applicable(),
                status.inapplicableReason() == null ? null : problem(status.inapplicableReason()),
                status.health() == SettingStatus.Health.OPERATIONAL,
                status.healthReason() == null ? null : problem(status.healthReason()));
    }

    static SettingAvailability availability(ConfigValue<?> value, OptionGroupValue.OptionSection section) {
        SettingAvailability base = availability(value);
        if (section == null) return base;
        final boolean sectionVisible;
        try {
            sectionVisible = section.visible();
        } catch (RuntimeException failure) {
            return new SettingAvailability(false, GuiProblem.of("value.hidden", value.getName()),
                    base.editable(), base.editRefusal(), base.applicable(), base.inapplicableReason(),
                    base.healthy(), base.healthReason());
        }
        if (sectionVisible || !base.visible()) return base;
        return new SettingAvailability(false, GuiProblem.of("value.hidden", value.getName()),
                base.editable(), base.editRefusal(), base.applicable(), base.inapplicableReason(),
                base.healthy(), base.healthReason());
    }

    static List<SettingOption> options(Selection<?> selection) {
        List<SettingOption> out = new ArrayList<>();
        for (Selection.Option<?> option : selection.options()) {
            out.add(option(option.id(), option.visible(), option.editable(), option.refusalReason(), option.label()));
        }
        return List.copyOf(out);
    }

    static List<SettingOptionState> optionStates(List<OptionGroupValue.OptionHandle> handles) {
        List<SettingOptionState> out = new ArrayList<>(handles.size());
        for (OptionGroupValue.OptionHandle handle : handles) {
            boolean editable = handle.writable();
            Reason reason = handle.disabledReason();
            out.add(new SettingOptionState(
                    handle.id(),
                    handle.selected(),
                    handle.configured(),
                    handle.visible(),
                    editable,
                    editable ? null : reason != null ? problem(reason) : GuiProblem.of("gui.option.disabled", handle.id())));
        }
        return List.copyOf(out);
    }

    static SettingOption option(String id, boolean visible, boolean editable, Reason refusal, String label) {
        GuiProblem problem = refusal == null ? null : problem(refusal);
        if (editable) return new SettingOption(id, label, visible, true, null);
        return new SettingOption(id, label, visible, false,
                problem == null ? GuiProblem.of("gui.option.disabled", id) : problem);
    }

    static GuiProblem problem(Reason reason) {
        return reason == null ? null : GuiProblem.of(reason.code(), reason.args().toArray());
    }

    static EditReceipt receipt(MutationResult result) {
        if (result == null) return EditReceipt.failed(GuiProblem.of("gui.edit.null_result"), null);
        GuiProblem problem = result.reason() == null ? null : problem(result.reason());
        return switch (result.outcome()) {
            case APPLIED -> EditReceipt.applied();
            case UNCHANGED -> EditReceipt.unchanged();
            case PROHIBITED -> EditReceipt.prohibited(problem == null ? GuiProblem.of("gui.edit.prohibited") : problem);
            case INVALID -> EditReceipt.invalid(problem == null ? GuiProblem.of("gui.edit.invalid") : problem);
            case FAILED -> result.stateChanged()
                    ? EditReceipt.failedAfterChange(problem == null ? GuiProblem.of("gui.edit.failed") : problem,
                    result.incidentId())
                    : EditReceipt.failed(problem == null ? GuiProblem.of("gui.edit.failed") : problem,
                    result.incidentId());
        };
    }

    static EditReceipt wrongKind(SettingKey key) {
        return EditReceipt.invalid(GuiProblem.of("gui.edit.wrong_kind", key.canonical()));
    }
}
