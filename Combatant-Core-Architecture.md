# Combatant Client — Core Architecture Refactoring

Target branch: `26.3`

## Objective

Simplify the client-side Java architecture, starting with the Module API and the configuration model. Remove redundant abstractions, make module and setting declarations substantially shorter, complete the availability and failure-handling systems, and migrate the existing implementations directly to the resulting APIs.

This is a refactoring assignment, not a request to add compatibility wrappers around the current architecture. Existing implementations are the migration targets, not constraints on the shape of the new API.

## 0. General requirements

- Refactor existing files and all affected call sites in place. Delete obsolete methods, classes, overloads, adapters, and redundant declarations as part of the same migration. Do not retain obsolete APIs merely for source or binary compatibility, including deprecated addon APIs. Update the actual addon interfaces and examples where affected.
- Prefer a small, strongly typed API over large helper families, string-based dispatch, generic maps, inheritance used solely to share helpers, and implicit registration side effects.
- Use annotations for static declaration metadata; use typed Java code for dynamic behavior. Reuse the existing annotation processor and discovery infrastructure rather than creating a parallel registry or reflection framework.
- Do not change rendering, shaders, graphics backends, JS runtime, layout or visual design. Refactor the Java setting model, selection and binding contracts completely, including their existing consumers and presentation-facing data interfaces. Necessary changes to existing setting presenters and capture integration are in scope; do not redesign their appearance or general UI framework. Do not redesign gameplay algorithms as part of this assignment.
- Keep intended user-facing behavior unless a change is part of the refactoring or fixes a demonstrated defect. Persisted data is distinct from Java API compatibility: do not unnecessarily destroy users' configuration data. If a data layout changes, use a small explicit migration where warranted; do not retain a second runtime model or old public methods for it.
- Use the existing project build and verification infrastructure. Follow `DOCUMENTATION_STANDARD.md`, the GPLv3 header convention, and existing EN/RU localization conventions. No unrelated dependency upgrades or blanket formatting changes.
- Submit focused changes by subsystem. Explain deleted APIs, new canonical contracts, migrated consumers, actual verification results, and remaining limitations. A new API without migrated consumers is not a completed refactor.

## 1. Thin Module API — highest priority

Relevant files: `features/module/Module.java`, `ModuleManager.java`, `Modules.java`, `ModuleInfo.java`, `ModuleAutoLoader.java`, `ModuleActivationSource.java`, `ModuleSubcategoryRegistry.java`.

The base module currently owns configuration declarations, GUI settings, action binds, localization, registration, persistence, lifecycle transitions, failure cleanup, and a large number of convenience overloads.

### Required changes

- Make Module a small base abstraction for a feature, with its identity, state and genuinely necessary lifecycle contract. Remove presentation types, persistence orchestration, discovery mechanics, and specialized setting factories from it.
- Eliminate the families `boolCommon`, `numCommon`, `enumCommon`, `modeCommon`, `groupCommon`, and redundant overloads of `bool`, `num`, `mode`, `enumMode`, `enumSetting`, `color`, `colorNoAlpha`, `textList`, `itemList`, `colorList`, `group`, and `bind`. Replace them with the canonical declaration system described below, not another equally large helper family.
- Remove specialized helpers such as `targetFilters` and `protocolHeuristics` from the base Module. Domain-specific types belong to the relevant domain, not the base feature API.
- Consolidate `visibleWhen`/`shownWhen` and the overlapping availability helpers. Do not preserve aliases of identical Java operations.
- Replace duplicate activation entry points with a single coherent transition API. See section 6.
- Review `Modules` versus `ModuleManager` and retain one canonical lookup contract, with explicit runtime-gating semantics.
- Replace writable collections exposed by Module with stable, read-only model views where needed. Avoid rebuilding the configuration-value map on every lookup.
- Audit remaining public/protected methods and fields. Remove unused accessors, helpers, duplicated state, and deprecated declarations after migrating all actual uses. Do not merely move the existing monolith into another superclass or utility class.

### ModuleInfo boundary

`@ModuleInfo` is exclusively metadata for identifying, registering, categorizing and operating a module: ID, display name, aliases, category/subcategory, description, required mods, default activation state, and existing listing metadata where appropriate. **Do not add default binds, action declarations, individual setting defaults, setting groups or setting-specific availability rules to ModuleInfo.**

Module settings and bindings are independent declarations, even when a setting is present on every module. Do not turn ModuleInfo into a container for feature configuration.

Acceptance: a new simple module does not need a registration block, redundant setting helper calls, manually created GUI objects or unnecessary lifecycle overrides. The existing modules use the new API directly.

## 2. Canonical setting declarations and annotations

Relevant files: `config/SettingDef.java`, `SettingDefProvider.java`, `SettingOwner.java`, `config/values/*`, `config/common/*`, `registry-processor/CombatantIndexProcessor.java`.

There must be one ordinary setting declaration model. A module setting, a subsystem setting, an addon setting, and a shared/common setting must not require different value types or different declaration pipelines solely because of their owner or presentation.

- Define a compact, typed declaration for a normal setting with its ID, value, default and relevant constraints. Prefer direct field declarations over registering the same object again in a constructor or initializer.
- Use field annotations for static metadata when they actually reduce boilerplate. Possible concerns include shared metadata, explicit IDs, semantic grouping, localization options and stable serialized names. Do not require annotations for every dynamic condition or introduce a string-based expression language.
- Keep dynamic options, availability checks, computed defaults and business rules in typed functions or domain objects. Avoid method-name strings and reflective lookups on hot paths.
- Keep the persisted key, semantic identity and translation key distinct. Use sensible conventions so ordinary declarations do not repeat the same ID in multiple places. Existing meaningful persisted IDs must not change accidentally when a Java field is renamed.
- Use enums for fixed mode sets; retain string-based options only where choices genuinely originate from dynamic content or external providers. Remove redundant enum/string mode factory APIs. Validate option identities and defaults.
- Audit value classes and eliminate duplicate implementations with equivalent semantics. Keep genuinely distinct behavior, such as a dynamic selection versus a fixed enum, rather than forcing everything into one untyped container.
- Ensure all successful mutations notify affected subscribers consistently. Remove public raw-mutation paths that bypass validation or change notifications.

### 2.1 Common settings: annotation, not a separate type

A common setting is an ordinary setting with reusable semantic/translation metadata. It is not a distinct family of config values, setting factories or GUI components.

- Replace the `CommonSettingSchema` / `CommonBooleanGroupSchema` hierarchy and `*Common` helpers with a common-setting annotation applied to the normal setting declaration. A name such as `@CommonSetting` is illustrative; choose a minimal final name and contract.
- Resolve the common translation identity and any genuinely shared static metadata once during schema construction. Use the same value instance, validation, availability, persistence and change observation as for an ordinary setting.
- A common annotation must work on normal scalar values, enum values, bind values and group declarations without changing their type. Do not introduce `CommonBooleanValue`, `CommonNumberValue`, a common-only group class or a parallel common-setting registry.
- Where several modules share a domain model, enum or default set, reuse the normal typed domain declaration. Keep that domain logic independent of localization and the common annotation. Local defaults or constraints can differ when appropriate.
- Inspect `CommonSettingSchemas` and implementations such as rotation settings, `CombatPriority`, `FakeLagFlushOn`, `CombatProtocolHeuristicSources` and `TargetFilters`. Remove wrappers whose sole purpose is implementing the common-schema interface. Retain and refactor real domain enums or behavior.
- Migrate every common-setting call site. Delete the old interfaces, helper overloads and obsolete translation registration machinery. Do not maintain a compatibility common type.

### 2.2 GroupSetting: replace the boolean-map architecture, not just its collection

Inspect `GroupSetting`, `BooleanMapValue`, `TargetFilterValue`, `TargetFilters`, `SettingFactory.targetFilterGroups`, `UnifiedSettingRenderer`, and their actual consumers before designing the replacement. The current GroupSetting is a boolean multi-selection editor, not a general settings group. Its TODO about nested forms does not describe its current data model.

Current implementation problems:

- `BooleanMapValue.getAll()` returns its writable backing map. `set(String, boolean)` admits unknown keys, and both `set` and `fromJson` mutate without publishing `changed()`. A group edit can therefore bypass change notifications and validation.
- `GroupSetting` stores `Predicate<String> optionVisibility`, computes a list of visible option IDs, and toggles the underlying map. Its `toggleOption` tests visibility but does not itself enforce the complete availability contract. Member restrictions live in presentation code.
- `SettingFactory.targetFilterGroups` special-cases TargetFilterValue and manufactures four GroupSetting instances over one shared value. The section membership, visibility, labels and domain rules are coupled to a particular GUI factory.
- `TargetFilterValue.get` overrides the effective players-only/mobs-only values while the underlying map can still contain different raw values. Distinguish configured intent from effective state explicitly.

Required design:

- Introduce a purpose-built typed group declaration and member model. Do not expose `Map<String, Boolean>`, `LinkedHashMap`, raw mutable collections, string-key lookups or double-brace map initializers as the normal authoring or access API. A map may remain an internal index or serialization representation if justified.
- Distinguish a semantic group (ordered collection of ordinary settings, potentially nested and heterogeneous) from a multi-selection value (a compact typed set of selectable options). Both must be first-class in the same declaration system, rather than forcing every group to contain booleans or converting every flag to a heavyweight standalone setting. Use typed members, enum keys or dedicated handles for normal access. A single boolean option set can use compact primitive storage; avoid unnecessary boxing in hot gameplay checks.
- Provide concise declarations of stable member IDs, defaults, order, translation identities and member-level visibility/editability/applicability/validation. Conditions can reference typed sibling members. Reuse normal setting declarations for heterogeneous children and expose one value owner; do not copy child state into GUI groups.
- Replace TargetFilterValue inheritance and the GUI factory's hardcoded TargetFilters branch with a normal typed domain declaration. Preserve four logical sections (GENERAL, PLAYERS, MOBS, MARKED) and shared persisted state. Preserve intentionally different filter semantics, including player-only restrictions and only/ignore priority. Do not treat every pair as a universal mutual exclusion: the existing `TargetFilterSettingsTest` specifically exercises imported conflicting flags and the ability to resolve them. Make the effective policy and permitted edits explicit in the model rather than inferring them from hidden controls.
- Migrate real module declarations (e.g. KillAura, AutoAttack, WorldTweaks), protocol heuristic groups and other existing group users. Domain rules belong to the domain, not a switch in the setting factory.
- Each successful change publishes a consistent notification; bulk load and batch edits validate before publication. Unknown members cannot be inserted, and rejected writes must not silently mutate data. Expose read-only snapshots and stable member references. Group-level availability may restrict members, but member-specific failures and refusals must identify the member.
- Remove BooleanMapValue and obsolete group/common helper APIs after migrating all callers. Do not keep a second map-based group model as a compatibility layer. Update the existing group presentation integration mechanically to consume the new model; visual design is outside this assignment.

Acceptance: migrate the existing `TargetFilterSettingsTest` to assert domain/model behavior rather than constructing GUI wrappers or reflecting into Module internals. Verify shared state between sections, visibility transitions, fixed effective flags, resolution of conflicting imported values, group/member change notifications, invalid IDs and prohibited writes. Demonstrate both a real multi-selection group and an ordinary heterogeneous setting group.

### 2.3 ModeSetting: unify selection semantics

Inspect `ModeSetting`, `ModeValue`, `EnumValue`, `SettingFactory`, `UnifiedSettingRenderer`, `CooldownRulesSetting`, and the `ExternalModeValue<T>` implementation in `XaeroMapSettingsPanel`.

- ModeSetting currently has mutually exclusive nullable `modeValue` and `enumValue` fields, with separate branches for IDs, labels, selection, serialization and deserialization. Replace that split with one typed selection contract. Fixed enums and provider-backed selections can have distinct implementations, but must expose the same selection semantics without requiring a presenter to know which implementation it received.
- The current `selectId` uses `ModeValue.fromJson` or `EnumValue.setById` for a user edit. Separate normal selection from codec decoding. A selection request must return a meaningful accepted/unchanged/rejected result, and must never report success or fire change feedback for a rejected option.
- Move ModeSetting's `onChange` out of presentation. Existing `CooldownRulesSetting` uses callbacks for scope/trigger/block edits; inspect that composite editor and ensure actual mutations commit exactly once through the owning model, including load, commands and direct writes. Remove GUI-driven reserialization as a side-effect mechanism.
- Static modes should normally use enums with stable serialized IDs, not repeated strings. Dynamic content (such as external provider choices) uses a typed option source, not a fake enum or a bespoke GUI-specific subclass. Options expose identity, typed value, localization/label, visibility, editability and an explicit refusal reason. Keep value choice separate from the presentation style (dropdown/segments/etc.).
- `ModeValue.getOptions()` currently appends a missing persisted selection to the available list; `normalizeValue` accepts arbitrary nonblank dynamic strings up to its length limit. A missing persisted selection must remain distinguishable from a currently selectable option. Preserve configured intent when appropriate, report unavailability, and reject new invalid interactive selections. Define the effective fallback explicitly; do not silently select the first option or erase the saved preference.
- Reject duplicate option IDs, ambiguous aliases, empty static option sets and invalid defaults at declaration/registration. Remove reflective fallback between `EnumValue.IdProvider.id()` and `getId()`; choose one canonical ID contract and migrate enums directly. Do not retain both methods merely for legacy compatibility.
- Notify consumers of changes to the option set and selection; avoid rebuilding lists and executing providers repeatedly on hot paths. Handle provider exceptions using the existing failure system, not an apparently valid empty option list. Distinguish a real empty provider result from a provider failure.
- Audit all `mode`, `modeSetting`, `enumMode`, `enumSetting`, `modeCommon`, `enumCommon` consumers and direct `new ModeSetting` construction. Migrate subsystem settings, external values and composite settings as well as modules. Remove redundant factories and legacy selection paths. Do not introduce a parallel selection system while leaving old callers in place.

Acceptance: verify fixed enum selection, dynamic option appearance/disappearance, a disabled option with a localized reason, invalid IDs, duplicate IDs, rejected writes, profile restoration, and actual owner-side callbacks. The same selection model serves all callers without GUI-specific branching.

## 3. Configuration model independent of presentation

Existing TODOs in `SettingDef.java:24`, `SettingOwner.java:14`, `Setting.java:25` and `SettingFactory.java:14` explicitly call for separation of semantic metadata, ownership, localization, binding and availability from presentation.

- Remove `features.gui.*` imports from Module and the configuration model. `Module.postInit()` must not instantiate GUI `Setting` objects as a prerequisite for registration. `getConfigValues()` must not derive the configuration schema from GUI objects. Replace `syncSettingsAfterLoad()` and its `toJson()`/`Setting.load()` round trip with proper model notifications and side-effect execution.
- The model owns typed values, immutable declaration metadata, identity, validation, observation, defaults and state. A screen is a consumer, never the owner of the persisted value or the gameplay binding.
- Establish stable owner/setting/member identity and an owner lifetime. Stale references must not mutate a replacement owner after unregister/reload. Extension settings must follow the same declaration and removal path.
- Remove presentation-specific types from `SettingDef`, including direct references to GUI picker classes. Expose semantic content/category information when needed, not component names, geometry, animation or layout properties.
- Keep one mutation and validation path for direct Java writes, commands, config/profile loading, addon calls and UI bindings. Different operations can have explicit policies (interactive write versus loading persisted intent) but cannot bypass structural validation.
- Use the existing subscription infrastructure; state and subscriptions must work before a screen exists. Dispose subscriptions on owner removal. Avoid rebuilding lists/maps on every read or repeatedly scanning annotations during a frame.

## 4. Availability, restrictions, validation and reasons — mandatory

Current `SettingDef.unavailableWhen(...)` catches predicate exceptions and treats the setting as available. An empty reason can also effectively remove a restriction. Availability and failure state are currently entangled with the GUI `Setting` class.

### 4.1 Distinct semantic states

Model these independently, using one coherent status contract rather than numerous booleans and interchangeable strings:

| State | Meaning |
|---|---|
| Visibility | Whether a consumer should display the setting. Hiding alone does not prohibit mutation. |
| Editability | Whether a requested change is permitted right now. A refusal must include a reason. |
| Applicability | Whether the saved value is effective under current runtime conditions. An inactive value may remain editable for later use. |
| Validation | Whether a proposed value is valid, including type, range, options, constraints and dependent values. |
| Health | Whether the setting or its owner is operational, failed, quarantined or recovering. |

Do not treat an unavailable setting as a programming failure. Do not use an empty error string as a success flag. A prohibited change, a bad user value, an unavailable feature and an unexpected exception are different outcomes.

### 4.2 Declaration and evaluation

- Provide an ergonomic declaration API for restrictions with mandatory meaningful reasons. The usual declaration should be short; a module must not implement an availability state machine itself. Support static restrictions and typed dynamic checks. Use annotations only for genuinely static metadata; complex conditions remain typed Java code.
- Support restrictions at owner, group, member, setting and individual option levels where needed by actual features. Examples: a required capability is missing; a setting is read-only under a particular mode; an option conflicts with another option; a value cannot be applied until a world is present.
- Compose multiple restrictions deterministically instead of overwriting previous predicates. Define precedence and whether a consumer receives the primary reason or multiple reasons. Reasons must be localizable (stable reason code/key with typed arguments), not hardcoded English in every module.
- Evaluate on the correct owner thread. Reevaluate when relevant values or runtime conditions change; invalidate affected state when its dependencies change. Do not introduce unconditional per-frame reevaluation of every setting, global scans or cyclic dependency recursion. Detect invalid dependency declarations and report them clearly.
- Never fail open on an exception. If a restriction cannot be evaluated safely, block the affected operation, report the actual incident through the existing failure system, and expose an explicit diagnostic reason. Missing or broken reason providers must not turn a prohibition into permission.

### 4.3 Mutation contract

- Provide a typed mutation result that distinguishes applied, unchanged, prohibited, invalid and failed operations (exact names are implementation details). Provide the reason and incident identity when relevant. Do not make ordinary validation failure an exception-driven control flow.
- Enforce edit restrictions at the model write boundary, not just by greying out a widget. Commands, direct value writes, addons and bindings must not silently bypass them. Any internal operation with different authority must use an explicit, narrow policy; no general `force` switch exposed to every caller.
- Distinguish storing a valid user preference from applying its effects. A temporarily unsupported option may remain persisted if intentional, but it must not become effective while prohibited. Loading a profile must not erase a valid preference just because a capability is temporarily missing. Hard invariants must still be enforced on load.
- Reject invalid candidates before changing live state. For multi-value updates, validate the prospective consistent state, avoid partial mutation on predictable validation failure, and report any failure of side effects honestly. Do not claim atomic rollback of external effects that cannot be rolled back.
- Cover all value kinds: numbers including non-finite inputs, enum/option membership, strings, binds, collections, groups and custom types. Define clamp versus reject explicitly and consistently. Do not silently drop malformed values while claiming successful application.
- Failed or rejected operations must not publish a false success, trigger inappropriate callbacks, publish a change notification unnecessarily, or enqueue persistence of an unintended value.

Acceptance: the same restriction and localized reason are available to all consumers; blocked edits leave the value unchanged; applicability can change independently of editability; group member restrictions cannot be bypassed by group mutation; a predicate exception is reported and cannot enable the affected setting.

## 5. Complete error isolation, diagnostics and recovery — mandatory

Relevant files: `runtime/error/ErrorHandler.java`, `FailureRegistry.java`, `FailureIsolation.java`, `FailureExecution.java`, `FailureBoundary.java`, `FailureEvents.java`, `features/command/impl/ErrorsCommand.java`, plus actual module/config/action call sites.

The existing error infrastructure already provides incident IDs, explicit boundaries, quarantine and recovery states. Complete it rather than replacing it with another unrelated exception manager.

- Remove the dependency of model-level error handling on GUI `Setting` objects. `FailureIsolation.reportSetting()` currently uses the widget instance as the error key; the incident must instead belong to the actual model setting/member and its owner lifetime. Recreating a UI must not clear, duplicate, or resurrect an incident.
- Separate module failures, setting/model failures, component/service failures, and presentation failures. A widget failure must not automatically corrupt the corresponding value; a failing optional setting must not unnecessarily disable the entire module. Only isolate a component when its boundary can establish a safe state; otherwise propagate the failure.
- Make boundaries explicit at registration and execution. Preserve the existing distinction between `ISOLATE` and `PROPAGATE`, fatal error handling and interruption semantics. Remove blanket catch-and-ignore blocks, false successes and arbitrary fallback values that hide actual failures.
- Standardize failure reporting: stable incident ID, owner and component identity, phase, cause, state, occurrence count and a concise user-facing reason. Keep bounded history and avoid repeated stack trace creation/log spam for one active incident. Dispose active failure records when their owning lifetime ends.
- Expose a neutral diagnostics and health-query API. Commands and presentation can display the same incident; the core must not construct chat layouts, tooltips or sounds. Existing notification and sound listeners may consume semantic state changes.
- Quarantine must stop the failing operation, release owned resources where required, and leave the rest of the client operational when isolation is valid. Cleanup must be idempotent and must not repeatedly execute a failed cleanup callback. Track cleanup failure separately; do not claim recovery is safe if cleanup is incomplete.
- **Fix `FailureIsolation.retrySetting()`: it currently calls `beginRecovery()` followed immediately by `recovered()` without validating the failed operation.** Recovery must execute an appropriate real validation/reinitialization operation within a recovery scope. Clear the active incident only after success. If retry fails, return to quarantine with the actual error; if recovery cannot safely be attempted, return the reason and keep the incident.
- Distinguish clearing diagnostic history from recovering an active component. Do not provide a reset method that bypasses failure isolation. Recovery should not overwrite the persisted user preference solely because the component was quarantined.
- Audit error propagation in configuration loading, setting observers, dynamic option suppliers, restriction predicates, module discovery, lifecycle callbacks, action execution, commands, addon hooks and owned services. Use normal typed refusals for expected invalid input and transient unavailability. Preserve meaningful failure context at the caller.

Acceptance: deliberately failing a single restriction, observer, setting callback, module lifecycle callback or command demonstrates the correct boundary, stable incident and diagnostic reason. UI recreation cannot clear model incidents. Successful retry is verified; unsuccessful retry stays blocked; unrelated components remain operational when isolation is safe.

## 6. Module registry and lifecycle

- Split discovery/registration, runtime activation and persistence. Use the existing `OwnerScope` for ownership, cleanup and activation gates rather than adding a second lifetime framework.
- Consolidate `setEnabled`, `setEnabledFromConfig`, `setEnabledInternal`, `setEnabledManual`, `setEnabledFromKeybind`, `setRuntimeEnabledTransient`, `toggleFromKeybind` and related helpers. `setEnabled` and `setRuntimeEnabledTransient` currently duplicate callback execution and transition logic.
- Maintain a clear distinction between persisted desired state, actual runtime state, availability, and failure/quarantine. A temporary suspension or panic must not be saved as an ordinary user disable. Define activation source only where it has real semantic value; remove redundant state/setters.
- Centralize transition checks, thread ownership, extension veto semantics, callback order, notifications, persistence and cleanup. An unavailable module must return a reason when activation is refused. Publish a successful state only after the actual transition succeeds.
- Remove empty base callbacks where no longer useful (`onKey`, `onTick`, `onFrame`, etc.). Register actual subscribers, not all modules for all phases. Reuse `@EventHandler` for real events. Do not create a second rendering dispatcher or move visual callbacks into a generic event system.
- Remove direct registration of unrelated presentation providers from ModuleManager. Keep existing semantic provider mechanisms such as `@ModuleListInfoProvider`, but arrange independent registration through the appropriate owner/registry contract.
- Reduce ModuleManager to its real orchestration responsibilities; remove direct GUI dependencies and central input/notification/sound/persistence details that already have dedicated services. `ModuleNotifications`, `ModuleLifecycleSound`, and runtime ownership infrastructure already exist.
- Preserve runtime-control features and their ability to restore the client from panic. Test normal activation, veto, failed activation, shutdown, temporary suspension and restoration. Registration failure must not leave partial entries or subscriptions.

## 7. Rebuild the binding and action architecture — mandatory core work

Refactor binding settings and action registration. Inspect `KeyBindSetting`, `FunctionBindSetting`, `KeyBindValue`, `BindMode`, `InputBindingRegistry`, `InputChord`, `InputKeyCatalog`, `ModuleBindInputHandler`, and the existing module action helpers.

### 7.1 Current implementation problems

- KeyBindSetting registers bindings in its constructor, changes registration in `setParent`, and separately rebinds in `setKeyByName`, `load` and `onKeySelected`. The constructor can register under the generic value name `bind` before the actual owner is known. Assigning a parent can unbind a name that is not uniquely owned by the instance.
- FunctionBindSetting implements another registration lifecycle (`registeredName`, `refreshRegistration`, `unregister`), its own capture callback, PRESS/HOLD queries and HUD metadata. Its public `set` only changes KeyBindValue; it does not refresh the registry. Direct value edits and alternate mutation paths can leave the persisted chord and effective registration out of sync.
- KeyBindValue stores a string and only normalizes casing. InputBindingRegistry separately validates and parses it; invalid chords are silently ignored by `bind`. Consequently the stored setting may claim a chord that never registered, or an old registration may already have been removed before validation fails.
- The registry already implements typed `InputChord`, a physical-key index, focus gating and press queues. Do not discard these useful mechanisms or create a second input router. Its current string IDs and separate bind/unbind operations need an ownership-aware, atomic replacement contract.
- ClickGuiRenderer dispatches key selection separately to KeyBindSetting and FunctionBindSetting. Gameplay modules import GUI FunctionBindSetting directly. ModuleManager scans module binds separately from function actions. These are symptoms of the fragmented model.

### 7.2 Required replacement

- Define a coherent typed configurable binding model used by module toggle actions, feature-specific actions and subsystem actions. A toggle is an ordinary action with a configurable binding, not a special field in ModuleInfo. A module may have zero, one or multiple bind declarations as appropriate; avoid redundant NONE declarations and duplicated initialization. Keep module activation semantics separate from physical chord configuration.
- Use existing `InputChord`/`InputKey` as the typed representation (or improve those types in place). Parse serialized chords at persistence/command boundaries rather than carrying arbitrary strings through the model. Represent unbound explicitly. Validate the entire candidate before committing; report rejected chords with reasons. Preserve actual supported keyboard/mouse chords and existing physical-key semantics.
- Replace KeyBindSetting and FunctionBindSetting's independent registration paths with one lifecycle-owned binding registration mechanism. Register only after stable owner/action identity is known. Rebinding validates and updates the index, runtime state and configured value coherently; failure retains the previous valid state. Unregister exactly the owned binding, not unrelated generic names. Owner removal, extension removal, disable/suspension and resume must have explicit policies.
- Distinguish immutable action declaration metadata, configurable binding value, active runtime handle and presentation. Provide a compact declaration API and typed access to press/hold state or action execution. Annotations can express static declaration metadata on the relevant field/method where useful, but must not be required for dynamic behavior. Do not add bind fields to ModuleInfo.
- Reuse the current input registry's efficient physical-key indexing. Replace redundant string lookups and duplicate polling where possible. Preserve PRESS/HOLD, keyboard/mouse chords, input scope, focus, pending-edge semantics, conflict policy, and release behavior. Explicitly handle rebinding while held, stale presses after unbinding/focus change, repeated capture, and failed registration. Do not synthesize a press simply because a chord is registered while held. Where multiple alternative chords or shared bindings are currently supported, define the intended policy and retain legitimate functionality.
- Bind restrictions use the same setting model and failure contract as every other setting. Separate editing a chord from whether the action may execute; expose denial reasons for each. Validate through the same path for a GUI capture, command, direct model change, profile load and addon call. A rejected edit must not change registration or emit success feedback. Runtime-control actions (Panic) must retain their intended operation while ordinary module execution is suspended.
- Remove `setDefaultBind`, `action`/`addAction`/`bind` helper proliferation, `isActionHeld(String)` and related string accessors after migrating consumers. Do not merely move them into another large helper class. Replace presentation-dependent KeyBindSetting/FunctionBindSetting contracts in place. HUD icon, label and toggle status are optional presentation data exposed from the action's semantic state, not part of input registration or mutation logic. Consolidate existing capture integration mechanically; do not redesign the UI, animation or rendering.
- Migrate Freeze (hold key and toggle), Panic (runtime-control chords), ClickPearl, NoFall, ElytraHelper, ElytraFly, ordinary toggle-only modules, standalone subsystem bindings, command-based binding and addon actions. Audit all direct `KeyBindValue.set`, `setKeyByName`, `onKeySelected`, `refreshRegistration` and raw registry calls. All must use the canonical path or a narrowly justified low-level primitive.

Acceptance: a real module with a toggle plus several actions uses concise, typed declarations without GUI classes or ModuleInfo bind metadata. Invalid chord changes do not lose the old binding; editing or restoring a binding updates the live registry exactly once; conflicting ownership cannot unregister another action; press/hold and scope semantics remain correct; no pending event fires after removal; panic/recovery remains functional. Verify profile load, direct write, command and GUI capture against the same contract.

## 8. Annotation processing and legacy cleanup

Use `registry-processor/CombatantIndexProcessor.java` and the current generated index. Existing patterns include `@ModuleInfo`, `@ModuleListInfoProvider`, `@EventHandler`, `@ClientService`, `@CommandInfo` and `@DisableSettingI18n`.

- Validate static module metadata, unique IDs and aliases, annotated field and method types, action declarations, static setting identities and resolvable dependencies at compile time where possible. Validate dynamic or externally supplied declarations during registration. Do not claim compile-time validation of arbitrary runtime predicates.
- Resolve metadata once per class/owner lifetime; do not repeatedly scan declarations on hot paths. Respect Java access rules and existing private annotated methods; do not require a separate handwritten registration list.
- Audit all `@Deprecated`, TODO and equivalent unannotated legacy APIs in the affected core packages. Migrate call sites directly and remove the old implementation. Do not introduce a deprecation cycle for internal code that can be fixed in the same change.
- Audit actual user settings as well: remove proven duplicates, obsolete switches, configuration for removed functionality and values that no longer have a useful effect. Simplify excessive configuration where a single correct behavior is sufficient. Do not delete legitimate features or meaningful user choices solely to reduce line count. Explain removed behavior and any intentional data migration.
- Refactor the public addon module/extension interfaces directly. In `ModuleExtensionManager`, verify cleanup of partially registered extensions if `onRegister()` throws, and ensure owner removal also unregisters settings, callbacks and subscriptions. Eliminate stale hooks and duplicate APIs rather than preserving compatibility interfaces.

## 9. Command framework

After the module/configuration contracts are established, refactor `features/command/*`.

- Use one declarative command structure for typed arguments, subcommands, execution, suggestions, validation, help and usage. Consider the existing Brigadier dependency before writing another parser.
- Remove manual argument splitting and repeated switch/parse code from individual commands. Migrate the current command implementations, including ConfigCommand and WaypointCommand. Provide reusable typed arguments for existing model identities and values.
- Retain the local `@` prefix and intended command behavior. Support quoted strings, escape handling, correct suggestion ranges and cursor positions. A recognized but rejected local command must not be accidentally sent as chat to the server.
- Integrate the same availability, validation and failure results. Remove deprecated `ClientCommand.name()`, `aliases()`, `usage()` and `description()` paths after migrating consumers. Generate help and completion from the canonical declaration rather than duplicated text and logic.
- Keep command execution separate from chat presentation; do not redesign the chat UI.

## 10. Event architecture

- Remove EventBus's direct coupling to `Module`. Use the existing owner gate and explicit failure boundary as the registration contract.
- Consolidate registration and removal, validate handler signatures, and retain correct dispatch order, cancellation and inheritance semantics. Do not indiscriminately switch event execution to another thread.
- Organize event types by semantic domain where useful. Document calling-thread requirements and avoid repeated allocations/reflection during dispatch. Reuse the existing generated index if it provides an actual benefit; do not replace the dispatcher without evidence.
- Remove outdated registration paths and migrate existing event consumers. Graphics execution remains outside this assignment.

## 11. Configuration persistence

Relevant files: `ConfigSerializer`, `ConfigWriteScheduler`, `AtomicFileStore`, `ConfigProfileStorage`, `ConfigProfileBinaryCodec`, `ConfigProfileValueCodec`, `ConfigProfileDiffEngine`, `ConfigProfileChangeSet`, `ConfigServerBindings`, `ConfigurationRootManager`, `ConfigurationMigrationService`.

- Separate the value/schema model, document codecs, persistence, migration and profile application. Reuse the existing atomic store, serial persistence lane and root migration infrastructure instead of introducing a second storage subsystem.
- Unify duplicated validation and serialization rules. Report malformed data and partial failures accurately; do not silently claim success. Preserve unknown data where necessary to avoid destructive rewrites of profiles.
- Apply configuration/profile changes through the canonical model operations and their validation/availability policies. Do not trigger side effects twice or serialize values merely to notify a listener.
- Audit dirty tracking, bounded retry, cancellation, rename/delete, backup/recovery, shutdown flush, and server-profile switching. Avoid blocking normal client execution with avoidable I/O. Preserve successful durability guarantees.
- Remove superseded codecs/helpers and duplicate save/load paths directly. Do not introduce a new database or format without a concrete reason.

## 12. Optional integration and platform services

Once the primary Module/configuration work is complete, inspect non-visual integration infrastructure and platform services.

- Standardize optional-mod detection, capability checks, version compatibility and initialization/failure reporting. Audit the manual lists in `CombatantMixinPlugin`; avoid unrelated modifications to actual rendering or compatibility hooks.
- Review `util/sound`, `util/media`, `util/session`, `util/proxy`, `util/server` and `features/account` for duplicated platform adapters, resource ownership and lifecycle defects. Introduce neutral contracts only where actual implementations require them. Keep platform-specific code in the appropriate implementations.
- Reuse existing task scopes, cancellation and failure reporting. Do not introduce a universal service manager or executor. Preserve actual platform/thread affinity and external protocol behavior.
- Implement these as separate focused changes after inspecting the current code; do not turn a broad audit into a speculative rewrite.

## 13. Implementation order and acceptance

| Stage | Required result |
|---|---|
| 1 | Audit Module/configuration declarations, identify redundant APIs and prepare the canonical setting/group model. |
| 2 | Implement ordinary settings, annotation-based common metadata and the dedicated group type; migrate real existing consumers; remove old common/group paths. |
| 3 | Complete model ownership, availability, reasoned refusal, validation, failure isolation and real recovery. |
| 4 | Consolidate Module lifecycle/registry and functional binding declarations; remove remaining base-class boilerplate. |
| 5 | Complete annotation validation, addon migration and deletion of obsolete APIs/settings across the affected scope. |
| 6 | Refactor commands, events and persistence in focused changes. |
| 7 | Optional integration/platform refactors based on demonstrated problems. |

Stages may be combined or reordered when required by actual dependencies, but every merged change should have a coherent contract and migrated consumers. Avoid long-lived transitional architecture.

Definition of done for the primary scope:

- Module is substantially thinner, and its setting declarations no longer depend on GUI classes.
- `ModuleInfo` contains module metadata only; functional binds are normal independent declarations.
- Common settings use annotations on ordinary declarations. The separate common-setting types and helper families are gone.
- Setting groups and multi-selection values use dedicated typed data models, not public mutable maps. Group/member mutations validate and publish coherent changes.
- Static enum and dynamic selections share one semantic selection contract with per-option restrictions, explicit missing-selection state and owner-side change callbacks.
- Toggle and functional bindings share an ownership-aware typed action/binding model. Validation, rebinding, input state and persistence are consistent across all mutation paths; no duplicate GUI-owned binding registration.
- Availability, edit restrictions, applicability, validation and failure state are explicit. A forbidden change returns a reason and cannot be bypassed through another ordinary write API.
- Exceptions are not silently converted into permission or success. Recovery is confirmed by an actual successful operation.
- Existing consumers, including addon interfaces, use the canonical APIs directly. Redundant/deprecated implementations have been removed rather than wrapped.
- The existing build and relevant checks are run where available; report any unverified behavior. Verify real module, configuration, binding, restriction, failure, recovery and panic scenarios rather than only testing isolated new abstractions.
