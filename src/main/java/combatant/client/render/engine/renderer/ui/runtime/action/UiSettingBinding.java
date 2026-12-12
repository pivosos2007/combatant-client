/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.BooleanMapValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.runtime.OwnerScope;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Owner-thread edit of an H02 configuration value. A preview is an immutable proposal,
 * not a model write. ConfigValue.set remains the sole normalization and publication boundary.
 */
public final class UiSettingBinding<T> implements AutoCloseable {
    public enum Result {
        PREVIEWED, COMMITTED, CANCELLED, STALE, UNAVAILABLE, READ_ONLY, INVALID, NO_PREVIEW, FAILED,
        BEGUN, OUT_OF_ORDER, BUSY
    }

    private static final AtomicLong NEXT_BINDING_ID = new AtomicLong();

    private static long nextBindingId() {
        long id = NEXT_BINDING_ID.incrementAndGet();
        if (id <= 0L) throw new IllegalStateException("UI setting binding ID exhausted");
        return id;
    }

    /** An opaque, binding-local edit identity; never reusable after completion or replacement. */
    public static final class Edit {
        private final long revision;
        private long commandId;
        private Edit(long revision) { this.revision = revision; }
        public long revision() { return revision; }
    }

    /** The display value may be an unnormalized proposal; committed is always read from H02. */
    public record View<T>(long revision, T committed, T display, boolean editing, boolean writable) { }

    /** Immutable projection of the current setting view, without the native edit handle. */
    public record CommandView<T>(long bindingId, long acceptedThrough, long editId, View<T> value,
                                 Map<String, String> optionAccess) { }

    /** Stable machine codes for presentation/i18n; never an authorization token. */
    public enum OptionAccess { WRITABLE, MODEL_READ_ONLY, HOST_READ_ONLY, GROUP_READ_ONLY, UNAVAILABLE }

    private final Thread thread = Thread.currentThread();
    private final long bindingId = nextBindingId();
    private long acceptedThrough;
    private boolean executingCommand;
    private UiSettingEditCommand dispatchingCommand;
    private Predicate<UiSettingEditCommand> activeCommandAdmission;
    private UiSettingEditCommand.Reply dispatchedReply;
    private final Codec<T> codec;
    private OwnerScope owner;
    private ConfigValue<T> source;
    private BooleanSupplier available;
    private BooleanSupplier writable;
    private AutoCloseable subscription;
    private Edit active;
    private T draft;
    private boolean checking;
    private boolean committing;
    private Map<String, String> projectedOptions;

    private enum Access { UNAVAILABLE, READ_ONLY, WRITABLE }

    private UiSettingBinding(OwnerScope owner, ConfigValue<T> source, Codec<T> codec,
                             BooleanSupplier available, BooleanSupplier writable) {
        this.owner = owner;
        this.source = source;
        this.codec = codec;
        this.available = available;
        this.writable = writable;
        subscription = source.subscribe(ignored -> {
            checkThread();
            if (active != null && active.revision != source.revision()) clearEdit();
        });
    }

    /**
     * Mount once per control lifetime, on the model owner thread. The availability predicate must
     * enforce host visibility/permission constraints; the writable predicate is checked on every
     * edit operation. Sensitive values are always unavailable. Predicates are owner-thread reads.
     * This entry point admits only immutable scalar types.
     */
    public static <T> UiSettingBinding<T> open(OwnerScope owner, ConfigValue<T> source, Class<T> type,
                                               BooleanSupplier available, BooleanSupplier writable) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        if (type != Boolean.class && type != String.class && type != Integer.class && type != Long.class
                && type != Float.class && type != Double.class) {
            throw new IllegalArgumentException("Unsupported setting scalar type");
        }
        return owner.own(new UiSettingBinding<>(owner, source, new ScalarCodec<>(type), available, writable));
    }

    /**
     * Mounts a whole-group transaction. Availability covers ALL options, including read-only
     * ones. The host authorizes each changed option in addition to the model's own constraints.
     * Option predicates are owner-thread reads and are checked again at commit.
     */
    public static UiSettingBinding<Map<String, Boolean>> openBooleanGroup(OwnerScope owner,
            BooleanMapValue source, BooleanSupplier available, BooleanSupplier writable,
            Predicate<String> optionWritable) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(optionWritable);
        if (!source.supportsAtomicUiEdits()) {
            throw new IllegalArgumentException("Group model does not support atomic UI edits");
        }
        return owner.own(new UiSettingBinding<>(owner, source, new GroupCodec(optionWritable), available, writable));
    }

    /** Null denotes an unavailable value; neither a committed value nor a draft escapes that state. */
    public View<T> read() {
        checkThread();
        Access access = access();
        if (access == Access.UNAVAILABLE) return null;
        ConfigValue<T> model = source;
        long revision = model.revision();
        T committed = model.get();
        if (!codec.valid(committed)) { clearEdit(); return null; }
        if (active != null && active.revision != revision) clearEdit();
        return new View<>(revision, committed, draft != null ? draft : committed, active != null, access == Access.WRITABLE);
    }

    /** Starts a new edit at the displayed model revision; supersedes an earlier local edit. */
    public Edit begin(long expectedRevision) {
        checkThread();
        return start(expectedRevision) == Result.BEGUN ? active : null;
    }

    private Result start(long expectedRevision) {
        if (committing || checking) return Result.BUSY;
        Access access = access();
        if (access == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (access == Access.READ_ONLY) return Result.READ_ONLY;
        if (source.revision() != expectedRevision) return Result.STALE;
        if (!codec.valid(source.get())) return Result.INVALID;
        clearEdit();
        active = new Edit(expectedRevision);
        return Result.BEGUN;
    }

    /** The owner exposes this detached setting projection through its existing typed source. */
    public CommandView<T> readCommands() {
        return readCommandView(false);
    }

    /** Presentation-only eligibility snapshot. Command admission never scans unchanged options. */
    public CommandView<T> readProjectedCommands() {
        return readCommandView(true);
    }

    private CommandView<T> readCommandView(boolean projectOptions) {
        View<T> value = read();
        if (value == null) {
            projectedOptions = null;
            return null;
        }
        Map<String, String> options = null;
        long sequence = acceptedThrough;
        Edit edit = active;
        if (projectOptions && codec.hasOptionPolicy()) {
            var model = source;
            var scope = owner;
            T observedDraft = draft;
            checking = true;
            try {
                options = projectOptions(model, scope, value, edit, observedDraft, sequence);
            } catch (RuntimeException failure) {
                scope.reportFailure("ui-setting-option-projection", failure);
            } finally {
                checking = false;
            }
            // Every owner predicate may synchronously invalidate the sampled view. Recheck
            // whole-group access after evaluating member policies, before publishing any keys.
            if (options == null || !projectionCurrent(model, scope, value, edit, observedDraft, sequence)
                    || access() != (value.writable() ? Access.WRITABLE : Access.READ_ONLY)
                    || !projectionCurrent(model, scope, value, edit, observedDraft, sequence)) {
                projectedOptions = null;
                return null;
            }
            projectedOptions = options;
        }
        return new CommandView<>(bindingId, sequence, edit == null ? 0L : edit.commandId, value, options);
    }

    private boolean projectionCurrent(ConfigValue<T> model, OwnerScope scope, View<T> value,
            Edit edit, T observedDraft, long sequence) {
        return source == model && owner == scope && !scope.isClosed() && !model.isSensitive()
                && model.revision() == value.revision() && model.get() == value.committed()
                && active == edit && draft == observedDraft && acceptedThrough == sequence;
    }

    /** Compare in declaration order. Allocate a replacement map only at the first changed
     * status/key (or a shorter shape); keep the exact immutable identity on stable reads. */
    private Map<String, String> projectOptions(ConfigValue<T> model, OwnerScope scope, View<T> value,
            Edit edit, T observedDraft, long sequence) {
        var before = projectedOptions;
        var prior = before == null ? Collections.<Map.Entry<String, String>>emptyIterator()
                : before.entrySet().iterator();
        LinkedHashMap<String, String> changed = null;
        int matched = 0;
        for (String key : codec.optionKeys(value.committed())) {
            if (!projectionCurrent(model, scope, value, edit, observedDraft, sequence)) return null;
            String status = codec.optionAccess(model, key, value.writable()).name();
            if (changed == null) {
                var previous = prior.hasNext() ? prior.next() : null;
                if (previous != null && previous.getKey().equals(key) && previous.getValue().equals(status)) {
                    matched++;
                    continue;
                }
                changed = optionPrefix(before, matched);
            }
            changed.put(key, status);
        }
        if (changed == null && prior.hasNext()) changed = optionPrefix(before, matched);
        return changed == null ? (before == null ? Map.of() : before) : Collections.unmodifiableMap(changed);
    }

    private static LinkedHashMap<String, String> optionPrefix(Map<String, String> before, int count) {
        var next = new LinkedHashMap<String, String>();
        if (count != 0) {
            var entries = before.entrySet().iterator();
            for (int i = 0; i < count; i++) {
                var entry = entries.next();
                next.put(entry.getKey(), entry.getValue());
            }
        }
        return next;
    }

    /**
     * Executes one ordered command on the model owner. Only the exact next sequence is admitted.
     * A command for another binding, a gap/replay or a reentrant command cannot change the edit.
     * Once admitted, even a rejected operation consumes its sequence before invoking user code.
     * No separate queue or script-owned mutable state is introduced here.
     */
    public UiSettingEditCommand.Reply execute(UiSettingEditCommand command) {
        checkThread();
        Objects.requireNonNull(command);
        if (command.bindingId() != bindingId) {
            return new UiSettingEditCommand.Reply(command.bindingId(), command.sequence(), 0L, Result.STALE, 0L);
        }
        if (executingCommand || checking || committing) return reply(command, Result.BUSY, 0L);
        if (source == null) return reply(command, Result.UNAVAILABLE, 0L);
        if (acceptedThrough == Long.MAX_VALUE || command.sequence() != acceptedThrough + 1L) {
            return reply(command, Result.OUT_OF_ORDER, 0L);
        }
        acceptedThrough = command.sequence();
        executingCommand = true;
        try {
            Result result = switch (command) {
                case UiSettingEditCommand.Begin begin -> {
                    Result started = start(begin.expectedRevision());
                    if (started == Result.BEGUN) active.commandId = begin.sequence();
                    yield started;
                }
                case UiSettingEditCommand.Preview proposal -> {
                    Edit edit = commandEdit(proposal.editId());
                    yield edit == null ? Result.STALE : preview(edit, codec.decode(proposal.value()));
                }
                case UiSettingEditCommand.Commit commit -> commit(commandEdit(commit.editId()));
                case UiSettingEditCommand.Cancel cancel -> cancel(commandEdit(cancel.editId()));
                case UiSettingEditCommand.Apply apply -> applyAtomic(apply.expectedRevision(), codec.decode(apply.value()));
            };
            return reply(command, result, result == Result.BEGUN ? command.sequence() : 0L);
        } finally {
            executingCommand = false;
        }
    }

    /** Executes an atomic activation through the current native capture, without a V8 callback.
     * The same ordered Apply and final permission fence are used by both authoring paths. */
    public Result applyMountedActivation(UiActionRegistry registry, UiActionRegistry.CapturedAction capture,
            UiNode origin, String reference, long expectedRevision, UiSettingEditCommand.Value proposal) {
        checkThread();
        if (executingCommand || checking || committing || activeCommandAdmission != null) return Result.BUSY;
        if (source == null || acceptedThrough == Long.MAX_VALUE) return Result.UNAVAILABLE;
        Predicate<UiSettingEditCommand> admitted = ignored -> registry.isCurrent(capture, origin)
                && reference.equals(origin.events().get("click"));
        if (!admitted.test(null)) return Result.STALE;
        activeCommandAdmission = admitted;
        try {
            return execute(new UiSettingEditCommand.Apply(bindingId, acceptedThrough + 1L,
                    expectedRevision, proposal)).result();
        } finally { activeCommandAdmission = null; }
    }

    /**
     * Mount once, using the existing lexical registry and the exact component owner. The
     * boolean action result means consumed, not committed; the detached reply carries the
     * semantic status. Retire/rebind through the ordinary registration scope. A reply is
     * not delivered to an owner retired synchronously by the operation.
     */
    public void registerMountedCommands(UiActionRegistry registry, UiComponentIdentity component,
                                        String name, Consumer<UiSettingEditCommand.Reply> replies) {
        registerMountedCommands(registry, component, name, replies, null, null);
    }

    /**
     * Mounts one registration for both a native input event and its eventual detached command.
     * Captured gestures and the worker's command therefore share one retirement identity.
     * The input handler admits work only; model mutation remains in the command branch.
     */
    public <E> void registerMountedCommands(UiActionRegistry registry, UiComponentIdentity component,
            String name, Consumer<UiSettingEditCommand.Reply> replies, Class<E> inputType,
            UiActionRegistry.TypedAction<E> input) {
        registerMountedCommands(registry, component, name, replies, inputType, input, null);
    }

    /** Guarded delivery for asynchronous control routes. The guard runs immediately before
     * command execution and may refuse a cancelled input without advancing the sequence. */
    public <E> void registerMountedCommands(UiActionRegistry registry, UiComponentIdentity component,
            String name, Consumer<UiSettingEditCommand.Reply> replies, Class<E> inputType,
            UiActionRegistry.TypedAction<E> input, Predicate<UiSettingEditCommand> commandAdmission) {
        registerMountedCommands(registry, component, name, replies, inputType, input, commandAdmission,
                ref -> ref.argument().isEmpty());
    }

    /** A composite presentation may explicitly authorize bounded action arguments on the same slot. */
    public <E> void registerMountedCommands(UiActionRegistry registry, UiComponentIdentity component,
            String name, Consumer<UiSettingEditCommand.Reply> replies, Class<E> inputType,
            UiActionRegistry.TypedAction<E> input, Predicate<UiSettingEditCommand> commandAdmission,
            Predicate<UiActionRef> referenceAdmission) {
        checkThread();
        Objects.requireNonNull(referenceAdmission);
        Objects.requireNonNull(registry);
        Objects.requireNonNull(component);
        Objects.requireNonNull(replies);
        if ((inputType == null) != (input == null)
                || inputType != null && (inputType.isAssignableFrom(UiSettingEditCommand.class)
                    || UiSettingEditCommand.class.isAssignableFrom(inputType))) {
            throw new IllegalArgumentException("Distinct native input event type required");
        }
        OwnerScope scope = owner;
        if (scope == null || !scope.isActive() || component.owner() != scope) {
            throw new IllegalArgumentException("Setting edit commands require the exact mounted component owner");
        }
        var registration = registry.scoped(scope);
        UiActionRegistry.TypedAction<UiSettingEditCommand> deliver = (context, command) -> {
            if (commandAdmission != null && (dispatchingCommand != command || !commandAdmission.test(command))) return false;
            UiSettingEditCommand.Reply reply;
            var previousAdmission = activeCommandAdmission;
            if (commandAdmission != null) activeCommandAdmission = commandAdmission;
            try {
                reply = execute(command);
            } finally {
                activeCommandAdmission = previousAdmission;
            }
            if (scope.isActive()) {
                if (dispatchingCommand == command && dispatchedReply == null) dispatchedReply = reply;
                replies.accept(reply);
            }
            return true;
        };
        if (inputType == null) {
            registration.registerMounted(component, name, UiSettingEditCommand.class,
                    referenceAdmission, deliver);
        } else {
            registration.registerMounted(component, name, Object.class,
                    referenceAdmission, (context, event) -> {
                        if (event instanceof UiSettingEditCommand command) return deliver.run(context, command);
                        return inputType.isInstance(event) && input.run(context, inputType.cast(event));
                    });
        }
    }

    /** Returns the semantic receipt of this exact captured registration, not its consumed flag. */
    public UiSettingEditCommand.Reply dispatchMountedCommand(UiActionRegistry registry,
            UiActionRegistry.CapturedAction capture, UiNode origin, UiSettingEditCommand command) {
        checkThread();
        Objects.requireNonNull(command);
        if (dispatchingCommand != null || command.bindingId() != bindingId || owner == null) return null;
        dispatchingCommand = command;
        try {
            if (!registry.dispatchCaptured(capture, new UiActionContext(origin, null, command))) return null;
            return owner != null && owner.isActive() ? dispatchedReply : null;
        } finally {
            dispatchingCommand = null;
            dispatchedReply = null;
        }
    }

    /** Abandons only the observed detached draft; never advances the command sequence. */
    public void abandonCommands(long observedSequence, long observedEditId) {
        checkThread();
        if (!executingCommand && !committing && !checking && acceptedThrough == observedSequence
                && commandEdit(observedEditId) != null) clearEdit();
    }

    private UiSettingEditCommand.Reply reply(UiSettingEditCommand command, Result result, long editId) {
        return new UiSettingEditCommand.Reply(bindingId, command.sequence(), acceptedThrough, result, editId);
    }

    private Edit commandEdit(long id) {
        return id > 0L && active != null && active.commandId == id ? active : null;
    }

    private interface Codec<T> {
        boolean valid(T value);
        T decode(UiSettingEditCommand.Value value);
        default T prepare(T proposal, T committed) { return valid(proposal) ? proposal : null; }
        default boolean hasOptionPolicy() { return false; }
        default Set<String> optionKeys(T committed) { return Set.of(); }
        default OptionAccess optionAccess(ConfigValue<T> model, String key, boolean writable) {
            return OptionAccess.UNAVAILABLE;
        }
        default boolean permits(ConfigValue<T> model, T proposal, T committed) { return true; }
    }

    private record ScalarCodec<T>(Class<T> type) implements Codec<T> {
        @Override public boolean valid(T value) {
            return type.isInstance(value)
                    && (!(value instanceof Float f) || Float.isFinite(f))
                    && (!(value instanceof Double d) || Double.isFinite(d))
                    && (!(value instanceof String text) || text.length() <= UiSettingEditCommand.MAX_TEXT_UNITS);
        }

        @Override public T decode(UiSettingEditCommand.Value value) {
            return switch (value) {
                case null -> null;
                case UiSettingEditCommand.Bool v -> type == Boolean.class ? type.cast(v.value()) : null;
                case UiSettingEditCommand.Int32 v -> type == Integer.class ? type.cast(v.value()) : null;
                case UiSettingEditCommand.Int64 v -> type == Long.class ? type.cast(v.value()) : null;
                case UiSettingEditCommand.Float32 v -> type == Float.class ? type.cast(v.value()) : null;
                case UiSettingEditCommand.Float64 v -> type == Double.class ? type.cast(v.value()) : null;
                case UiSettingEditCommand.Text v -> type == String.class && v.value() != null
                        && v.value().length() <= UiSettingEditCommand.MAX_TEXT_UNITS ? type.cast(v.value()) : null;
                case UiSettingEditCommand.BooleanGroup ignored -> null;
            };
        }
    }

    private record GroupCodec(Predicate<String> optionWritable) implements Codec<Map<String, Boolean>> {

        @Override public boolean valid(Map<String, Boolean> value) {
            return UiSettingEditCommand.BooleanGroup.valid(value);
        }

        @Override public Map<String, Boolean> decode(UiSettingEditCommand.Value value) {
            return value instanceof UiSettingEditCommand.BooleanGroup group ? group.values() : null;
        }

        @Override public Map<String, Boolean> prepare(Map<String, Boolean> proposal, Map<String, Boolean> committed) {
            if (!valid(proposal) || !valid(committed) || !committed.keySet().equals(proposal.keySet())) return null;
            // Preserve model declaration order. Script/native proposals cannot introduce, remove or reorder options.
            var next = new LinkedHashMap<String, Boolean>(committed.size());
            for (String key : committed.keySet()) next.put(key, proposal.get(key));
            return Collections.unmodifiableMap(next);
        }

        @Override public boolean hasOptionPolicy() { return true; }
        @Override public Set<String> optionKeys(Map<String, Boolean> committed) { return committed.keySet(); }

        @Override public OptionAccess optionAccess(ConfigValue<Map<String, Boolean>> model, String key, boolean writable) {
            if (!writable) return OptionAccess.GROUP_READ_ONLY;
            if (!(model instanceof BooleanMapValue group) || !group.isOptionWritable(key)) return OptionAccess.MODEL_READ_ONLY;
            return optionWritable.test(key) ? OptionAccess.WRITABLE : OptionAccess.HOST_READ_ONLY;
        }

        @Override public boolean permits(ConfigValue<Map<String, Boolean>> model,
                Map<String, Boolean> proposal, Map<String, Boolean> committed) {
            if (!(model instanceof BooleanMapValue) || !committed.keySet().equals(proposal.keySet())) return false;
            for (var entry : committed.entrySet()) {
                String key = entry.getKey();
                if (!Objects.equals(entry.getValue(), proposal.get(key))
                        && optionAccess(model, key, true) != OptionAccess.WRITABLE) return false;
            }
            return true;
        }
    }

    /** Checks changed-option permissions without allowing reentrant commands. Scalar edits
     * keep their existing path; only explicit groups invoke the option policy. */
    private Result proposalPermission(Edit edit, long revision, T proposal) {
        if (!codec.hasOptionPolicy() || proposal == null) return null;
        var model = source;
        var scope = owner;
        if (model == null || scope == null || active != edit || model.revision() != revision) return Result.STALE;
        boolean permitted = false;
        checking = true;
        try {
            permitted = codec.permits(model, proposal, model.get());
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-option-permission", failure);
        } finally {
            checking = false;
        }
        if (source != model || owner != scope || active != edit || model.revision() != revision) return Result.STALE;
        Access current = access();
        if (current == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (current == Access.READ_ONLY) return Result.READ_ONLY;
        if (source != model || owner != scope || active != edit || model.revision() != revision) return Result.STALE;
        return permitted ? null : Result.READ_ONLY;
    }

    /** A rejected proposal clears the prior draft, preventing an accidental commit of an older input. */
    public Result preview(Edit edit, T value) {
        checkThread();
        Result rejected = checkEdit(edit);
        if (rejected != null) return rejected;
        draft = null;
        T proposed = codec.prepare(value, source.get());
        if (active != edit || source == null || source.revision() != edit.revision) return Result.STALE;
        Result denied = proposalPermission(edit, edit.revision, proposed);
        if (denied != null) return denied;
        draft = proposed;
        return draft == null ? Result.INVALID : Result.PREVIEWED;
    }

    /**
     * Consumes the edit before invoking the model setter. Read again after COMMITTED or FAILED:
     * normalization and synchronous model observers may change the resulting value. No retry or rollback.
     */
    public Result commit(Edit edit) {
        checkThread();
        Result rejected = checkEdit(edit);
        if (rejected != null) return rejected;
        return writeProposal(edit, edit.revision, draft, Result.NO_PREVIEW);
    }

    /** A single activation may replace a complete scalar/group value but cannot steal an edit
     * owned by another gesture. Validation and the final permission fence precede the sole setter. */
    private Result applyAtomic(long expectedRevision, T value) {
        if (active != null) return Result.STALE;
        Access access = access();
        if (access == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (access == Access.READ_ONLY) return Result.READ_ONLY;
        if (active != null || source.revision() != expectedRevision) return Result.STALE;
        T committed = source.get();
        if (!codec.valid(committed)) return Result.INVALID;
        T proposed = codec.prepare(value, committed);
        return writeProposal(null, expectedRevision, proposed, Result.INVALID);
    }

    private Result writeProposal(Edit edit, long revision, T proposed, Result absent) {
        Result denied = proposalPermission(edit, revision, proposed);
        if (denied != null) {
            if (edit != null && active == edit) clearEdit();
            return denied;
        }
        // Access predicates may synchronously cancel the route after mounted dispatch admitted
        // the command. Recheck at the write boundary, before consuming the preview or calling set.
        if (activeCommandAdmission != null && !activeCommandAdmission.test(dispatchingCommand)) {
            if (edit != null && active == edit) clearEdit();
            return Result.CANCELLED;
        }
        // The admission callback itself can retire or invalidate the current edit.
        if (active != edit || source == null || owner == null || source.revision() != revision
                || edit != null && draft != proposed) {
            return Result.STALE;
        }
        if (owner.isClosed() || source.isSensitive()) {
            clearEdit();
            return Result.UNAVAILABLE;
        }
        clearEdit();
        if (proposed == null) return absent;
        ConfigValue<T> model = source;
        OwnerScope scope = owner;
        committing = true;
        try {
            model.set(proposed);
            return Result.COMMITTED;
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-commit", failure);
            return Result.FAILED;
        } finally {
            committing = false;
        }
    }

    public Result cancel(Edit edit) {
        checkThread();
        if (edit == null || active != edit) return Result.STALE;
        clearEdit();
        return Result.CANCELLED;
    }

    private Result checkEdit(Edit edit) {
        if (committing || edit == null || active != edit) return Result.STALE;
        Access access = access();
        if (access == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (access == Access.READ_ONLY) return Result.READ_ONLY;
        // Availability may synchronously invalidate or retire this edit.
        if (active != edit) return Result.STALE;
        if (source.revision() != edit.revision) {
            clearEdit();
            return Result.STALE;
        }
        return null;
    }

    private Access access() {
        if (checking) return Access.UNAVAILABLE;
        OwnerScope scope = owner;
        ConfigValue<T> model = source;
        if (scope == null || model == null) return Access.UNAVAILABLE;
        checking = true;
        Access access = Access.UNAVAILABLE;
        try {
            if (scope.isActive() && owner == scope && !model.isSensitive() && available.getAsBoolean()
                    && owner == scope && !model.isSensitive()) {
                boolean canWrite = writable.getAsBoolean();
                if (owner == scope && scope.isActive() && owner == scope && !scope.isClosed() && !model.isSensitive()) {
                    access = canWrite ? Access.WRITABLE : Access.READ_ONLY;
                }
            }
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-availability", failure);
        } finally {
            checking = false;
            if (access != Access.WRITABLE) clearEdit();
            if (access == Access.UNAVAILABLE) projectedOptions = null;
        }
        return access;
    }

    private void clearEdit() {
        active = null;
        draft = null;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Setting binding owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (source == null) return;
        clearEdit();
        AutoCloseable listener = subscription;
        subscription = null;
        source = null;
        owner = null;
        available = null;
        writable = null;
        projectedOptions = null;
        try { listener.close(); }
        catch (RuntimeException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalStateException("Setting subscription close failed", failure); }
    }
}
