/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.runtime.OwnerScope;

import java.util.Objects;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;

/**
 * Owner-local, read-only projection of an existing setting binding into the mounted source
 * pipeline. The binding remains the only edit authority. Only requested projections allocate a
 * source; its unchanged reads neither publish another revision nor invalidate subscriptions.
 */
final class UiScriptSettingState implements AutoCloseable {
    private static final int AVAILABLE = 0, WRITABLE = 1, EDITING = 2, BINDING_ID = 3,
            REVISION = 4, ACCEPTED_THROUGH = 5, EDIT_ID = 6, COMMITTED = 7, DISPLAY = 8,
            RECEIPT_SEQUENCE = 9, RECEIPT_RESULT = 10, RECEIPT_EDIT_ID = 11, OPTION_ACCESS = 12;
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("available", BOOLEAN),
            new UiScriptDataStore.Field("writable", BOOLEAN),
            new UiScriptDataStore.Field("editing", BOOLEAN),
            new UiScriptDataStore.Field("bindingId", LONG),
            new UiScriptDataStore.Field("revision", LONG),
            new UiScriptDataStore.Field("acceptedThrough", LONG),
            new UiScriptDataStore.Field("editId", LONG),
            new UiScriptDataStore.Field("committed", VALUE),
            new UiScriptDataStore.Field("display", VALUE),
            new UiScriptDataStore.Field("receiptSequence", LONG),
            new UiScriptDataStore.Field("receiptResult", VALUE),
            new UiScriptDataStore.Field("receiptEditId", LONG),
            new UiScriptDataStore.Field("optionAccess", VALUE));

    private OwnerScope owner;
    private UiSettingBinding<?> binding;
    private UiScriptSources.Registration registration;
    private UiSettingBinding.CommandView<?> projected;
    private UiSettingEditCommand.Reply reply, projectedReply;
    private boolean initialized;
    private boolean refreshing;

    UiScriptSettingState(OwnerScope owner, UiSettingBinding<?> binding) {
        this.owner = Objects.requireNonNull(owner);
        this.binding = Objects.requireNonNull(binding);
        registration = UiScriptSources.registerMounted(owner, SCHEMA, this::refresh);
    }

    UiScriptSources.ReadView view() {
        return registration == null ? null : registration.view();
    }

    /** Called after execute() has returned, including after synchronous model observers. */
    void publishReply(UiSettingEditCommand.Reply next) {
        if (registration == null) return;
        // A replay, gap, busy result or foreign command cannot replace the last admitted receipt.
        if (next.sequence() > 0L && next.sequence() == next.acceptedThrough()
                && next.result() != UiSettingBinding.Result.OUT_OF_ORDER
                && next.result() != UiSettingBinding.Result.BUSY) {
            reply = next;
        }
        registration.view().snapshot();
    }

    private void refresh(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
        if (refreshing) throw new IllegalStateException("Recursive setting source refresh");
        var currentBinding = binding;
        var scope = owner;
        if (currentBinding == null || scope == null || registration != source) return;
        refreshing = true;
        try {
            var next = currentBinding.readScriptCommands(true);
            // Reading availability may synchronously retire this component/source.
            if (registration != source || !scope.isActive()) return;
            if (next != null && (!projectable(next.value().committed()) || !projectable(next.value().display()))) next = null;
            // Never disclose a retired/unavailable/sensitive binding or a receipt for a different
            // sequence. A previous immutable snapshot cannot be revoked, but new reads redact it.
            if (next == null || reply != null && (reply.bindingId() != next.bindingId()
                    || reply.acceptedThrough() != next.acceptedThrough())) reply = null;
            var priorOptions = projected == null ? null : projected.optionAccess();
            var nextOptions = next == null ? null : next.optionAccess();
            if (initialized && priorOptions == nextOptions && Objects.equals(projected, next)
                    && Objects.equals(projectedReply, reply)) return;
            try (var update = source.begin(previous.revision())) {
                update.setBoolean(AVAILABLE, next != null);
                update.setBoolean(WRITABLE, next != null && next.value().writable());
                update.setBoolean(EDITING, next != null && next.value().editing());
                if (next == null) {
                    for (int field = BINDING_ID; field <= OPTION_ACCESS; field++) update.remove(field);
                } else {
                    update.setLong(BINDING_ID, next.bindingId());
                    update.setLong(REVISION, next.value().revision());
                    update.setLong(ACCEPTED_THROUGH, next.acceptedThrough());
                    update.setLong(EDIT_ID, next.editId());
                    // Composite values are immutable binding snapshots. Do not recapture an unchanged
                    // map or list merely because sequence, receipt or edit state changed. Identity also
                    // preserves observable map ordering, unlike Map.equals(). Scalars retain
                    // the store's exact bitwise comparison (including signed zero).
                    if (needsProjection(next.value().committed(), projected == null ? null : projected.value().committed())) {
                        update.setValue(COMMITTED, next.value().committed());
                    }
                    if (needsProjection(next.value().display(), projected == null ? null : projected.value().display())) {
                        update.setValue(DISPLAY, next.value().display());
                    }
                    if (nextOptions == null) update.remove(OPTION_ACCESS);
                    else if (nextOptions != priorOptions) update.setValue(OPTION_ACCESS, nextOptions);
                    if (reply == null) {
                        update.remove(RECEIPT_SEQUENCE);
                        update.remove(RECEIPT_RESULT);
                        update.remove(RECEIPT_EDIT_ID);
                    } else {
                        update.setLong(RECEIPT_SEQUENCE, reply.sequence());
                        update.setValue(RECEIPT_RESULT, reply.result().name());
                        update.setLong(RECEIPT_EDIT_ID, reply.editId());
                    }
                }
                update.commit();
            }
            projected = next;
            projectedReply = reply;
            initialized = true;
        } finally {
            refreshing = false;
        }
    }

    private static boolean needsProjection(Object value, Object previous) {
        return !(value instanceof java.util.Map<?, ?> || value instanceof java.util.List<?>) || value != previous;
    }

    private static boolean projectable(Object value) {
        // Binding codecs already validate detached bounded groups. Text retains its independent
        // scalar wire limit, even for an oversized external model update.
        return !(value instanceof String text) || text.length() <= UiSettingEditCommand.MAX_TEXT_UNITS;
    }

    @Override public void close() {
        var source = registration;
        registration = null;
        binding = null;
        owner = null;
        projected = null;
        reply = projectedReply = null;
        if (source != null) source.close();
    }
}
