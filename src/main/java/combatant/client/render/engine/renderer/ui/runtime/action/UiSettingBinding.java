/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ColorValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.GradientValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.SetValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Owner-thread edit of an H02 configuration value. A preview is an immutable proposal,
 * not a model write. The model's authoritative replacement method is the sole publication boundary.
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
    private Codec<T> codec;
    private OwnerScope owner;
    private Model<T> source;
    private BooleanSupplier available;
    private BooleanSupplier writable;
    private AutoCloseable subscription;
    private Edit active;
    private T draft;
    private boolean checking;
    private boolean committing;
    private MutationResult lastMutationResult;
    private Map<String, String> projectedOptions;

    /** Last model {@link MutationResult} observed by a write attempt, cleared on begin/close. */
    public MutationResult lastMutationResult() {
        checkThread();
        return lastMutationResult;
    }

    private enum Access { UNAVAILABLE, READ_ONLY, WRITABLE }

    private UiSettingBinding(OwnerScope owner, ConfigValue<T> source, Codec<T> codec,
                             BooleanSupplier available, BooleanSupplier writable) {
        this(owner, new DirectModel<>(source), codec, available, writable);
    }

    private UiSettingBinding(OwnerScope owner, Model<T> source, Codec<T> codec,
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

    public static boolean supportsColorModel(ConfigValue<?> model) {
        return ColorValue.supportsAtomicEdits(model);
    }
    /** Multi-selection models admitted by {@link #openBooleanGroup}. */
    public static boolean supportsBooleanGroupModel(ConfigValue model) {
        return model instanceof OptionGroupValue group && group.supportsAtomicUiEdits();
    }

    /** Mounts one atomic color edit, with alpha constrained by the exact model type. */
    public static UiSettingBinding<String> openColor(OwnerScope owner, ConfigValue<String> source,
            BooleanSupplier available, BooleanSupplier writable) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        if (!supportsColorModel(source)) throw new IllegalArgumentException("Unsupported color model");
        return owner.own(new UiSettingBinding<>(owner, source, new ColorCodec(source instanceof RGBAColorValue),
                available, writable));
    }

    /** The host policy authorizes the complete ordered replacement on the owner thread.
     * Both lists are immutable canonical snapshots; the policy is checked at preview and commit. */
    public static UiSettingBinding<Set<String>> openItemIds(OwnerScope owner, ItemIdSetValue source,
            BooleanSupplier available, BooleanSupplier writable,
            BiPredicate<List<String>, List<String>> proposalAllowed) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(proposalAllowed);
        if (source == null || source.getClass() != ItemIdSetValue.class) {
            throw new IllegalArgumentException("Unsupported item ID list model");
        }
        return owner.own(new UiSettingBinding<>(owner, source, new OrderedStringsCodec(ItemIdSetValue::canonicalId, proposalAllowed), available, writable));
    }

    /**
     * Mounts an exact-string list. Unlike item IDs, text entries are never trimmed, lowercased
     * or rewritten by the codec. The host policy validates the complete ordered proposal.
     */
    public static UiSettingBinding<Set<String>> openTextList(OwnerScope owner, SetValue source,
            BooleanSupplier available, BooleanSupplier writable,
            BiPredicate<List<String>, List<String>> proposalAllowed) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(proposalAllowed);
        if (source == null || !source.supportsAtomicUiEdits()) {
            throw new IllegalArgumentException("Unsupported text list model");
        }
        return owner.own(new UiSettingBinding<>(owner, source,
                new OrderedStringsCodec(UnaryOperator.identity(), proposalAllowed), available, writable));
    }

    /** Mounts one whole ordered rule transaction. The policy receives immutable, ordered before/after
     * maps and must authorize membership, order and all changed fields, at preview and commit. */
    public static UiSettingBinding<Map<String, Rule>> openCooldownRules(OwnerScope owner,
            ItemCooldownRulesValue source, BooleanSupplier available, BooleanSupplier writable,
            BiPredicate<Map<String, Rule>, Map<String, Rule>> proposalAllowed) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(proposalAllowed);
        return owner.own(new UiSettingBinding<>(owner, source, new CooldownRulesCodec(proposalAllowed),
                available, writable));
    }

    /** Complete gradient transactions, with capabilities enforced by the model and a mandatory
     * native whole-proposal policy. No stop-specific setter or secondary state authority. */
    public static UiSettingBinding<GradientValue.Spec> openGradient(OwnerScope owner, GradientValue source,
            BooleanSupplier available, BooleanSupplier writable,
            BiPredicate<GradientValue.Spec, GradientValue.Spec> proposalAllowed) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(proposalAllowed);
        return owner.own(new UiSettingBinding<>(owner, source,
                new GradientCodec(source.constraints(), proposalAllowed), available, writable));
    }

    /** Whole color-list replacement with a fence covering both the list and its fallback revision.
     * The owner policy sees immutable ordered before/after entries, never a partial mutation. */
    public static UiSettingBinding<List<ColorListValue.ColorEntry>> openColorList(OwnerScope owner,
            ColorListValue source, BooleanSupplier available, BooleanSupplier writable,
            BiPredicate<List<ColorListValue.ColorEntry>, List<ColorListValue.ColorEntry>> proposalAllowed) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(proposalAllowed);
        var fallback = source.editorFallbackModel();
        if (fallback == null) throw new IllegalArgumentException("Unsupported color-list fallback model");
        return owner.own(new UiSettingBinding<>(owner, new ColorListModel(source, fallback),
                new ColorListCodec(proposalAllowed), available, writable));
    }

    /**
     * Mounts a whole-group transaction. Availability covers ALL options, including read-only
     * ones. The host authorizes each changed option in addition to the model's own constraints.
     * Option predicates are owner-thread reads and are checked again at commit.
     */
    public static UiSettingBinding<Map<String, Boolean>> openBooleanGroup(OwnerScope owner,
            ConfigValue source, BooleanSupplier available, BooleanSupplier writable,
            Predicate<String> optionWritable) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        Objects.requireNonNull(optionWritable);
        if (!supportsBooleanGroupModel(source)) {
            throw new IllegalArgumentException("Group model does not support atomic UI edits");
        }
        return owner.own(new UiSettingBinding<>(owner, new OptionGroupScriptModel((OptionGroupValue) source),
                new GroupCodec(optionWritable), available, writable));
    }

    /** Null denotes an unavailable value; neither a committed value nor a draft escapes that state. */
    public View<T> read() {
        checkThread();
        Access access = access();
        if (access == Access.UNAVAILABLE) return null;
        Model<T> model = source;
        OwnerScope scope = owner;
        Codec<T> encoder = codec;
        long revision = model.revision();
        T committed = sampleModel(model);
        if (!sampleCurrent(model, scope, revision)) {
            clearEdit();
            discardProjection();
            return null;
        }
        if (!encoder.valid(committed)) {
            clearEdit();
            discardProjection();
            return null;
        }
        // The scalar entry point accepts external ConfigValue subclasses. A custom getter
        // may change permission without publishing a value revision. Recheck before disclosure.
        if (encoder instanceof ScalarCodec<?>) {
            access = access();
            if (access == Access.UNAVAILABLE || !sampleCurrent(model, scope, revision)) {
                clearEdit();
                discardProjection();
                return null;
            }
        }
        if (active != null && active.revision != revision) clearEdit();
        return new View<>(revision, committed, draft != null ? draft : committed, active != null, access == Access.WRITABLE);
    }

    /** Starts a new edit at the displayed model revision; supersedes an earlier local edit. */
    public Edit begin(long expectedRevision) {
        checkThread();
        lastMutationResult = null;
        return start(expectedRevision) == Result.BEGUN ? active : null;
    }

    private Result start(long expectedRevision) {
        if (committing || checking) return Result.BUSY;
        Access access = access();
        if (access == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (access == Access.READ_ONLY) return Result.READ_ONLY;
        var model = source;
        var scope = owner;
        var encoder = codec;
        if (model.revision() != expectedRevision) return Result.STALE;
        T committed = sampleModel(model);
        if (!sampleCurrent(model, scope, expectedRevision)) return Result.STALE;
        if (!encoder.valid(committed)) {
            clearEdit();
            discardProjection();
            return Result.INVALID;
        }
        if (encoder instanceof ScalarCodec<?>) {
            Access current = access();
            if (current == Access.UNAVAILABLE) return Result.UNAVAILABLE;
            if (current == Access.READ_ONLY) return Result.READ_ONLY;
            if (!sampleCurrent(model, scope, expectedRevision)) return Result.STALE;
        }
        clearEdit();
        active = new Edit(expectedRevision);
        return Result.BEGUN;
    }

    /** Only scalar String bindings admit native single-line text drafts. */
    public boolean supportsTextDraft() {
        return textDraftScalarType() == String.class;
    }

    /** Exact native text editor operand type, independent of availability or model reads. */
    public Class<?> textDraftScalarType() {
        checkThread();
        if (!(codec instanceof ScalarCodec<?> scalar)) return null;
        Class<?> type = scalar.type();
        return type == String.class || type == Integer.class || type == Long.class
                || type == Float.class || type == Double.class ? type : null;
    }

    /** The owner exposes this detached setting projection through its existing typed source. */
    public CommandView<T> readCommands() {
        return readCommandView(false);
    }

    /** Presentation-only eligibility snapshot. Command admission never scans unchanged options. */
    public CommandView<T> readProjectedCommands() {
        return readCommandView(true);
    }

    /** Script-facing values share the same sampled revision and draft as the native command view. */
    public CommandView<?> readScriptCommands(boolean projectOptions) {
        var commands = readCommandView(projectOptions);
        if (commands == null) return null;
        var view = commands.value();
        var model = source;
        var scope = owner;
        var encoder = codec;
        var edit = active;
        T observedDraft = draft;
        if (!sampleCurrent(model, scope, view.revision())) {
            clearEdit();
            discardProjection();
            return null;
        }
        Object committed = encoder.project(view.committed(), model.authority());
        Object display = encoder.project(view.display(), model.authority());
        if (committed == null || display == null || !sampleCurrent(model, scope, view.revision())
                || acceptedThrough != commands.acceptedThrough() || active != edit || draft != observedDraft) {
            clearEdit();
            discardProjection();
            return null;
        }
        if (committed == view.committed() && display == view.display()) return commands;
        return new CommandView<>(commands.bindingId(), commands.acceptedThrough(), commands.editId(),
                new View<>(view.revision(), committed, display, view.editing(), view.writable()),
                commands.optionAccess());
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

    private boolean attached(Model<T> model, OwnerScope scope) {
        return model != null && scope != null && source == model && owner == scope && !scope.isClosed();
    }

    private boolean attachedAndVisible(Model<T> model, OwnerScope scope) {
        return attached(model, scope) && !model.isSensitive() && attached(model, scope);
    }

    /** Recheck after a model read: even an external scalar getter can retire its owner synchronously. */
    private boolean sampleCurrent(Model<T> model, OwnerScope scope, long revision) {
        boolean prior = checking;
        checking = true;
        try {
            return attachedAndVisible(model, scope) && model.revision() == revision;
        } finally {
            checking = prior;
        }
    }

    /** A scalar authority may override get(); it must not recursively admit another edit.
     * Preserve an enclosing policy guard, while still allowing explicit cancellation/retirement. */
    private T sampleModel(Model<T> model) {
        boolean prior = checking;
        checking = true;
        try {
            return model.get();
        } finally {
            checking = prior;
        }
    }

    /** Direct Java proposals can contain caller-owned collections with user-defined iteration. */
    private T prepareProposal(Codec<T> encoder, T value, T committed, Model<T> model) {
        boolean prior = checking;
        checking = true;
        try {
            return encoder.prepare(value, committed, model.authority());
        } finally {
            checking = prior;
        }
    }

    private boolean commandStillAdmitted() {
        if (activeCommandAdmission == null) return true;
        boolean prior = checking;
        checking = true;
        try {
            return activeCommandAdmission.test(dispatchingCommand);
        } finally {
            checking = prior;
        }
    }

    private boolean projectionCurrent(Model<T> model, OwnerScope scope, View<T> value,
            Edit edit, T observedDraft, long sequence) {
        return sampleCurrent(model, scope, value.revision()) && sampleModel(model) == value.committed()
                && sampleCurrent(model, scope, value.revision())
                && active == edit && draft == observedDraft && acceptedThrough == sequence;
    }

    /** Compare in declaration order. Allocate a replacement map only at the first changed
     * status/key (or a shorter shape); keep the exact immutable identity on stable reads. */
    private Map<String, String> projectOptions(Model<T> model, OwnerScope scope, View<T> value,
            Edit edit, T observedDraft, long sequence) {
        var encoder = codec;
        var before = projectedOptions;
        var prior = before == null ? Collections.<Map.Entry<String, String>>emptyIterator()
                : before.entrySet().iterator();
        LinkedHashMap<String, String> changed = null;
        int matched = 0;
        for (String key : encoder.optionKeys(value.committed())) {
            if (!projectionCurrent(model, scope, value, edit, observedDraft, sequence)) return null;
            String status = encoder.optionAccess(model.authority(), key, value.writable()).name();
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
        return applyMountedActivation(registry, capture, origin, reference, expectedRevision, proposal, () -> true);
    }

    /** The additional owner lease must remain current through final setter admission. */
    public Result applyMountedActivation(UiActionRegistry registry, UiActionRegistry.CapturedAction capture,
            UiNode origin, String reference, long expectedRevision, UiSettingEditCommand.Value proposal,
            BooleanSupplier leaseCurrent) {
        checkThread();
        Objects.requireNonNull(leaseCurrent);
        if (executingCommand || checking || committing || activeCommandAdmission != null) return Result.BUSY;
        if (source == null || acceptedThrough == Long.MAX_VALUE) return Result.UNAVAILABLE;
        Predicate<UiSettingEditCommand> admitted = ignored -> registry.isCurrent(capture, origin)
                && reference.equals(origin.events().get("click")) && leaseCurrent.getAsBoolean();
        activeCommandAdmission = admitted;
        try {
            if (!commandStillAdmitted()) return Result.STALE;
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

    /** Callback-free last admission check for a native Begin that must not supersede any edit.
     * Call after all route/owner predicates, immediately before the existing ordered command.
     * This is not a permission check; start still validates the authoritative revision and access. */
    public boolean idleForOrderedBegin(long observedSequence) {
        checkThread();
        return source != null && active == null && !executingCommand && !checking && !committing
                && activeCommandAdmission == null && acceptedThrough == observedSequence
                && acceptedThrough != Long.MAX_VALUE;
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

    /** The model adapter exposes one authoritative write and one revision fence, independently of wire shape. */
    private interface Model<T> {
        ConfigValue<?> authority();
        T get();
        MutationResult set(T value);
        long revision();
        boolean isSensitive();
        AutoCloseable subscribe(LongConsumer listener);
    }

    private record DirectModel<T>(ConfigValue<T> authority) implements Model<T> {
        @Override public T get() { return authority.get(); }
        @Override public MutationResult set(T value) { return authority.set(value); }
        @Override public long revision() { return authority.revision(); }
        @Override public boolean isSensitive() { return authority.isSensitive(); }
        @Override public AutoCloseable subscribe(LongConsumer listener) { return authority.subscribe(listener); }
    }

    private record ColorListModel(ColorListValue authority, ConfigValue<?> fallback)
            implements Model<List<ColorListValue.ColorEntry>> {
        @Override public List<ColorListValue.ColorEntry> get() {
            if (authority.get().size() > UiSettingEditCommand.ColorList.MAX_ENTRIES) return null;
            var snapshot = authority.editorSnapshot();
            return snapshot == null ? null : snapshot.entries();
        }

        @Override public MutationResult set(List<ColorListValue.ColorEntry> value) { return authority.replaceColorEntries(value); }

        // Both models publish monotonically; any change, including an ABA, advances the fence.
        @Override public long revision() { return Math.addExact(authority.revision(), fallback.revision()); }

        @Override public boolean isSensitive() { return authority.isSensitive() || fallback.isSensitive(); }

        @Override public AutoCloseable subscribe(LongConsumer listener) {
            var listSubscription = authority.subscribe(listener);
            try {
                var fallbackSubscription = fallback.subscribe(listener);
                return () -> {
                    try { fallbackSubscription.close(); }
                    finally { listSubscription.close(); }
                };
            } catch (RuntimeException | Error failure) {
                try { listSubscription.close(); }
                catch (Exception closeFailure) { failure.addSuppressed(closeFailure); }
                throw failure;
            }
        }
    }

    private interface Codec<T> {
        boolean valid(T value);
        T decode(UiSettingEditCommand.Value value);
        default T prepare(T proposal, T committed) { return valid(proposal) ? proposal : null; }
        default T prepare(T proposal, T committed, ConfigValue<?> model) { return prepare(proposal, committed); }
        default Object project(T value) { return value; }
        default Object project(T value, ConfigValue<?> model) { return project(value); }
        /** Drop retained native values and their detached projections on redaction or retirement. */
        default void discardProjection() { }
        default boolean hasOptionPolicy() { return false; }
        default boolean requiresProposalPolicy() { return hasOptionPolicy(); }
        default Set<String> optionKeys(T committed) { return Set.of(); }
        default OptionAccess optionAccess(ConfigValue<?> model, String key, boolean writable) {
            return OptionAccess.UNAVAILABLE;
        }
        default boolean permits(ConfigValue<?> model, T proposal, T committed) { return true; }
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
                case UiSettingEditCommand.Color ignored -> null;
                case UiSettingEditCommand.StringList ignored -> null;
                case UiSettingEditCommand.ColorList ignored -> null;
                case UiSettingEditCommand.CooldownRules ignored -> null;
                case UiSettingEditCommand.Gradient ignored -> null;
            };
        }
    }

    private static final class ColorCodec implements Codec<String> {
        private final boolean alpha;
        private Sample recent, previous;

        @Override public void discardProjection() {
            recent = previous = null;
        }

        private record Sample(String source, ColorValue.Semantic color, Map<String, Object> projection) { }

        private ColorCodec(boolean alpha) { this.alpha = alpha; }

        @Override public boolean valid(String value) { return sample(value).color() != null; }

        @Override public String decode(UiSettingEditCommand.Value value) {
            if (!(value instanceof UiSettingEditCommand.Color color)) return null;
            return new ColorValue.Semantic(color.argb(), color.rainbow()).literal(alpha);
        }

        @Override public String prepare(String proposal, String committed) {
            var next = sample(proposal).color();
            if (next == null) return null;
            // Preserve a semantically identical stored literal, including legacy channel order.
            return next.equals(sample(committed).color()) ? committed : next.literal(alpha);
        }

        @Override public Object project(String value) { return sample(value).projection(); }

        private Sample sample(String value) {
            if (recent != null && Objects.equals(recent.source(), value)) return recent;
            if (previous != null && Objects.equals(previous.source(), value)) {
                Sample hit = previous;
                previous = recent;
                return recent = hit;
            }
            var color = ColorValue.Semantic.parse(value, alpha);
            previous = recent;
            return recent = new Sample(value, color, color == null ? null : Map.of(
                    "argb", color.argb(), "rainbow", color.rainbow(), "supportsAlpha", alpha));
        }

    }

    /** Shared bounded ordered-string transport; only native entry normalization differs. */
    private static final class OrderedStringsCodec implements Codec<Set<String>> {
        private final UnaryOperator<String> normalizeEntry;
        private final BiPredicate<List<String>, List<String>> proposalAllowed;
        private Sample recent, previous;

        @Override public void discardProjection() {
            recent = previous = null;
        }

        private record Sample(Set<String> source, List<String> projection) { }

        private OrderedStringsCodec(UnaryOperator<String> normalizeEntry,
                BiPredicate<List<String>, List<String>> proposalAllowed) {
            this.normalizeEntry = normalizeEntry;
            this.proposalAllowed = proposalAllowed;
        }

        @Override public boolean valid(Set<String> value) { return sample(value).projection() != null; }

        @Override public Set<String> decode(UiSettingEditCommand.Value value) {
            return value instanceof UiSettingEditCommand.StringList list ? new LinkedHashSet<>(list.values()) : null;
        }

        @Override public Set<String> prepare(Set<String> proposal, Set<String> committed) {
            if (proposal == null || proposal.size() > UiSettingEditCommand.StringList.MAX_ENTRIES) return null;
            var next = new LinkedHashSet<String>();
            for (Object raw : proposal) {
                if (!UiSettingEditCommand.StringList.validEntry(raw)) return null;
                String entry = normalizeEntry.apply((String) raw);
                if (!UiSettingEditCommand.StringList.validEntry(entry) || !next.add(entry)) return null;
            }
            if (List.copyOf(next).equals(sample(committed).projection())) return committed;
            return Collections.unmodifiableSet(next);
        }

        @Override public Object project(Set<String> value) { return sample(value).projection(); }

        @Override public boolean requiresProposalPolicy() { return true; }

        @Override public boolean permits(ConfigValue<?> model, Set<String> proposal, Set<String> committed) {
            var before = sample(committed).projection();
            var after = sample(proposal).projection();
            return before != null && after != null && proposalAllowed.test(before, after);
        }

        private Sample sample(Set<String> value) {
            if (recent != null && recent.source() == value) return recent;
            if (previous != null && previous.source() == value) {
                Sample hit = previous;
                previous = recent;
                return recent = hit;
            }
            List<String> projection = null;
            if (value != null && value.size() <= UiSettingEditCommand.StringList.MAX_ENTRIES) {
                boolean valid = true;
                for (Object entry : value) {
                    if (!UiSettingEditCommand.StringList.validEntry(entry)) {
                        valid = false;
                        break;
                    }
                }
                if (valid) projection = List.copyOf(value);
            }
            previous = recent;
            return recent = new Sample(value, projection);
        }
    }

    private static final class ColorListCodec implements Codec<List<ColorListValue.ColorEntry>> {
        private final BiPredicate<List<ColorListValue.ColorEntry>, List<ColorListValue.ColorEntry>> proposalAllowed;
        private List<ColorListValue.ColorEntry> checked;
        private boolean checkedValid;
        private Sample recent, previous;

        @Override public void discardProjection() {
            recent = previous = null;
            checked = null;
            checkedValid = false;
        }

        private record Sample(List<ColorListValue.ColorEntry> entries, ColorListValue.EditorSnapshot source,
                              Map<String, Object> projection) { }

        private ColorListCodec(BiPredicate<List<ColorListValue.ColorEntry>, List<ColorListValue.ColorEntry>> proposalAllowed) {
            this.proposalAllowed = proposalAllowed;
        }

        private static boolean bounded(List<?> entries) {
            if (entries == null || entries.size() > UiSettingEditCommand.ColorList.MAX_ENTRIES) return false;
            for (Object raw : entries) {
                if (!(raw instanceof ColorListValue.ColorEntry entry)
                        || !UiSettingEditCommand.StringList.validEntry(entry.id())) return false;
            }
            return true;
        }

        @Override public boolean valid(List<ColorListValue.ColorEntry> value) {
            // Only immutable committed model snapshots reach valid(); untrusted proposals use bounded().
            if (value != null && checked == value) return checkedValid;
            checked = value;
            return checkedValid = bounded(value);
        }

        @Override public List<ColorListValue.ColorEntry> decode(UiSettingEditCommand.Value value) {
            if (!(value instanceof UiSettingEditCommand.ColorList list)) return null;
            var entries = new ArrayList<ColorListValue.ColorEntry>(list.entries().size());
            for (var entry : list.entries()) {
                var color = entry.override();
                entries.add(new ColorListValue.ColorEntry(entry.id(),
                        color == null ? null : new ColorValue.Semantic(color.argb(), color.rainbow())));
            }
            return List.copyOf(entries);
        }

        @Override public List<ColorListValue.ColorEntry> prepare(List<ColorListValue.ColorEntry> proposal,
                List<ColorListValue.ColorEntry> committed, ConfigValue<?> model) {
            if (!bounded(proposal) || !(model instanceof ColorListValue colors)) return null;
            var next = colors.prepareColorEntries(proposal);
            if (!bounded(next)) return null;
            return next.equals(committed) ? committed : next;
        }

        @Override public boolean requiresProposalPolicy() { return true; }

        @Override public boolean permits(ConfigValue<?> model, List<ColorListValue.ColorEntry> proposal,
                List<ColorListValue.ColorEntry> committed) {
            return committed != null && proposal != null && proposalAllowed.test(committed, proposal);
        }

        @Override public Object project(List<ColorListValue.ColorEntry> entries, ConfigValue<?> model) {
            if (!(model instanceof ColorListValue colors)) return null;
            var source = colors.editorSnapshot();
            if (source == null) return null;
            if (recent != null && recent.entries() == entries && recent.source() == source) return recent.projection();
            if (previous != null && previous.entries() == entries && previous.source() == source) {
                Sample hit = previous;
                previous = recent;
                recent = hit;
                return hit.projection();
            }
            var projected = new ArrayList<Map<String, Object>>(entries.size());
            for (var entry : entries) {
                var fields = new LinkedHashMap<String, Object>(2);
                fields.put("id", entry.id());
                fields.put("override", entry.override() == null ? null : colorFields(entry.override()));
                projected.add(Collections.unmodifiableMap(fields));
            }
            var result = Map.<String, Object>of("entries", List.copyOf(projected),
                    "fallback", colorFields(source.fallback()), "supportsAlpha", source.supportsAlpha(),
                    "listRevision", source.revision(), "fallbackRevision", source.fallbackRevision());
            previous = recent;
            recent = new Sample(entries, source, result);
            return result;
        }

        private static Map<String, Object> colorFields(ColorValue.Semantic color) {
            return Map.of("argb", color.argb(), "rainbow", color.rainbow());
        }
    }

    /** Uses the same lifecycle and revision fence as every other complete model proposal. */
    private static final class GradientCodec implements Codec<GradientValue.Spec> {
        private final GradientValue.Constraints constraints;
        private final BiPredicate<GradientValue.Spec, GradientValue.Spec> proposalAllowed;
        private Sample recent, previous;

        private record Sample(GradientValue.Spec source, Map<String, Object> projection) { }

        private GradientCodec(GradientValue.Constraints constraints,
                BiPredicate<GradientValue.Spec, GradientValue.Spec> proposalAllowed) {
            this.constraints = constraints;
            this.proposalAllowed = proposalAllowed;
        }

        @Override public boolean valid(GradientValue.Spec value) { return value != null; }

        @Override public GradientValue.Spec decode(UiSettingEditCommand.Value value) {
            return value instanceof UiSettingEditCommand.Gradient gradient ? gradient.spec() : null;
        }

        @Override public GradientValue.Spec prepare(GradientValue.Spec proposal, GradientValue.Spec committed,
                ConfigValue<?> model) {
            if (!(model instanceof GradientValue gradient)) return null;
            var next = gradient.prepare(proposal);
            return next != null && next.equals(committed) ? committed : next;
        }

        @Override public boolean requiresProposalPolicy() { return true; }

        @Override public boolean permits(ConfigValue<?> model, GradientValue.Spec proposal, GradientValue.Spec committed) {
            return proposalAllowed.test(committed, proposal);
        }

        @Override public Object project(GradientValue.Spec value) {
            if (value == null) return null;
            if (recent != null && recent.source() == value) return recent.projection();
            if (previous != null && previous.source() == value) {
                Sample hit = previous;
                previous = recent;
                recent = hit;
                return hit.projection();
            }
            var stops = new ArrayList<Map<String, Object>>(value.stops().size());
            for (var stop : value.stops()) {
                stops.add(Map.of("id", stop.id(), "position", stop.position(),
                        "argb", stop.color().argb(), "rainbow", stop.color().rainbow()));
            }
            var result = Map.<String, Object>of("enabled", value.enabled(), "angleDegrees", value.angleDegrees(),
                    "stops", List.copyOf(stops), "maxStops", constraints.maxStops(),
                    "supportsAlpha", constraints.supportsAlpha(), "supportsRainbow", constraints.supportsRainbow());
            previous = recent;
            recent = new Sample(value, result);
            return result;
        }

        @Override public void discardProjection() { recent = previous = null; }
    }

    /** A single authoritative rule map; the JS projection is an ordered array of plain records. */
    private static final class CooldownRulesCodec implements Codec<Map<String, Rule>> {
        private final BiPredicate<Map<String, Rule>, Map<String, Rule>> proposalAllowed;
        private Sample recent, previous;

        @Override public void discardProjection() {
            recent = previous = null;
        }

        private record Sample(Map<String, Rule> source, List<Map<String, Object>> projection) { }

        private CooldownRulesCodec(BiPredicate<Map<String, Rule>, Map<String, Rule>> proposalAllowed) {
            this.proposalAllowed = proposalAllowed;
        }

        private static boolean bounded(Map<?, ?> value) {
            if (value == null || value.size() > UiSettingEditCommand.CooldownRules.MAX_ENTRIES) return false;
            for (var entry : value.entrySet()) {
                if (!UiSettingEditCommand.StringList.validEntry(entry.getKey())
                        || !(entry.getValue() instanceof Rule rule) || !rule.isValid()) return false;
            }
            return true;
        }

        @Override public boolean valid(Map<String, Rule> value) { return sample(value).projection() != null; }

        @Override public Map<String, Rule> decode(UiSettingEditCommand.Value value) {
            if (!(value instanceof UiSettingEditCommand.CooldownRules rules)) return null;
            var next = new LinkedHashMap<String, Rule>(rules.entries().size());
            for (var entry : rules.entries()) next.put(entry.id(), entry.rule());
            return next;
        }

        @Override public Map<String, Rule> prepare(Map<String, Rule> proposal, Map<String, Rule> committed) {
            // Bound before and after canonicalization (an implicit namespace can lengthen the ID).
            if (!bounded(proposal)) return null;
            var next = ItemCooldownRulesValue.prepareRules(proposal);
            if (!bounded(next)) return null;
            // Map.equals ignores reorder-only proposals; the model's iteration order is observable.
            if (committed.size() == next.size()) {
                var before = committed.entrySet().iterator();
                var after = next.entrySet().iterator();
                boolean equal = true;
                while (before.hasNext()) {
                    if (!before.next().equals(after.next())) { equal = false; break; }
                }
                if (equal) return committed;
            }
            return next;
        }

        @Override public boolean requiresProposalPolicy() { return true; }

        @Override public boolean permits(ConfigValue<?> model, Map<String, Rule> proposal, Map<String, Rule> committed) {
            return proposalAllowed.test(committed, proposal);
        }

        @Override public Object project(Map<String, Rule> value) { return sample(value).projection(); }

        private Sample sample(Map<String, Rule> value) {
            if (recent != null && recent.source() == value) return recent;
            if (previous != null && previous.source() == value) {
                Sample hit = previous;
                previous = recent;
                return recent = hit;
            }
            List<Map<String, Object>> projection = null;
            if (bounded(value)) {
                var entries = new ArrayList<Map<String, Object>>(value.size());
                for (var entry : value.entrySet()) {
                    Rule rule = entry.getValue();
                    entries.add(Map.of("id", entry.getKey(), "enabled", rule.enabled(),
                            "seconds", rule.seconds(), "uses", rule.uses(), "windowSeconds", rule.windowSeconds(),
                            "scope", rule.scope().id(), "trigger", rule.trigger().id(), "blockMode", rule.blockMode().id()));
                }
                projection = List.copyOf(entries);
            }
            previous = recent;
            return recent = new Sample(value, projection);
        }
    }

    /** Script transport adapter. The value model itself only exposes typed option handles. */
    private static final class OptionGroupScriptModel implements Model<Map<String, Boolean>> {
        private final OptionGroupValue group;
        private long cachedRevision = Long.MIN_VALUE;
        private Map<String, Boolean> cached;

        private OptionGroupScriptModel(OptionGroupValue group) {
            this.group = Objects.requireNonNull(group, "group");
        }

        @Override public ConfigValue<?> authority() { return group.configValue(); }

        @Override public Map<String, Boolean> get() {
            long revision = group.configValue().revision();
            if (cached != null && cachedRevision == revision) return cached;
            var values = new LinkedHashMap<String, Boolean>(group.options().size());
            for (var option : group.options()) values.put(option.id(), option.selected());
            cached = Collections.unmodifiableMap(values);
            cachedRevision = revision;
            return cached;
        }

        @Override public MutationResult set(Map<String, Boolean> proposal) {
            String name = group.configValue().getName();
            if (proposal == null) {
                return MutationResult.invalid(Reason.of("value.invalid", name, "null"));
            }
            List<OptionGroupValue.OptionChange> changes = new ArrayList<>();
            Set<String> matched = new LinkedHashSet<>();
            for (var option : group.options()) {
                if (!proposal.containsKey(option.id())) {
                    return MutationResult.invalid(Reason.of("value.invalid_member", name, option.id()));
                }
                Boolean desired = proposal.get(option.id());
                if (desired == null) {
                    return MutationResult.invalid(Reason.of("value.invalid_member", name, option.id()));
                }
                if (!matched.add(option.id())) {
                    return MutationResult.invalid(Reason.of("value.invalid_member", name, option.id()));
                }
                if (desired != option.selected()) {
                    changes.add(new OptionGroupValue.OptionChange(option, desired));
                }
            }
            if (matched.size() != proposal.size()) {
                for (String key : proposal.keySet()) {
                    if (!matched.contains(key)) {
                        return MutationResult.invalid(Reason.of("value.unknown_member", name, String.valueOf(key)));
                    }
                }
            }
            return group.applySelection(changes);
        }

        @Override public long revision() { return group.configValue().revision(); }

        @Override public boolean isSensitive() { return group.configValue().isSensitive(); }

        @Override public AutoCloseable subscribe(LongConsumer listener) {
            return group.configValue().subscribe(listener);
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

        @Override public OptionAccess optionAccess(ConfigValue<?> model, String key, boolean writable) {
            if (!writable) return OptionAccess.GROUP_READ_ONLY;
            OptionGroupValue.OptionHandle option = optionFor(model, key);
            if (option == null || !option.writable()) return OptionAccess.MODEL_READ_ONLY;
            return optionWritable.test(key) ? OptionAccess.WRITABLE : OptionAccess.HOST_READ_ONLY;
        }

        @Override public boolean permits(ConfigValue<?> model,
                Map<String, Boolean> proposal, Map<String, Boolean> committed) {
            if (!(model instanceof OptionGroupValue)
                    || !committed.keySet().equals(proposal.keySet())) return false;
            for (var entry : committed.entrySet()) {
                String key = entry.getKey();
                if (!Objects.equals(entry.getValue(), proposal.get(key))
                        && optionAccess(model, key, true) != OptionAccess.WRITABLE) return false;
            }
            return true;
        }

        private static OptionGroupValue.OptionHandle optionFor(ConfigValue<?> model, String key) {
            if (!(model instanceof OptionGroupValue group) || key == null) return null;
            for (var option : group.options()) {
                if (option.id().equals(key)) return option;
            }
            return null;
        }
    }

    /** Evaluates composite proposal policies without allowing reentrant commands. */
    private Result proposalPermission(Edit edit, long revision, T proposal) {
        var encoder = codec;
        if (encoder == null) return Result.STALE;
        if (!encoder.requiresProposalPolicy() || proposal == null) return null;
        var model = source;
        var scope = owner;
        if (!sampleCurrent(model, scope, revision) || active != edit) return Result.STALE;
        boolean permitted = false;
        checking = true;
        try {
            T committed = sampleModel(model);
            if (!sampleCurrent(model, scope, revision) || active != edit) return Result.STALE;
            permitted = encoder.permits(model.authority(), proposal, committed);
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
        var model = source;
        var scope = owner;
        var encoder = codec;
        T committed = sampleModel(model);
        if (active != edit || !sampleCurrent(model, scope, edit.revision)) return Result.STALE;
        T proposed = prepareProposal(encoder, value, committed, model);
        if (active != edit || !sampleCurrent(model, scope, edit.revision)) return Result.STALE;
        Result denied = proposalPermission(edit, edit.revision, proposed);
        if (denied != null) return denied;
        if (encoder instanceof ScalarCodec<?>) {
            Access current = access();
            if (current == Access.UNAVAILABLE) return Result.UNAVAILABLE;
            if (current == Access.READ_ONLY) return Result.READ_ONLY;
            if (active != edit || !sampleCurrent(model, scope, edit.revision)) return Result.STALE;
        }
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
        var model = source;
        var scope = owner;
        var encoder = codec;
        if (active != null || model.revision() != expectedRevision) return Result.STALE;
        T committed = sampleModel(model);
        if (active != null || !sampleCurrent(model, scope, expectedRevision)) return Result.STALE;
        if (!encoder.valid(committed)) {
            discardProjection();
            return Result.INVALID;
        }
        T proposed = prepareProposal(encoder, value, committed, model);
        if (active != null || !sampleCurrent(model, scope, expectedRevision)) return Result.STALE;
        return writeProposal(null, expectedRevision, proposed, Result.INVALID);
    }

    private Result writeProposal(Edit edit, long revision, T proposed, Result absent) {
        Result denied = proposalPermission(edit, revision, proposed);
        if (denied != null) {
            if (edit != null && active == edit) clearEdit();
            return denied;
        }
        // A scalar has no proposal policy to recheck access after model sampling. The same
        // final owner permission fence is required even if a custom getter changed host state.
        if (proposed != null && codec != null && !codec.requiresProposalPolicy()) {
            Access current = access();
            if (current == Access.UNAVAILABLE) return Result.UNAVAILABLE;
            if (current == Access.READ_ONLY) return Result.READ_ONLY;
        }
        if (active != edit || source == null || owner == null || source.revision() != revision
                || edit != null && draft != proposed) {
            return Result.STALE;
        }
        Model<T> model = source;
        OwnerScope scope = owner;
        boolean visible = false;
        checking = true;
        try {
            visible = attachedAndVisible(model, scope) && scope.isActive() && attached(model, scope);
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-final-admission", failure);
        } finally {
            checking = false;
        }
        if (!visible) {
            clearEdit();
            discardProjection();
            return Result.UNAVAILABLE;
        }
        if (!sampleCurrent(model, scope, revision) || active != edit
                || edit != null && draft != proposed) return Result.STALE;
        // The visibility and sampling callbacks above may revoke the native or worker route.
        if (!commandStillAdmitted()) {
            if (edit != null && active == edit) clearEdit();
            return Result.CANCELLED;
        }
        if (!attached(model, scope) || model.revision() != revision || active != edit
                || edit != null && draft != proposed) return Result.STALE;
        clearEdit();
        if (proposed == null) return absent;
        committing = true;
        try {
            MutationResult result = model.set(proposed);
            if (result == null) {
                result = MutationResult.applied();
            }
            lastMutationResult = result;
            return switch (result.outcome()) {
                case APPLIED, UNCHANGED -> Result.COMMITTED;
                case PROHIBITED -> {
                    String code = result.reason() == null ? null : result.reason().code();
                    yield ("value.disposed".equals(code) || "value.unhealthy".equals(code))
                            ? Result.UNAVAILABLE
                            : Result.READ_ONLY;
                }
                case INVALID -> Result.INVALID;
                case FAILED -> Result.FAILED;
            };
        } catch (RuntimeException failure) {
            lastMutationResult = null;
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
        Model<T> model = source;
        if (scope == null || model == null) return Access.UNAVAILABLE;
        checking = true;
        Access access = Access.UNAVAILABLE;
        try {
            if (scope.isActive() && attachedAndVisible(model, scope) && available.getAsBoolean()
                    && attachedAndVisible(model, scope)) {
                boolean canWrite = writable.getAsBoolean();
                if (attached(model, scope) && scope.isActive() && attachedAndVisible(model, scope)) {
                    access = canWrite ? Access.WRITABLE : Access.READ_ONLY;
                }
            }
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-availability", failure);
        } finally {
            checking = false;
            if (access != Access.WRITABLE) clearEdit();
            if (access == Access.UNAVAILABLE) discardProjection();
        }
        return access;
    }

    private void clearEdit() {
        active = null;
        draft = null;
    }

    private void discardProjection() {
        projectedOptions = null;
        if (codec != null) codec.discardProjection();
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Setting binding owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (source == null) return;
        clearEdit();
        lastMutationResult = null;
        AutoCloseable listener = subscription;
        subscription = null;
        source = null;
        owner = null;
        available = null;
        writable = null;
        discardProjection();
        // A retained closed binding must not keep native policy closures or cached model values alive.
        codec = null;
        try { listener.close(); }
        catch (RuntimeException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalStateException("Setting subscription close failed", failure); }
    }
}
