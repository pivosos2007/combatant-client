/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.input.UiRuntimeInputHost;
import combatant.client.render.engine.renderer.ui.runtime.input.UiTextEditorState;
import combatant.client.runtime.OwnerScope;

import java.util.Objects;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;

/**
 * Private mounted source for native text-editor chrome and invalidation. It never
 * publishes text, preedit blocks, clipboard data, native handles or glyph geometry.
 * Mount once for an exact retained origin, with its native component owner, and use
 * the ordinary tracked-source view in consumers. An absent/retired lease redacts
 * all editor fields; a terminal lease exposes only its generation and result.
 */
public final class UiScriptTextEditorState implements AutoCloseable {
    private static final int AVAILABLE = 0, EDITING = 1, GENERATION = 2, RESULT = 3,
            TEXT_REVISION = 4, SHAPE_REVISION = 5, COMPOSITION_REVISION = 6, SOURCE_REVISION = 7,
            ANCHOR = 8, CARET = 9, COMPOSING = 10, DIRTY = 11, CAN_UNDO = 12, CAN_REDO = 13,
            LEADING_AFFINITY = 14;
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("available", BOOLEAN),
            new UiScriptDataStore.Field("editing", BOOLEAN),
            new UiScriptDataStore.Field("generation", LONG),
            new UiScriptDataStore.Field("result", VALUE),
            new UiScriptDataStore.Field("textRevision", LONG),
            new UiScriptDataStore.Field("shapeRevision", LONG),
            new UiScriptDataStore.Field("compositionRevision", LONG),
            new UiScriptDataStore.Field("sourceRevision", LONG),
            new UiScriptDataStore.Field("anchor", INT),
            new UiScriptDataStore.Field("caret", INT),
            new UiScriptDataStore.Field("composing", BOOLEAN),
            new UiScriptDataStore.Field("dirty", BOOLEAN),
            new UiScriptDataStore.Field("canUndo", BOOLEAN),
            new UiScriptDataStore.Field("canRedo", BOOLEAN),
            new UiScriptDataStore.Field("leadingAffinity", BOOLEAN));

    private final Thread thread = Thread.currentThread();
    private OwnerScope owner;
    private Supplier<UiTextEditorState> reader;
    private UiScriptSources.Registration registration;
    private UiTextEditorState projected;
    private boolean initialized, refreshing;

    public static UiScriptTextEditorState mount(OwnerScope owner, UiRuntimeInputHost host, UiNode origin) {
        Objects.requireNonNull(host);
        Objects.requireNonNull(origin);
        return mount(owner, () -> host.textEditorState(origin));
    }

    // Owner-side sampling seam; no arbitrary script code runs during refresh.
    static UiScriptTextEditorState mount(OwnerScope owner, Supplier<UiTextEditorState> reader) {
        Objects.requireNonNull(owner).requireOpen();
        var state = new UiScriptTextEditorState(owner, reader);
        try { return owner.own(state); }
        catch (RuntimeException failure) { state.close(); throw failure; }
    }

    private UiScriptTextEditorState(OwnerScope owner, Supplier<UiTextEditorState> reader) {
        this.owner = owner;
        this.reader = Objects.requireNonNull(reader);
        registration = UiScriptSources.registerMounted(owner, SCHEMA, this::refresh);
    }

    public UiScriptSources.ReadView view() {
        checkThread();
        return registration == null ? null : registration.view();
    }

    private void refresh(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
        checkThread();
        if (refreshing) throw new IllegalStateException("Recursive text editor source refresh");
        var scope = owner;
        var sample = reader;
        if (scope == null || sample == null || registration != source) return;
        refreshing = true;
        try {
            var next = sample.get();
            if (registration != source || !scope.isActive() || registration != source) return;
            if (initialized && Objects.equals(projected, next)) return;
            try (var update = source.begin(previous.revision())) {
                update.setBoolean(AVAILABLE, next != null);
                update.setBoolean(EDITING, next != null && next.editing());
                if (next == null) {
                    update.remove(GENERATION);
                    update.remove(RESULT);
                } else {
                    update.setLong(GENERATION, next.generation());
                    if (next.result() == null) update.remove(RESULT);
                    else update.setValue(RESULT, next.result().name());
                }
                if (next == null || !next.editing()) {
                    for (int field = TEXT_REVISION; field <= LEADING_AFFINITY; field++) update.remove(field);
                } else {
                    update.setLong(TEXT_REVISION, next.textRevision());
                    update.setLong(SHAPE_REVISION, next.shapeRevision());
                    update.setLong(COMPOSITION_REVISION, next.compositionRevision());
                    update.setLong(SOURCE_REVISION, next.sourceRevision());
                    update.setInt(ANCHOR, next.anchor());
                    update.setInt(CARET, next.caret());
                    update.setBoolean(COMPOSING, next.composing());
                    update.setBoolean(DIRTY, next.dirty());
                    update.setBoolean(CAN_UNDO, next.canUndo());
                    update.setBoolean(CAN_REDO, next.canRedo());
                    update.setBoolean(LEADING_AFFINITY, next.leadingAffinity());
                }
                update.commit();
            }
            if (registration == source) {
                projected = next;
                initialized = true;
            }
        } finally { refreshing = false; }
    }

    @Override public void close() {
        checkThread();
        var source = registration;
        registration = null;
        owner = null;
        reader = null;
        projected = null;
        if (source != null) source.close();
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Text editor source outside owner thread");
    }
}
