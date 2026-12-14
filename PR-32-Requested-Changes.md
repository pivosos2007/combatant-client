# PR #32 — Requested Changes

I reviewed the current implementation at commit `fc112f1e`.

The overall direction is good. Typed mutation and load results, the separation of persisted intent from interactive edits, annotation-based common settings, unified selection contracts, `ActionBind`, and model-based failure identity are all improvements worth keeping.

I do not expect the entire Core Architecture Refactoring assignment to be completed in this PR. Incremental changes are acceptable. However, several parts of the current implementation violate the guarantees introduced by the new APIs themselves. These issues should be resolved before merging the current PR.

## 1. Propagate actual mutation results through every consumer

**Blocking — `UiSettingBinding.java`, `ConfigValue.java`, `MutationResult.java`**

`ConfigValue.set()` now returns a `MutationResult`, but `UiSettingBinding.DirectModel.set()` discards it:

```java
@Override
public void set(T value) {
    authority.set(value);
}
```

The commit operation subsequently returns `COMMITTED` regardless of whether the model actually accepted the mutation.

A model returning `PROHIBITED`, `INVALID` or `FAILED` without throwing an exception therefore produces a false successful UI transaction. This breaks the authoritative model contract and the existing acknowledged UI transaction architecture.

Required changes:

- Propagate the actual mutation result through the existing binding and transaction contracts.
- Distinguish applied, unchanged, prohibited, invalid and failed mutations.
- Preserve the existing revision, stale-edit, ownership and transaction-consumption guarantees.
- Never send a successful mutation acknowledgement for a rejected write.
- Do not publish change feedback, persistence requests or successful action notifications for a rejected operation.
- Audit other consumers of the newly introduced `MutationResult`, including commands, presenters, action bindings, profile application and direct Java callers.
- Do not introduce another mutation result abstraction or a parallel transaction system.

An unchanged operation may be successfully completed without publishing a change. It must not be reported as a state modification.

Add tests where a model rejects an otherwise valid UI proposal without throwing an exception.

## 2. Close mutation bypasses in FlagSetValue

**Blocking — `FlagSetValue.java`, `TargetFilterValue.java`**

The new typed flag model still exposes its mutable backing map through the inherited `ConfigValue.get()` method.

Although `getAll()` returns a read-only view, the following remains possible:

```java
flags.get().put("unknown", true);
```

This bypasses validation, member restrictions, revision updates, subscriptions and persistence invalidation.

Additionally, individual member mutations call `checkMemberEdit()`, while whole-map mutations through the inherited `set()` or `mutate()` methods do not enforce the same member-level restrictions.

Required changes:

- Remove every public path exposing writable backing collections.
- Enforce member restrictions during both individual and bulk mutations.
- Validate the complete prospective state before committing a group mutation.
- Reject unknown interactive member IDs instead of silently ignoring them.
- Validate duplicate member IDs, invalid declarations and invalid defaults.
- Ensure rejected group operations leave the configured state unchanged.
- Publish one coherent revision and notification for a successful batch mutation.
- Ensure membership is validated against the actual declaration, not merely an equivalent string ID.
- Keep configured intent and effective values explicitly separate.
- Ensure serialization preserves the intended configured state according to the domain's persistence policy.

The internal representation should preferably use compact typed storage where practical. A primitive bitset or enum-indexed representation would be more appropriate for fixed flag groups than repeated string lookups and boxed booleans.

The immediate requirement is to make the existing model correct. The complete heterogeneous setting-group architecture can be delivered in a subsequent iteration.

## 3. Complete the interactive versus persisted selection contract

**Blocking — `ModeValue.java`, `EnumValue.java`, `ProviderSelectionValue.java`, `Selection.java`**

`ModeValue.select()` validates dynamic option membership, but direct `set()` and `mutate()` calls only validate that the dynamic string is nonblank and within the length limit.

Consequently, a caller can interactively assign an unavailable or entirely nonexistent option by bypassing `select()`.

Required changes:

- Enforce identical interactive validation through every public mutation path.
- Preserve unavailable persisted selections only through the explicit load policy.
- Keep configured selection, available options and effective selection distinguishable.
- Reject invalid static defaults and empty static option sets during declaration.
- Reject duplicate option IDs and ambiguous aliases.
- Do not silently replace invalid defaults with the first available option.
- Do not append unavailable persisted selections to a list presented as currently selectable options.
- Report provider failures through the existing failure system rather than treating them as ordinary empty option sets.
- Ensure provider failures do not become ordinary validation failures with misleading reasons.
- Avoid repeatedly evaluating the same dynamic provider during one selection transaction.

The final selection architecture should support fixed enums and dynamic typed providers through the same semantic contract without requiring presentation code to determine the underlying implementation.

Full migration of all remaining static string modes can continue in later iterations, but the currently introduced selection contract must already be consistent.

## 4. Fix external provider mutation consistency

**Blocking — `ProviderSelectionValue.java`**

`writeValue()` currently updates the internal value before resolving and applying the external option:

```java
value = next;

if (applier != null) {
    T found = findById(next);
    if (found != null) {
        applier.accept(found);
    }
}
```

This creates several inconsistent states:

- If the external applier throws, the internal value has already changed.
- If the option disappears between validation and application, the external write may never happen while the operation still reports success.
- A provider failure may be interpreted as an unavailable option.
- An externally backed selection can lose preserved intent because `toJson()` reads through `get()`, which prefers the external current value.

Required changes:

- Resolve and validate the candidate against one consistent option snapshot.
- Define the authoritative configured state and the effective external state.
- Commit internal state only when the relevant operation has actually succeeded.
- Report external application failures accurately.
- Do not promise atomic rollback of external side effects unless rollback is actually supported.
- Preserve unavailable configured intent independently of the current effective external value.
- Ensure direct mutations and persisted loads use the same external application contract.
- Define how external changes invalidate the selection and notify its observers.

Add tests for disappearing options, throwing providers, throwing appliers, external state changes and restoration of unavailable persisted selections.

## 5. Enforce health, ownership and lifetime at the model write boundary

**Blocking — `ConfigValue.java`, `SettingFailure.java`, `SettingStatus.java`**

The new `mutate()` implementation checks disposal, structural validation and edit restrictions, but it does not enforce the setting's failure or quarantine state.

`SettingFailure.canRun()` exists, yet the canonical mutation path does not use it.

Additionally, `applyLoaded()` does not check whether the value has been disposed.

Required changes:

- Enforce model health and owner lifetime at every mutation boundary.
- Prevent stale or disposed values from being modified through `fromJson()`, direct writes or composite operations.
- Prevent ordinary interactive mutations of quarantined settings.
- Define a narrow and explicit recovery policy for operations performed inside a recovery scope.
- Keep persisted-intent loading distinct from applying effects to a failed or unavailable component.
- Ensure owner removal releases subscriptions, registrations and active failure records.
- Enforce the documented owner-thread requirements rather than merely describing them in comments.
- Audit subclass-specific mutation methods and composite value operations for equivalent guarantees.

Do not introduce a general-purpose force-write mechanism that bypasses these checks.

## 6. Complete the typed failure contract for mutations and observers

**Blocking — `ConfigValue.java`, `MutationResult.java`, `LoadResult.java`**

The canonical mutation path currently catches exceptions from normalization and converts them into invalid-value results, but exceptions from `writeValue()` and `changed()` do not receive equivalent handling.

An unexpected programming failure is not necessarily an invalid user value.

Additionally, `changed()` catches observer exceptions, removes the failing observer and logs the exception. The original mutation can still report success without exposing the failed observer through the existing diagnostics system.

Required changes:

- Distinguish expected validation failures from unexpected implementation failures.
- Report unexpected failures with the appropriate owner, component, phase and incident identity.
- Preserve the existing fatal-error and interruption propagation semantics.
- Do not silently detach failed observers without an explicit failure and recovery policy.
- Distinguish optional observers from observers responsible for maintaining required state invariants.
- Report whether a failure occurred before or after a state change.
- Do not claim that every failed mutation leaves state unchanged when an external side effect or observer may already have executed.
- Ensure required side-effect failures cannot be hidden behind an ordinary `APPLIED` result.

Do not attempt to provide universal transactional rollback for arbitrary external operations. The result contract must describe what actually happened.

## 7. Make binding replacement genuinely ownership-aware and consistent

**Blocking — `ActionBind.java`, `InputBindingRegistry.java`, `KeyBindValue.java`**

The introduction of `ActionBind` is a useful improvement, but its registration currently relies on a post-mutation subscription.

The configured chord is changed first, and `sync()` subsequently calls `replaceOwned()`. If registration fails because the ID belongs to another action, the implementation only logs the conflict.

The configured chord can therefore claim a successful change even though the live input registry did not accept it.

There is also a more serious ownership issue: `ActionBind` consumes presses and queries held state using the string binding ID. A bind that failed to acquire ownership can potentially access the registration belonging to another bind.

Required changes:

- Validate ownership and registration before committing the configured binding value.
- Make registration replacement and configured value mutation one coherent operation.
- Preserve the previous valid binding when replacement fails.
- Return a typed refusal or failure instead of only logging the problem.
- Use an ownership-aware registration handle for runtime input queries.
- Prevent a failed or detached action from consuming another action's queued input.
- Reserve stable action identity even when the action is currently unbound.
- Prevent legacy raw `bind()` and `unbind()` operations from modifying registrations owned by another action.
- Validate the complete chord before removing or replacing an existing registration.
- Make failed attachment leave the action in a correctly detached state.
- Prevent duplicate or conflicting attachment from silently succeeding.
- Ensure subscriptions and owned registrations are released together.

`InputBindingRegistry` should remain the authoritative physical-key index. Do not create a second input router.

The configured representation should ultimately use `InputChord` rather than repeatedly parsing serialized strings. Parsing and serialization belong at command and persistence boundaries.

## 8. Fix action execution gating and pending input semantics

**Blocking — `ActionBind.java`, `InputBindingRegistry.java`**

`isPressedOnce()` and `isHeld()` consult `executionGate`, while `isPressedAllowScreen()` and `isHeldAllowScreen()` bypass it.

The ability to execute while a screen is open is an input-scope decision. It must not automatically grant permission to bypass the action's execution restrictions.

Furthermore, a denied execution gate currently prevents consumption of a queued press without necessarily invalidating it. A press received while an action is prohibited may therefore remain pending until the action becomes available again.

Required changes:

- Separate input scope, physical input state and execution permission.
- Apply execution restrictions consistently to action execution paths.
- Introduce an explicit policy for runtime-control actions that must remain available during suspension or panic.
- Keep HUD physical-state queries separate from executable action queries.
- Prevent stale queued actions from executing after disable, suspension, removal or a relevant focus transition.
- Preserve valid PRESS/HOLD semantics and existing physical-key behavior.
- Do not synthesize press events during rebinding while a key is held.
- Report execution-gate exceptions through the existing failure infrastructure.

Add tests for failed attachment, ownership collision, rejected rebinding, removal while held, focus transitions, prohibited queued presses and panic recovery.

## 9. Fix annotated ActionBind discovery

**Blocking — `Module.java`, `scanAnnotatedSettings()`**

The current implementation initially requires the annotated field type to be assignable to `ConfigValue`:

```java
if (!ConfigValue.class.isAssignableFrom(field.getType())) {
    throw new IllegalStateException(...);
}
```

Later, the same method contains a branch intended to handle `ActionBind`:

```java
if (raw instanceof ActionBind actionBind) {
    ...
}
```

However, `ActionBind` does not extend `ConfigValue`. An annotated `ActionBind` field is therefore rejected before reaching its intended handling branch.

Required changes:

- Correct the field declaration validation.
- Ensure annotated action declarations are discovered and registered exactly once.
- Validate the actual annotation/type combinations.
- Prevent partial registration when declaration validation fails.
- Validate duplicate setting IDs, persisted keys and action identities before publishing the owner.
- Add a test using a real annotated `ActionBind` field.

The final solution should reuse the existing annotation processor and generated discovery infrastructure. Do not expand runtime reflection into a second independent registration framework.

Moving discovery to the generated index may be completed in a subsequent iteration, but the current discovery implementation must work correctly.

## 10. Fix module transition result semantics

**Blocking — `Module.java`, `ModuleManager.java`**

Consolidating lifecycle transitions into `transition()` is a good change, but several paths still violate the new result contract.

An off-thread call currently schedules a transition and immediately returns `PROHIBITED`:

```java
mc.execute(() -> transition(state, source, persist));
return MutationResult.prohibited(...);
```

This reports that the operation was refused even though it may execute successfully later.

Additionally, the enable-veto path can modify the persisted desired state and activation source before returning `PROHIBITED`.

Required changes:

- Do not schedule an operation that is simultaneously reported as rejected.
- Either require execution on the correct owner thread or expose an explicit deferred operation contract.
- Do not modify persisted intent when an activation request is vetoed unless a separately defined policy explicitly requires that behavior.
- Keep desired activation state, actual runtime state, transition state and activation source independent.
- Ensure failure during activation cannot leave the module incorrectly published as enabled.
- Handle failures in lifecycle observers and extension callbacks consistently.
- Ensure failed deactivation and cleanup have explicit, distinguishable outcomes.
- Preserve temporary suspension and panic semantics without persisting an involuntary disable.
- Define reentrant transition behavior and prevent duplicate lifecycle callbacks.
- Ensure cleanup and registration failure cannot leave partially active owners.

Add tests for vetoed activation, vetoed deactivation, off-thread requests, failed cleanup, reentrant transitions, temporary suspension and restoration.

The complete reduction of Module and ModuleManager can continue in further iterations.

## 11. Complete real setting recovery

**Blocking — `SettingFailure.java`, `FailureIsolation.java`, `Setting.java`**

The existing immediate `beginRecovery()` followed by `recovered()` implementation has been improved, but the replacement is still insufficient.

Both model and presentation recovery rely heavily on re-decoding the current value:

```java
value.fromJson(value.toJson())
```

A successful serialization round trip does not demonstrate that the operation which caused the incident is now operational.

For example, it does not necessarily validate a failing observer, external applier, option provider, binding registration or presentation callback.

There are also two competing recovery paths: `SettingFailure.retry()` and `FailureIsolation.retrySetting()`.

Required changes:

- Establish one canonical model recovery contract.
- Recover the operation or component that actually failed.
- Validate recovery inside the existing recovery scope.
- Clear the active incident only after the required validation or reinitialization succeeds.
- Keep the incident active when recovery cannot safely be performed.
- Ensure unsuccessful recovery returns to quarantine with the actual failure.
- Do not treat the absence of a serialization error as successful recovery.
- Do not treat ignored or incomplete load results as proof of successful recovery.
- Remove serialization round trips used solely as a substitute for proper recovery.
- Ensure model-originated failures reach a valid recoverable or quarantined state.

Ordinary restrictions and temporarily unavailable options must not be mistaken for programming failures. A valid business-rule refusal is not itself a reason to quarantine a setting.

Add regression tests where the original operation continues throwing during retry, and where the operation becomes healthy before a subsequent successful retry.

## 12. Separate presentation failures from model failures

**Blocking — `FailureIsolation.java`, `SettingFailure.java`, `Setting.java`**

Keying model incidents by the underlying configuration value is better than keying them by a transient widget. However, `FailureIsolation.reportSetting()` now associates presentation failures with the configuration value whenever the widget has one.

This means a rendering, layout or input-handling failure in a presenter can quarantine an otherwise healthy model value.

Required changes:

- Distinguish presentation failure identity from model failure identity.
- Associate model incidents with the actual model owner, setting and lifetime.
- Associate presentation incidents with the relevant presentation component or lifetime.
- Do not quarantine a healthy persisted value merely because its widget failed.
- Do not allow recreating a widget to clear an actual model incident.
- Keep graphics/backend failures subject to their existing propagation rules.
- Remove the remaining dependency of neutral model diagnostics on GUI `Setting` objects as the corresponding architecture is migrated.

A presentation component may consume model health and diagnostic information, but it must not become the authority over model recovery.

## 13. Propagate configuration load outcomes correctly

**Blocking — `ConfigSerializer.java`, configuration profile consumers**

`applyJsonValue()` now examines `LoadResult`, which is an improvement. However, `applyJsonObjectOutcome()` and `applyJson5MapOutcome()` discard its returned success/failure status.

The aggregate result only tracks missing values and legacy aliases.

As a result, invalid values and failed loads may not be reflected in the overall document outcome. A legacy migration or subsequent save may proceed without correctly accounting for rejected data.

Required changes:

- Propagate individual load outcomes into the document/profile application result.
- Distinguish applied, unchanged, preserved intent, ignored, invalid and failed data.
- Do not silently report successful application of a malformed configuration.
- Preserve rejected or unknown persisted data where necessary to prevent destructive rewrites.
- Do not schedule migration saves solely because an alias was encountered if the associated value failed to load.
- Audit profile application and legacy migration paths for discarded results.
- Avoid duplicate application callbacks and unnecessary serialization round trips.
- Ensure persistence diagnostics identify the affected document, owner and setting.

Full persistence architecture cleanup can continue later, but the current typed load result must have an actual effect on its consumers.

## 14. Complete availability semantics and localized reasons

**Required contract corrections — `ConfigValue.java`, `SettingDef.java`, `SettingStatus.java`, `Setting.java`, `Restriction.java`**

The new semantic status model is a good foundation. However, applicability, editability and health are still partially collapsed into presentation-facing availability checks.

For example, `ConfigValue.unavailableReason()` considers applicability and health but does not expose edit refusal as part of that particular contract. Existing presenters can therefore appear available while the model rejects their edits.

There are also remaining string-based reason suppliers alongside typed `Reason` declarations.

Required changes:

- Keep visibility, editability, applicability, validation and health independent.
- Ensure existing presenters consume the appropriate status rather than interpreting one generic availability flag.
- Provide the actual refusal reason when an operation is prohibited.
- Preserve reason arguments and incident identity when presenting diagnostics.
- Define deterministic composition of multiple restrictions.
- Never allow a missing or throwing reason supplier to convert a prohibition into permission.
- Ensure restrictions on individual options and group members are reflected consistently in presentation and enforced at the model boundary.
- Add or update the required EN/RU translations for newly introduced reason codes.
- Avoid evaluating unrelated status predicates repeatedly during a single operation.

The complete dependency-driven invalidation architecture may be delivered later. Correct enforcement and meaningful reasons are required now.

## 15. Review changes outside the assigned scope

The PR also includes modifications to animation infrastructure, UI runtime internals, Javet lifecycle, RHI resource management, Vulkan/OpenGL backends, Sodium integration and shader code.

These are outside the primary Module/configuration refactoring assignment and can overlap with ongoing renderer and UI runtime changes.

Please separate unrelated graphics changes from the core refactoring where practical.

For any graphics change that needs to remain in this PR:

- Explain the specific defect being fixed.
- Explain why the change is necessary for the current core iteration.
- Preserve existing renderer contracts and ownership semantics.
- Do not introduce competing animation or resource management implementations.
- Provide relevant verification.
- Avoid unrelated dependency upgrades.

In particular, the Sodium 0.9.4 upgrade and associated shader/mixin changes should be treated as an explicit compatibility change, with its own justification and verification, rather than being implicitly included in the configuration refactor.

Do not expand the rendering scope further as part of resolving this review.

## 16. Remaining architectural work for subsequent iterations

The following points remain part of the original assignment. They do not all need to be completed before the current PR can be accepted, provided the blocking issues above are resolved and the current implementation does not introduce architecture that prevents their eventual completion.

### Module API

- Substantially reduce the size and responsibility of `Module`.
- Remove its remaining direct GUI dependencies.
- Remove specialized setting helper families and redundant overloads.
- Remove domain-specific setting factories from the base class.
- Move persistence, discovery and presentation responsibilities to their actual owners.
- Replace universal default toggle-bind creation with independent action declarations where appropriate.
- Remove unnecessary empty lifecycle callbacks.
- Keep `ModuleInfo` exclusively for module metadata.

Do not simply move the existing monolith into another superclass or utility class.

### Configuration declarations

- Complete the canonical field declaration model.
- Reuse the existing annotation processor rather than expanding reflective discovery.
- Validate stable IDs and declaration metadata at compile time where possible.
- Complete annotation-based common metadata for all ordinary setting kinds.
- Remove obsolete common-setting types and helper APIs.
- Keep persisted identity, semantic identity and translation identity separate.

### Groups and selections

- Complete the distinction between heterogeneous semantic groups and compact multi-selection values.
- Remove the remaining `BooleanMapValue` consumers and legacy map-based authoring.
- Remove hardcoded target-filter branches from generic presentation factories.
- Migrate remaining static string modes to typed enums where appropriate.
- Complete provider-backed selection snapshots and option-level restrictions.
- Remove duplicated selection and group contracts after migration.

### Model ownership and presentation independence

- Remove GUI types from the configuration model and module declarations.
- Make presenters consumers of immutable metadata and authoritative model state.
- Remove remaining GUI-driven persistence and side-effect execution.
- Establish coherent owner lifetime and subscription disposal.
- Use stable model indices instead of rebuilding lookup collections.

### Binding architecture

- Complete the typed chord representation.
- Unify toggle actions, functional actions and subsystem actions.
- Remove remaining string-based action accessors and obsolete helper families.
- Remove independent GUI binding registration paths.
- Keep action metadata, configured chord, runtime handle and presentation independent.

### Failure handling

- Complete neutral diagnostics and health-query contracts.
- Establish explicit recovery operations for supported failure boundaries.
- Complete owner-based cleanup and incident lifetime management.
- Remove remaining blanket exception handling and false-success fallbacks.

### Module registry and lifecycle

- Complete the separation of discovery, registration, activation and persistence.
- Consolidate ModuleManager and Modules lookup responsibilities.
- Complete extension registration rollback and owner cleanup.
- Migrate actual event subscribers away from unnecessary universal callbacks.

### Command framework

- Complete declarative typed commands, arguments, suggestions, usage and help.
- Reuse Brigadier where appropriate.
- Migrate existing commands to the canonical contract.
- Remove obsolete command metadata methods and duplicated parsing.

### Event architecture

- Remove direct coupling between EventBus and Module.
- Use explicit owner gates and failure boundaries.
- Preserve dispatch order, cancellation, inheritance and thread affinity.
- Remove redundant registration paths.

### Persistence

- Complete separation of schema, codecs, storage, migration and profile application.
- Preserve durability, backup and recovery guarantees.
- Remove superseded serialization and persistence paths.
- Audit shutdown, server-profile switching and failed application behavior.

### Addon API and legacy cleanup

- Refactor public addon interfaces directly.
- Migrate existing implementations and examples.
- Remove obsolete APIs rather than preserving compatibility wrappers.
- Audit redundant settings and remove only those with demonstrated redundancy.

### Optional platform integrations

The non-visual platform and optional-integration audit should follow the primary core work. Implement focused changes only where actual lifecycle, ownership, compatibility or duplication problems are identified.

## 17. Verification required before merging

The reported successful compilation and configuration test suite are useful, but the following regression scenarios should also be covered:

| Area | Required verification |
|---|---|
| Mutation results | Rejected writes never produce successful acknowledgements |
| Group mutations | Bulk and individual edits enforce identical restrictions |
| Collection safety | No public mutable backing collection |
| Dynamic selection | Invalid interactive IDs rejected through every API |
| External providers | Failed application does not produce false success |
| Ownership | Disposed and stale model references cannot mutate |
| Bindings | Failed registration preserves the previous binding |
| Binding collisions | One owner cannot consume or remove another owner's action |
| Input execution | No stale prohibited action executes after availability changes |
| Annotation discovery | Real annotated ActionBind declarations register correctly |
| Module lifecycle | Veto, failure, cleanup, suspension and restoration |
| Failure isolation | Presentation failure does not corrupt a healthy model |
| Recovery | Retry succeeds only after the failed operation becomes healthy |
| Persistence | Invalid loads and migration failures propagate accurately |

Run the existing relevant tests and build checks. Report the actual results and explicitly identify anything that could not be verified.

Do not limit verification to isolated new abstractions. Exercise real consumers and the complete interaction between configuration values, bindings, lifecycle, persistence and existing presentation-facing contracts.

## Conclusion

The current direction is worth continuing. I am not asking for a complete rewrite of this PR, nor am I requiring the entire original roadmap to be completed before merging.

The immediate priority is to make the newly introduced contracts internally consistent and reliable. Please resolve the blocking issues, keep unrelated renderer changes isolated, and continue the remaining architectural refactoring in focused subsequent iterations.

Do not add temporary compatibility layers to conceal incomplete migrations. Where a contract is replaced, migrate its actual consumers and remove the obsolete path.

The goal remains a substantially smaller, strongly typed, presentation-independent Java core with predictable ownership, lifecycle, mutation, binding and failure semantics.
