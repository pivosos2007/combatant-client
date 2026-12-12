/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.util.text.TextEditBuffer;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Owner-thread draft for a single non-sensitive text lease. All access revalidates the
 * captured lease; losing it discards the buffer, history and authoritative baseline.
 * Draft operations never write configuration; only an explicit bound commit may submit an Apply.
 * A snapshot is local to the native consumer;
 * callers must not retain it after lease loss or publish it to an unrelated owner.
 */
public final class UiTextEditorSession implements AutoCloseable {
    private final Thread thread = Thread.currentThread();
    private final long sourceRevision;
    private BooleanSupplier leaseCurrent;
    private TextEditBuffer buffer;
    private String acceptedText;
    private CommitTarget commitTarget;
    private boolean committing, validatingLease, validatingDraft, handlingInput, presenting;
    private Snapshot snapshotCache;
    private UiTextEditorPresentation presentationCache;
    private UiSettingBinding.Result terminalResult;

    private record CommitTarget(UiSettingBinding<?> binding, UiActionRegistry registry,
                                UiActionRegistry.CapturedAction capture, UiNode origin, String reference,
                                UiTextDraftCodec codec, Object acceptedValue) { }

    private String decodedText;
    private UiSettingEditCommand.Value decodedProposal;

    UiTextEditorSession(String acceptedText, long sourceRevision, int maxUtf16Units,
            int maxHistoryEntries, int maxHistoryUtf16Units, BooleanSupplier leaseCurrent) {
        Objects.requireNonNull(acceptedText);
        Objects.requireNonNull(leaseCurrent);
        if (maxUtf16Units <= 0 || maxUtf16Units > UiControlEvent.Text.MAX_UTF16_UNITS) {
            throw new IllegalArgumentException("Invalid text editor limit");
        }
        if (acceptedText.length() > maxUtf16Units) throw new IllegalArgumentException("Initial text exceeds editor limit");
        var draft = new TextEditBuffer(maxUtf16Units, null, maxHistoryEntries, maxHistoryUtf16Units);
        draft.setText(acceptedText);
        if (!acceptedText.equals(draft.text())) throw new IllegalArgumentException("Initial text violates editor policy");
        draft.move(acceptedText.length(), false);
        this.sourceRevision = sourceRevision;
        this.acceptedText = acceptedText;
        this.buffer = draft;
        this.leaseCurrent = leaseCurrent;
    }

    record OpenResult(UiTextEditorSession session, UiSettingBinding.Result rejection) { }

    static UiTextEditorSession openSetting(UiSettingBinding<?> binding, UiActionRegistry registry,
            UiActionRegistry.CapturedAction capture, UiNode origin, String reference,
            int maxUtf16Units, int maxHistoryEntries, int maxHistoryUtf16Units,
            BooleanSupplier leaseCurrent) {
        var spec = new UiNativeTextEditorSpec(registry, binding, maxUtf16Units,
                maxHistoryEntries, maxHistoryUtf16Units);
        var opened = tryOpenSetting(spec, capture, origin, reference, leaseCurrent);
        if (opened.session() != null) return opened.session();
        if (opened.rejection() == UiSettingBinding.Result.INVALID) {
            throw new IllegalArgumentException("Initial text violates editor policy");
        }
        throw new IllegalStateException("No current writable text binding: " + opened.rejection());
    }

    /** Expected model/lease admission failures do not throw during repeated layout claims. */
    static OpenResult tryOpenSetting(UiNativeTextEditorSpec spec, UiActionRegistry.CapturedAction capture,
            UiNode origin, String reference, BooleanSupplier leaseCurrent) {
        Objects.requireNonNull(spec);
        Objects.requireNonNull(capture);
        Objects.requireNonNull(origin);
        Objects.requireNonNull(reference);
        Objects.requireNonNull(leaseCurrent);
        var registry = spec.registry();
        var binding = spec.binding();
        BooleanSupplier current = () -> registry.isCurrent(capture, origin)
                && reference.equals(origin.events().get("click")) && leaseCurrent.getAsBoolean();
        if (!current.getAsBoolean()) return new OpenResult(null, UiSettingBinding.Result.STALE);
        var view = binding.read();
        if (!current.getAsBoolean()) return new OpenResult(null, UiSettingBinding.Result.STALE);
        if (view == null) return new OpenResult(null, UiSettingBinding.Result.UNAVAILABLE);
        if (!view.writable()) return new OpenResult(null, UiSettingBinding.Result.READ_ONLY);
        if (view.editing()) return new OpenResult(null, UiSettingBinding.Result.BUSY);
        var codec = UiTextDraftCodec.forType(binding.textDraftScalarType());
        String initialText = codec == null ? null : codec.format(view.committed());
        if (initialText == null) return new OpenResult(null, UiSettingBinding.Result.INVALID);
        UiTextEditorSession session;
        try {
            session = new UiTextEditorSession(initialText, view.revision(), spec.maxUtf16Units(),
                    spec.maxHistoryEntries(), spec.maxHistoryUtf16Units(), current);
        } catch (IllegalArgumentException rejected) {
            return new OpenResult(null, UiSettingBinding.Result.INVALID);
        }
        session.commitTarget = new CommitTarget(binding, registry, capture, origin, reference, codec, view.committed());
        return new OpenResult(session, null);
    }

    /** Immutable native-only view; selection offsets are UTF-16 grapheme boundaries. */
    public record Snapshot(String text, int anchor, int caret, long sourceRevision,
                           boolean dirty, boolean canUndo, boolean canRedo) {
        @Override public String toString() { return "UiTextEditorSession.Snapshot"; }
    }

    /** Lease liveness only; every draft access separately checks model admission. */
    public boolean isOpen() {
        requireThread();
        var lease = leaseCurrent;
        if (lease == null || validatingLease) return false;
        boolean current;
        validatingLease = true;
        try { current = lease.getAsBoolean(); }
        catch (RuntimeException | Error failure) { close(); throw failure; }
        finally { validatingLease = false; }
        // Admission callbacks may synchronously close the lease.
        if (!current || leaseCurrent != lease) {
            close();
            return false;
        }
        return true;
    }

    /** Recheck model admission before any draft disclosure or mutation, not just rendering or Apply.
     * Commit uses its own revision fence because a successful setter changes the source revision. */
    private UiSettingBinding.Result checkDraftAdmission() {
        if (validatingDraft || validatingLease || committing) return UiSettingBinding.Result.BUSY;
        validatingDraft = true;
        try {
            if (!isOpen()) return UiSettingBinding.Result.UNAVAILABLE;
            var target = commitTarget;
            if (target == null) return null;
            var current = target.binding().read();
            if (!isOpen() || commitTarget != target) return UiSettingBinding.Result.UNAVAILABLE;
            UiSettingBinding.Result rejected = current == null ? UiSettingBinding.Result.UNAVAILABLE
                    : !current.writable() ? UiSettingBinding.Result.READ_ONLY
                    : current.revision() != sourceRevision || !target.acceptedValue().equals(current.committed())
                            ? UiSettingBinding.Result.STALE
                    : current.editing() ? UiSettingBinding.Result.BUSY : null;
            if (rejected != null) {
                terminalResult = rejected;
                close();
            }
            return rejected;
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        } finally { validatingDraft = false; }
    }

    /** The host may read IME or expose the session only while the same draft is admissible. */
    boolean allowsDraftAccess() {
        requireThread();
        return !handlingInput && !presenting && checkDraftAdmission() == null;
    }

    private TextEditBuffer requireBuffer() {
        requireThread();
        if (committing || handlingInput || presenting || validatingLease || validatingDraft) {
            throw new IllegalStateException("UI text input in progress");
        }
        if (checkDraftAdmission() != null) throw new IllegalStateException("Unavailable UI text draft");
        return buffer;
    }

    public Snapshot snapshot() {
        return snapshotOf(requireBuffer());
    }

    private Snapshot snapshotOf(TextEditBuffer draft) {
        var previous = snapshotCache;
        String text = draft.text();
        int anchor = draft.anchor(), caret = draft.caret();
        boolean undo = draft.canUndo(), redo = draft.canRedo();
        if (previous != null && previous.text() == text && previous.anchor() == anchor
                && previous.caret() == caret && previous.canUndo() == undo && previous.canRedo() == redo) {
            return previous;
        }
        boolean dirty = previous != null && previous.text() == text ? previous.dirty() : !acceptedText.equals(text);
        return snapshotCache = new Snapshot(text, anchor, caret, sourceRevision, dirty, undo, redo);
    }

    /** Samples an idle lease. A model conflict or permission change redacts and retires the draft. */
    UiTextEditorPresentation presentation(UiTextComposition composition, UiSettingBinding.Result result) {
        requireThread();
        if (presenting || committing || handlingInput || validatingLease || validatingDraft) return null;
        presenting = true;
        try {
            if (checkDraftAdmission() != null) return null;
            var draft = snapshotOf(buffer);
            var previous = presentationCache;
            if (previous != null && previous.draft() == draft && previous.composition() == composition
                    && previous.result() == result) return previous;
            return presentationCache = new UiTextEditorPresentation(draft, composition, result);
        } finally { presenting = false; }
    }

    boolean retired() { requireThread(); return leaseCurrent == null; }
    UiSettingBinding.Result terminalResult() { requireThread(); return terminalResult; }

    /** Syntax and representability only; the binding/model remains the final authority.
     * Numeric drafts may be incomplete while editing. Unchanged text reuses the parsed result. */
    public boolean proposalValid() {
        var draft = requireBuffer();
        var target = commitTarget;
        return target == null || target.codec() == UiTextDraftCodec.TEXT
                || decode(target, draft.text()) != null;
    }

    private UiSettingEditCommand.Value decode(CommitTarget target, String text) {
        if (decodedText != text) {
            decodedProposal = target.codec().decode(text);
            decodedText = text;
        }
        return decodedProposal;
    }

    public boolean insert(String text) {
        var draft = requireBuffer();
        if (text == null || text.length() > UiControlEvent.Text.MAX_UTF16_UNITS) return false;
        return draft.insert(text);
    }

    public boolean backspace() { return requireBuffer().backspace(); }
    public boolean delete() { return requireBuffer().delete(); }
    public boolean deleteWord(int direction) { return requireBuffer().deleteWord(direction); }
    public boolean undo() { return requireBuffer().undo(); }
    public boolean redo() { return requireBuffer().redo(); }
    public void selectAll() { requireBuffer().selectAll(); }
    public void select(int anchor, int caret) { requireBuffer().select(anchor, caret); }
    public void move(int position, boolean extend) { requireBuffer().move(position, extend); }
    public int previousCaret() { return requireBuffer().previousCaret(); }
    public int nextCaret() { return requireBuffer().nextCaret(); }
    public int wordBoundary(int position, int direction) { return requireBuffer().wordBoundary(position, direction); }

    /** Apply a geometry hit only to the exact sampled draft, with no intervening input. */
    Snapshot moveFromGeometry(Snapshot expected, int position, boolean extend, BooleanSupplier currentGeometry) {
        return selectFromGeometry(expected, position, extend, false, 1, null, currentGeometry);
    }

    /** Word/line selection shares the same guarded mutation as ordinary caret movement. */
    Snapshot selectFromGeometry(Snapshot expected, int position, boolean extend, boolean leadingAffinity,
            int clicks, TextEditBuffer.WordRange seed, BooleanSupplier currentGeometry) {
        requireThread();
        if (committing || handlingInput || presenting || validatingLease || validatingDraft) return null;
        handlingInput = true;
        try {
            if (!isOpen() || snapshotOf(buffer) != expected) return null;
            var draft = buffer;
            if (!currentGeometry.getAsBoolean() || buffer != draft || checkDraftAdmission() != null
                    || buffer != draft || snapshotOf(draft) != expected) return null;
            if (clicks == 3) buffer.selectAll();
            else if (clicks == 2) {
                var hit = buffer.wordRangeAt(position, leadingAffinity);
                buffer.selectWordRange(seed == null ? hit : seed, hit);
            } else buffer.move(position, extend);
            return snapshotOf(buffer);
        } finally { handlingInput = false; }
    }

    /** Physical keys never insert characters. Committed platform text is a separate ingress. */
    void acceptCommittedText(String text) {
        requireThread();
        if (committing || handlingInput || presenting || validatingLease || validatingDraft || text == null || text.isEmpty()
                || text.length() > UiControlEvent.Text.MAX_UTF16_UNITS) return;
        handlingInput = true;
        try {
            if (checkDraftAdmission() == null) buffer.insert(text);
        } finally { handlingInput = false; }
    }

    /**
     * Consumed by the host's exclusive native text route. A nonnull result is a terminal
     * command outcome (or a rejected commit); no committed text is returned to the host.
     * During platform preedit the host consumes physical keys without applying draft commands.
     */
    UiSettingBinding.Result handleKey(UiKeyboardEvent event, boolean composing,
            Predicate<String> copy, Supplier<String> paste) {
        requireThread();
        if (event == null || composing || committing || handlingInput || presenting || validatingLease || validatingDraft) return null;
        handlingInput = true;
        try {
            int modifiers = event.modifiers(), key = event.physicalKey();
            boolean shift = InputModifierMask.has(modifiers, InputModifierMask.SHIFT);
            boolean shortcut = InputModifierMask.has(modifiers, InputModifierMask.SHORTCUT);
            boolean alt = InputModifierMask.has(modifiers, InputModifierMask.ALT);
            if (alt) return null;
            boolean plain = !shortcut && !InputModifierMask.has(modifiers, InputModifierMask.CONTROL | InputModifierMask.SUPER);
            // Preserve explicit commit results and cancellation even if the draft became stale.
            if (plain && (key == InputKeys.ENTER || key == InputKeys.KP_ENTER || key == InputKeys.ESCAPE)) {
                if (event.repeat() || shift || !isOpen()) return null;
                if (key == InputKeys.ESCAPE) {
                    close();
                    return UiSettingBinding.Result.CANCELLED;
                }
                return commitTarget == null ? null : commitSettingInternal().result();
            }
            var rejected = checkDraftAdmission();
            if (rejected != null) return null;
            var draft = buffer;
            if (shortcut) {
                switch (event.shortcutKey()) {
                    case 'a' -> { if (!event.repeat()) draft.selectAll(); }
                    case 'c', 'x' -> {
                        if (!event.repeat() && draft.hasSelection()) {
                            boolean copied = copy.test(draft.selectedText());
                            boolean stillAdmitted = checkDraftAdmission() == null && buffer == draft;
                            if (copied && event.shortcutKey() == 'x' && stillAdmitted) {
                                draft.eraseSelection();
                            }
                        }
                    }
                    case 'v' -> {
                        if (!event.repeat()) {
                            String text = paste.get();
                            if (checkDraftAdmission() == null && buffer == draft && text != null
                                    && text.length() <= UiControlEvent.Text.MAX_UTF16_UNITS) draft.insert(text);
                        }
                    }
                    case 'z' -> { if (!event.repeat()) { if (shift) draft.redo(); else draft.undo(); } }
                    case 'y' -> { if (!event.repeat()) draft.redo(); }
                    case InputKeys.LEFT -> draft.move(draft.wordBoundary(draft.caret(), -1), shift);
                    case InputKeys.RIGHT -> draft.move(draft.wordBoundary(draft.caret(), 1), shift);
                    case InputKeys.BACKSPACE -> draft.deleteWord(-1);
                    case InputKeys.DELETE -> draft.deleteWord(1);
                    case InputKeys.HOME -> draft.move(0, shift);
                    case InputKeys.END -> draft.move(draft.text().length(), shift);
                    default -> { }
                }
                return null;
            }
            if (InputModifierMask.has(modifiers, InputModifierMask.CONTROL | InputModifierMask.SUPER)) return null;
            switch (key) {
                case InputKeys.BACKSPACE -> draft.backspace();
                case InputKeys.DELETE -> draft.delete();
                case InputKeys.LEFT -> draft.move(!shift && draft.hasSelection()
                        ? draft.selectionStart() : draft.previousCaret(), shift);
                case InputKeys.RIGHT -> draft.move(!shift && draft.hasSelection()
                        ? draft.selectionEnd() : draft.nextCaret(), shift);
                case InputKeys.HOME -> draft.move(0, shift);
                case InputKeys.END -> draft.move(draft.text().length(), shift);
                default -> { }
            }
            return null;
        } finally { handlingInput = false; }
    }

    /** Authoritative read-back from a still-current native lease, not the submitted proposal. */
    public record Accepted(String text, long revision) {
        @Override public String toString() { return "UiTextEditorSession.Accepted"; }
    }

    /** attempted is true when the binding was called, not a guarantee of command consumption.
     * A clean accepted draft returns COMMITTED with attempted=false. A missing read-back after
     * COMMITTED or FAILED means the authoritative value could not be safely disclosed. */
    public record CommitResult(UiSettingBinding.Result result, boolean attempted, Accepted accepted) { }

    /**
     * One explicit native Apply at the captured source revision. BUSY and INVALID leave the
     * draft available for a new explicit attempt; all other outcomes retire this session.
     * An exception or FAILED is never automatically retried. A synchronous observer may
     * retire the lease during the setter; the already admitted write is not rolled back.
     */
    public CommitResult commitSetting() {
        requireThread();
        if (handlingInput || presenting || validatingDraft || validatingLease) return new CommitResult(UiSettingBinding.Result.BUSY, false, null);
        return commitSettingInternal();
    }

    private CommitResult commitSettingInternal() {
        if (committing || validatingLease || validatingDraft) return new CommitResult(UiSettingBinding.Result.BUSY, false, null);
        if (!isOpen()) return new CommitResult(UiSettingBinding.Result.UNAVAILABLE, false, null);
        var target = commitTarget;
        if (target == null) throw new IllegalStateException("UI text editor has no setting binding");
        committing = true;
        try {
            var before = target.binding().read();
            if (!isOpen()) return finish(UiSettingBinding.Result.CANCELLED, false, null);
            if (before == null) return finish(UiSettingBinding.Result.UNAVAILABLE, false, null);
            if (!before.writable()) return finish(UiSettingBinding.Result.READ_ONLY, false, null);
            if (before.revision() != sourceRevision || !target.acceptedValue().equals(before.committed())) {
                return finish(UiSettingBinding.Result.STALE, false, null);
            }
            if (before.editing()) return new CommitResult(UiSettingBinding.Result.BUSY, false, null);
            String proposal = buffer.text();
            if (acceptedText.equals(proposal)) {
                return finish(UiSettingBinding.Result.COMMITTED, false, new Accepted(acceptedText, before.revision()));
            }
            var operand = decode(target, proposal);
            if (operand == null) return new CommitResult(UiSettingBinding.Result.INVALID, false, null);
            var result = target.binding().applyMountedActivation(target.registry(), target.capture(),
                    target.origin(), target.reference(), sourceRevision, operand,
                    () -> committing && commitTarget == target && isOpen());
            if ((result == UiSettingBinding.Result.BUSY || result == UiSettingBinding.Result.INVALID) && isOpen()) {
                return new CommitResult(result, true, null);
            }
            Accepted accepted = null;
            if ((result == UiSettingBinding.Result.COMMITTED || result == UiSettingBinding.Result.FAILED) && isOpen()) {
                var after = target.binding().read();
                if (after != null && isOpen()) {
                    String normalized = target.codec().format(after.committed());
                    if (normalized != null) accepted = new Accepted(normalized, after.revision());
                }
            }
            return finish(result, true, accepted);
        } catch (RuntimeException | Error failure) {
            terminalResult = UiSettingBinding.Result.FAILED;
            close();
            throw failure;
        } finally { committing = false; }
    }

    private CommitResult finish(UiSettingBinding.Result result, boolean attempted, Accepted accepted) {
        terminalResult = result;
        close();
        return new CommitResult(result, attempted, accepted);
    }

    /** Drops the draft without committing. A cancelled session cannot be reopened. */
    @Override public void close() {
        requireThread();
        if (terminalResult == null) terminalResult = UiSettingBinding.Result.CANCELLED;
        leaseCurrent = null;
        commitTarget = null;
        var draft = buffer;
        buffer = null;
        acceptedText = null;
        decodedText = null;
        decodedProposal = null;
        snapshotCache = null;
        presentationCache = null;
        if (draft != null) draft.discardHistory();
    }

    private void requireThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI text editor outside owner thread");
    }
}
