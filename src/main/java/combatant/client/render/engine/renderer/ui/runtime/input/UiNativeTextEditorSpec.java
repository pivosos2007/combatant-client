/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;

import java.util.Objects;

/** Owner-local policy for an explicitly native mounted scalar text control. It contains no
 * draft or model value. Reuse it for the route lifetime; never serialize it to script. */
public record UiNativeTextEditorSpec(UiActionRegistry registry, UiSettingBinding<?> binding,
        int maxUtf16Units, int maxHistoryEntries, int maxHistoryUtf16Units) {
    public UiNativeTextEditorSpec {
        Objects.requireNonNull(registry);
        Objects.requireNonNull(binding);
        if (UiTextDraftCodec.forType(binding.textDraftScalarType()) == null) {
            throw new IllegalArgumentException("String or numeric scalar binding required");
        }
        if (maxUtf16Units <= 0 || maxUtf16Units > UiControlEvent.Text.MAX_UTF16_UNITS
                || maxHistoryEntries < 0 || maxHistoryUtf16Units < 0
                || (maxHistoryEntries == 0) != (maxHistoryUtf16Units == 0)) {
            throw new IllegalArgumentException("Invalid native text editor limits");
        }
    }

    /** The exact binding codec determines the typed operand; no unchecked generic narrowing. */
    public static UiNativeTextEditorSpec forScalar(UiActionRegistry registry, UiSettingBinding<?> binding,
            int maxUtf16Units, int maxHistoryEntries, int maxHistoryUtf16Units) {
        return new UiNativeTextEditorSpec(registry, binding, maxUtf16Units, maxHistoryEntries, maxHistoryUtf16Units);
    }
}
