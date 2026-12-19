/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.GradientValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.SetValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.OwnerScope;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Document-owner catalog of explicitly authorized setting models. A script declares only a
 * semantic control key; it cannot choose a model, native permission predicate or input policy.
 * The cached runtime synchronizes at owner publication, not once per control. Compatible reconciliation
 * preserves bindings, source views and command sequence. No scan on unchanged tree revisions.
 */
public final class UiScriptSettingControls implements AutoCloseable {
    private static final String COMPONENT = "SettingControl";
    private static final String ACTIONS_COMPONENT = "SettingControlActions";
    private static final String ACTION = "settingEdit";
    private static final String REFERENCE = "@mounted." + ACTION;
    private static final int MAX_KEY = 128;

    /** Native authorization only. JS cannot choose a declaration or widen its permissions. */
    public sealed interface CatalogEntry permits Declaration, BooleanGroupDeclaration, ColorDeclaration,
            ItemIdsDeclaration, ColorListDeclaration, TextListDeclaration, CooldownRulesDeclaration, GradientDeclaration {
        ConfigValue<?> model();
        BooleanSupplier available();
        BooleanSupplier writable();
        UiScriptSettingInput.InputMode mode();
        Consumer<UiSettingEditCommand.Reply> replies();
        UiSettingBinding<?> bind(OwnerScope owner, BooleanSupplier available, BooleanSupplier writable);
    }

    public record Declaration<T>(ConfigValue<T> model, Class<T> type, BooleanSupplier available,
            BooleanSupplier writable, UiScriptSettingInput.InputMode mode,
            Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public Declaration {
            Objects.requireNonNull(model);
            Objects.requireNonNull(type);
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
            if (type != Boolean.class && type != String.class && type != Integer.class && type != Long.class
                    && type != Float.class && type != Double.class) {
                throw new IllegalArgumentException("Unsupported setting scalar type");
            }
        }

        @Override public UiSettingBinding<T> bind(OwnerScope owner, BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.open(owner, model, type, available, writable);
        }
    }

    public record ColorDeclaration(ConfigValue<String> model, BooleanSupplier available,
            BooleanSupplier writable, UiScriptSettingInput.InputMode mode,
            Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public ColorDeclaration {
            if (!UiSettingBinding.supportsColorModel(model)) throw new IllegalArgumentException("Unsupported color model");
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<String> bind(OwnerScope owner, BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openColor(owner, model, available, writable);
        }
    }

    public record ItemIdsDeclaration(ItemIdSetValue model, BooleanSupplier available,
            BooleanSupplier writable, BiPredicate<List<String>, List<String>> proposalAllowed,
            UiScriptSettingInput.InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public ItemIdsDeclaration {
            if (model == null || model.getClass() != ItemIdSetValue.class) {
                throw new IllegalArgumentException("Unsupported item ID list model");
            }
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(proposalAllowed);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<Set<String>> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openItemIds(owner, model, available, writable, proposalAllowed);
        }
    }

    /** Exact-text ordered list with a mandatory native whole-proposal policy. */
    public record TextListDeclaration(SetValue model, BooleanSupplier available,
            BooleanSupplier writable, BiPredicate<List<String>, List<String>> proposalAllowed,
            UiScriptSettingInput.InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public TextListDeclaration {
            if (model == null || !model.supportsAtomicUiEdits()) {
                throw new IllegalArgumentException("Unsupported text list model");
            }
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(proposalAllowed);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<Set<String>> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openTextList(owner, model, available, writable, proposalAllowed);
        }
    }

    /** The fallback is a read dependency, never an additional write target of this declaration. */
    public record ColorListDeclaration(ColorListValue model, BooleanSupplier available,
            BooleanSupplier writable,
            BiPredicate<List<ColorListValue.ColorEntry>, List<ColorListValue.ColorEntry>> proposalAllowed,
            UiScriptSettingInput.InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public ColorListDeclaration {
            Objects.requireNonNull(model);
            if (model.editorFallbackModel() == null) throw new IllegalArgumentException("Unsupported color-list fallback model");
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(proposalAllowed);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<List<ColorListValue.ColorEntry>> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openColorList(owner, model, available, writable, proposalAllowed);
        }
    }

    /** All fields and membership of the ordered rule map require the native proposal policy. */
    public record CooldownRulesDeclaration(ItemCooldownRulesValue model, BooleanSupplier available,
            BooleanSupplier writable,
            BiPredicate<Map<String, ItemCooldownRulesValue.Rule>, Map<String, ItemCooldownRulesValue.Rule>> proposalAllowed,
            UiScriptSettingInput.InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public CooldownRulesDeclaration {
            Objects.requireNonNull(model);
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(proposalAllowed);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<Map<String, ItemCooldownRulesValue.Rule>> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openCooldownRules(owner, model, available, writable, proposalAllowed);
        }
    }

    /** One complete gradient proposal. Native constraints and the policy cannot be widened by JS. */
    public record GradientDeclaration(GradientValue model, BooleanSupplier available,
            BooleanSupplier writable, BiPredicate<GradientValue.Spec, GradientValue.Spec> proposalAllowed,
            UiScriptSettingInput.InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public GradientDeclaration {
            Objects.requireNonNull(model);
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(proposalAllowed);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
        }

        @Override public UiSettingBinding<GradientValue.Spec> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openGradient(owner, model, available, writable, proposalAllowed);
        }
    }

    /** Availability covers the whole snapshot; changed options must pass both the model constraint
     * and this explicit native write policy. Partial read visibility is not admitted. */
    public record BooleanGroupDeclaration(ConfigValue model, BooleanSupplier available,
            BooleanSupplier writable, Predicate<String> optionWritable, UiScriptSettingInput.InputMode mode,
            Consumer<UiSettingEditCommand.Reply> replies) implements CatalogEntry {
        public BooleanGroupDeclaration {
            Objects.requireNonNull(model);
            Objects.requireNonNull(available);
            Objects.requireNonNull(writable);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(replies);
            Objects.requireNonNull(optionWritable);
            if (!UiSettingBinding.supportsBooleanGroupModel(model)) {
                throw new IllegalArgumentException("Group model does not support atomic UI edits");
            }
        }

        @Override public UiSettingBinding<Map<String, Boolean>> bind(OwnerScope owner,
                BooleanSupplier available, BooleanSupplier writable) {
            return UiSettingBinding.openBooleanGroup(owner, model, available, writable, optionWritable);
        }
    }

    private final Thread thread = Thread.currentThread();
    private final OwnerScope owner;
    private final CachedUiScriptRuntime cached;
    private final String documentKey;
    private final UiScriptModuleHandle handle;
    private Map<String, CatalogEntry> declarations;
    private Map<String, UiScriptSources.ReadView> applicationSources;
    private final IdentityHashMap<UiComponentIdentity, Slot> mounted = new IdentityHashMap<>();
    private final Map<String, Slot> active = new HashMap<>();
    private UiRuntime runtime;
    private long revision = -1;
    private UiScriptModule module;
    private boolean syncing, closed;
    private long topologyEpoch;
    // Created only when the catalog is consumed as a render source. One stable field per key.
    private UiScriptSources.Registration renderProjection;
    private String[] renderKeys;
    private UiScriptSources.ReadView[] renderApplicationSources;
    private UiScriptDataStore.Snapshot[] renderScratch;
    private boolean refreshing;

    private UiScriptSettingControls(OwnerScope owner, CachedUiScriptRuntime cached, String documentKey,
            UiScriptModuleHandle handle, Map<String, ? extends CatalogEntry> declarations,
            Map<String, UiScriptSources.ReadView> applicationSources) {
        this.owner = owner;
        this.cached = Objects.requireNonNull(cached);
        this.documentKey = documentKey;
        this.handle = Objects.requireNonNull(handle);
        this.declarations = Map.copyOf(declarations);
        this.applicationSources = Map.copyOf(applicationSources);
        if ((long) this.declarations.size() + this.applicationSources.size() > 4096L) {
            throw new IllegalArgumentException("Too many setting document source fields");
        }
        var sourceIdentities = new IdentityHashMap<UiScriptSources.ReadView, Boolean>();
        for (var entry : this.applicationSources.entrySet()) {
            if (!validKey(entry.getKey()) || this.declarations.containsKey(entry.getKey())) {
                throw new IllegalArgumentException("Invalid or conflicting application source key");
            }
            if (sourceIdentities.put(entry.getValue(), Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Duplicate application source view");
            }
        }
        var models = new IdentityHashMap<ConfigValue<?>, Boolean>();
        for (var entry : this.declarations.entrySet()) {
            if (!validKey(entry.getKey())) throw new IllegalArgumentException("Invalid setting control key");
            // One authoritative model per slot. Multiple simultaneous edit owners would race.
            if (models.put(entry.getValue().model(), Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Duplicate model in setting control catalog");
            }
        }
    }

    public static UiScriptSettingControls open(OwnerScope owner, CachedUiScriptRuntime cached, String documentKey,
            UiScriptModuleHandle handle, Map<String, ? extends CatalogEntry> declarations) {
        return open(owner, cached, documentKey, handle, declarations, Map.of());
    }

    /** Borrow named immutable typed sources for this document. The names share the top-level
     * props namespace with settings and must not collide. Closing the catalog never closes
     * the producers. Source retirement is represented by null, including during bootstrap. */
    public static UiScriptSettingControls open(OwnerScope owner, CachedUiScriptRuntime cached, String documentKey,
            UiScriptModuleHandle handle, Map<String, ? extends CatalogEntry> declarations,
            Map<String, UiScriptSources.ReadView> applicationSources) {
        Objects.requireNonNull(owner).requireOpen();
        var catalog = new UiScriptSettingControls(owner, cached, documentKey, handle, declarations, applicationSources);
        cached.attachSettingControls(documentKey, catalog);
        return owner.own(catalog);
    }

    private static boolean validKey(String key) {
        if (key.isEmpty() || key.length() > MAX_KEY) return false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                    || c == '_' || c == '-' || c == '.')) return false;
        }
        return true;
    }

    /**
     * Owner publication only, before exposing the runtime to input. Null detaches.
     * No provisional tree is observed. A missing, ambiguous or malformed declaration is inert.
     */
    void sync(UiRuntime next) {
        checkThread();
        if (closed) return;
        if (syncing) throw new IllegalStateException("Recursive setting control synchronization");
        syncing = true;
        try {
            if (next != null && !next.input().hasCommittedRoot(next.root())) next = null;
            if (runtime != next) {
                detach();
                if (closed) return;
                runtime = next;
            }
            if (next == null) return;
            if (!owner.isActive()) { deactivateAll(); return; }
            long nextRevision = next.treeRevision();
            var nextModule = handle.module();
            if (revision == nextRevision && module == nextModule) return;
            // Until the complete scan has finished, no old or partially initialized slot can write.
            revision = -1;
            topologyEpoch++;
            if (module != nextModule) deactivateAll();
            module = nextModule;
            var found = new IdentityHashMap<UiComponentIdentity, UiNode>();
            var counts = new HashMap<String, Integer>();
            collect(next.root(), found, counts);
            var old = mounted.entrySet().iterator();
            while (old.hasNext()) {
                var entry = old.next();
                if (!entry.getKey().isMounted()) {
                    entry.getValue().retire();
                    old.remove();
                } else if (!eligible(entry.getKey(), found.get(entry.getKey()), counts)) {
                    entry.getValue().disable();
                }
            }
            active.clear();
            if (nextModule == null || handle.isRuntimeBlocked()) return;
            for (var entry : found.entrySet()) {
                var component = entry.getKey();
                if (!eligible(component, entry.getValue(), counts)) continue;
                Slot slot = mounted.get(component);
                var scope = next.actions().scoped(component.owner());
                if (slot == null) {
                    // Do not overwrite another host's registration, even when the node is disabled.
                    if (scope.hasMounted(component, ACTION)) continue;
                    slot = new Slot(component, next);
                    try {
                        slot.mount(declarations.get(component.localKey()));
                        mounted.put(component, slot);
                    } catch (RuntimeException failure) {
                        slot.retire();
                        throw failure;
                    }
                }
                if (!scope.ownsMountedControl(component, ACTION, slot.route)) {
                    slot.disable(); // a foreign replacement is never taken over
                    continue;
                }
                slot.enabled = true;
                active.put(component.localKey(), slot);
            }
            if (!closed && next == runtime && next.treeRevision() == nextRevision && handle.module() == nextModule) {
                revision = nextRevision;
            } else deactivateAll();
        } finally { syncing = false; }
    }

    private void collect(UiNode root, IdentityHashMap<UiComponentIdentity, UiNode> found,
            Map<String, Integer> counts) {
        if (root == null || declarations.isEmpty()) return;
        var pending = new ArrayDeque<UiNode>();
        pending.push(root);
        while (!pending.isEmpty()) {
            var node = pending.pop();
            var chain = node.componentIdentities();
            for (var component : chain) {
                if ((COMPONENT.equals(component.componentType()) || ACTIONS_COMPONENT.equals(component.componentType()))
                        && declarations.containsKey(component.localKey())) {
                    found.put(component, node);
                    counts.merge(component.localKey(), 1, Integer::sum);
                }
            }
            for (var child : node.children()) pending.push(child);
        }
    }

    private boolean eligible(UiComponentIdentity component, UiNode node, Map<String, Integer> counts) {
        if (node == null || !component.acceptsInput() || counts.getOrDefault(component.localKey(), 0) != 1) return false;
        var chain = node.componentIdentities();
        int index = chain.indexOf(component);
        if (index < 0) return false;
        if (ACTIONS_COMPONENT.equals(component.componentType())) {
            // A passive stable shell owns one binding even during empty bootstrap. Descendant
            // origins resolve through the existing lexical registry; their exact click reference
            // and argument are validated on both admission and delivery. No new action map.
            return declarations.get(component.localKey()).mode() == UiScriptSettingInput.InputMode.CLICK
                    && Boolean.FALSE.equals(node.props().get("interactive"))
                    && "none".equals(node.props().get("pointerEvents")) && node.events().isEmpty();
        }
        int hops = chain.size() - index - 1;
        // The kit's semantic root may be nested inside SettingControl. Only the exact
        // lexical route back to this identity is eligible; no fallback or ancestor scan.
        if (hops > 255) return false;
        String expected = hops == 0 ? REFERENCE : "@mounted." + hops + "." + ACTION;
        return expected.equals(node.events().get("click"));
    }

    /** Optional existing tracked-source projection, created only when the host requests it. */
    public UiScriptSources.ReadView stateView(String controlKey) {
        checkThread();
        if (closed || runtime == null || revision != runtime.treeRevision() || module != handle.module()) return null;
        Slot slot = active.get(controlKey);
        return slot != null && slot.available() ? slot.route.stateView() : null;
    }

    boolean matches(UiScriptModuleHandle candidate, UiScriptModule candidateModule) {
        return !closed && owner.isActive() && handle == candidate && candidateModule != null
                && handle.module() == candidateModule;
    }

    /** The combined source has a fixed schema and detached, independently versioned fields.
     * Null denotes an unmounted/unauthorized slot (including the bootstrap render). */
    UiScriptSources.ReadView renderSource() {
        checkThread();
        if (closed || !owner.isActive()) throw new IllegalStateException("Setting catalog inactive");
        if (renderProjection == null) {
            var keys = new String[declarations.size() + applicationSources.size()];
            int cursor = 0;
            for (String key : declarations.keySet()) keys[cursor++] = key;
            for (String key : applicationSources.keySet()) keys[cursor++] = key;
            Arrays.sort(keys);
            var fields = new UiScriptDataStore.Field[keys.length];
            var sources = new UiScriptSources.ReadView[keys.length];
            for (int i = 0; i < keys.length; i++) {
                fields[i] = new UiScriptDataStore.Field(keys[i], UiScriptDataStore.Kind.VALUE);
                sources[i] = applicationSources.get(keys[i]);
            }
            renderKeys = keys;
            renderApplicationSources = sources;
            renderScratch = new UiScriptDataStore.Snapshot[keys.length];
            renderProjection = UiScriptSources.registerMounted(owner, new UiScriptDataStore.Schema(fields), this::refreshRenderSource);
        }
        return renderProjection.view();
    }

    boolean ownsRenderSource(UiScriptSources.ReadView source) {
        return renderProjection != null && renderProjection.view() == source;
    }

    /**
     * Revalidates the sampled aggregate and borrowed application records at native admission.
     * The aggregate's field revisions alone cannot prove that a producer has not published
     * again since the refresh. Only JS-observed fields (or every field for pending writers)
     * are relevant. Null fields grant no application record.
     *
     * <p>Do not refresh the aggregate or invoke model/setting callbacks here: reconciliation
     * may be holding provisional component fields. Setting slots are synchronized separately
     * after the terminal lane acknowledgement.</p>
     */
    boolean acceptsPublishedRender(UiScriptSources.ReadView source, UiScriptDataStore.Snapshot observed,
            List<UiScriptDependencies.Dependency> dependencies, boolean exact) {
        checkThread();
        if (closed || !owner.isActive() || !ownsRenderSource(source) || observed == null) return false;
        var keys = renderKeys;
        var sources = renderApplicationSources;
        if (!source.acceptsPublishedMountedPublication(observed, dependencies, exact)
                || closed || !ownsRenderSource(source)) return false;
        var fields = UiScriptDependencies.fieldReadSet(observed.schema(), exact ? null : dependencies).fields;
        for (int field : fields) {
            if (sources[field] == null || observed.isNull(field)) continue;
            if (!(observed.get(keys[field]) instanceof UiScriptDataStore.Snapshot child)
                    || !sources[field].isPublished(child)) return false;
        }
        return !closed && owner.isActive() && ownsRenderSource(source);
    }

    private void refreshRenderSource(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
        if (refreshing) throw new IllegalStateException("Recursive setting catalog projection");
        if (closed || source != renderProjection) return;
        refreshing = true;
        var keys = renderKeys;
        var sources = renderApplicationSources;
        var scratch = renderScratch;
        long epoch = topologyEpoch;
        try {
            // No aggregate update is held while user availability predicates execute.
            for (int i = 0; i < keys.length; i++) {
                var view = sources[i];
                if (view == null && epoch == topologyEpoch) view = stateView(keys[i]);
                scratch[i] = view == null ? null : view.snapshot();
                if (closed || source != renderProjection || !owner.isActive()) return;
            }
            // A later source refresh may have retired or replaced an earlier sample.
            // Never publish that stale application record into a new aggregate snapshot.
            if (!applicationSources.isEmpty()) {
                for (int i = 0; i < keys.length; i++) {
                    if (sources[i] == null || scratch[i] == null) continue;
                    if (!sources[i].isPublished(scratch[i])) scratch[i] = null;
                    if (closed || source != renderProjection || !owner.isActive()) return;
                }
            }
            // A synchronous topology change redacts all setting slots, not unrelated
            // application sources. Bootstrap can read application data before controls mount.
            if (epoch != topologyEpoch || runtime == null || revision != runtime.treeRevision()
                    || !runtime.input().hasCommittedRoot(runtime.root())
                    || !matches(handle, module) || handle.isRuntimeBlocked()) {
                for (int i = 0; i < keys.length; i++) if (sources[i] == null) scratch[i] = null;
            }
            UiScriptDataStore.Update update = null;
            try {
                for (int i = 0; i < keys.length; i++) {
                    var next = scratch[i];
                    if (next == null ? previous.isNull(i) : previous.get(keys[i]) == next) continue;
                    if (update == null) update = source.begin(previous.revision());
                    if (next == null) update.setNull(i);
                    else update.setProjectedSnapshot(i, next);
                }
                if (update != null) update.commit();
            } finally {
                if (update != null) update.close();
            }
        } finally {
            Arrays.fill(scratch, null);
            refreshing = false;
        }
    }

    private final class Slot {
        private final UiComponentIdentity component;
        private final UiRuntime document;
        private UiSettingBinding<?> binding;
        private UiScriptSettingInput route;
        private boolean enabled;

        Slot(UiComponentIdentity component, UiRuntime document) {
            this.component = component;
            this.document = document;
        }

        boolean available() {
            return enabled && !closed && owner.isActive() && component.acceptsInput() && document == runtime
                    && revision == document.treeRevision() && document.input().hasCommittedRoot(document.root())
                    && module != null && module == handle.module()
                    && !handle.isRuntimeBlocked()
                    && document.actions().scoped(component.owner()).ownsMountedControl(component, ACTION, route);
        }

        void mount(CatalogEntry declaration) {
            BooleanSupplier allowed = () -> available() && declaration.available().getAsBoolean() && available();
            BooleanSupplier writable = () -> available() && declaration.writable().getAsBoolean() && available();
            binding = declaration.bind(component.owner(), allowed, writable);
            route = UiScriptSettingInput.mount(cached, documentKey, handle, document, component,
                    ACTION, binding, declaration.mode(), declaration.replies(),
                    ACTIONS_COMPONENT.equals(component.componentType()));
        }

        void disable() {
            if (!enabled) return;
            enabled = false;
            if (route != null) route.cancelGesture();
        }

        void retire() {
            disable();
            if (route != null) {
                if (component.acceptsInput()) {
                    document.actions().scoped(component.owner()).removeMountedControl(component, ACTION, route);
                }
                route.retire();
                route = null;
            }
            if (binding != null) {
                binding.close();
                binding = null;
            }
        }
    }

    private void deactivateAll() {
        topologyEpoch++;
        revision = -1;
        active.clear();
        for (Slot slot : mounted.values()) slot.disable();
    }

    private void detach() {
        deactivateAll();
        for (Slot slot : mounted.values()) slot.retire();
        mounted.clear();
        runtime = null;
        module = null;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Setting catalog owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (closed) return;
        closed = true;
        cached.detachSettingControls(documentKey, this);
        try {
            detach();
        } finally {
            var projection = renderProjection;
            renderProjection = null;
            renderKeys = null;
            renderApplicationSources = null;
            renderScratch = null;
            declarations = Map.of();
            applicationSources = Map.of();
            if (projection != null) projection.close();
        }
    }
}
