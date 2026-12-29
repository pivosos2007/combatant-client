# Combatant Documentation Standard

**Version:** 2.0  
**Status:** Project policy; replaces 1.1  
**Language:** Technical English  
**Scope:** All project-authored source code, irrespective of access modifier, source set, language, module or directory. The current documentation campaign has a temporary frontend-implementation exclusion defined separately in its agent assignments. The standard itself is permanent.

## 1. Authority and references

This standard governs source documentation, not general code formatting or functional refactoring. Use the Javadoc conventions of the JDK 25 documentation specification and the contract-oriented style of OpenJDK/Oracle and Javet. These are style and semantics references, not sources of text to copy into unrelated APIs.

- [Oracle: How to Write Doc Comments for the Javadoc Tool](https://www.oracle.com/java/technologies/javase/writing-doc-comments.html)
- [Oracle: Requirements for Writing Java API Specifications](https://www.oracle.com/java/technologies/javase/api-specifications.html)
- [JDK 25 Documentation Comment Specification](https://docs.oracle.com/en/java/javase/25/docs/specs/javadoc/doc-comment-spec.html)
- [JDK 25 MemorySegment](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/MemorySegment.html), [Arena](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/Arena.html), [Collection](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/Collection.html), [ExecutorService](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ExecutorService.html)
- [Javet source and API documentation](https://github.com/caoccao/Javet)
- [Google Java Style §7](https://google.github.io/styleguide/javaguide.html#s7-javadoc) for Javadoc formatting only where consistent with this policy.

MUST, MUST NOT, SHOULD and MAY have their usual normative meanings. Combatant rules control scope and content; external references control supported syntax and established conventions. Do not copy upstream prose indiscriminately or change code formatting to match an external style guide.

## 2. Complete coverage of meaningful contracts

Every owned source file and declaration MUST be reviewed. Document all nontrivial types and callable contracts, including package-private and private APIs, constructors, records, interfaces, callbacks, fields and constants where their semantics matter. Do not limit documentation to published APIs or renderer classes.

A maintainer reading an IDE tooltip should be able to use the declaration correctly without reverse-engineering the implementation. For each declaration, establish which of the following facts matter, and include all relevant, verified facts:

| Contract dimension | Information to establish |
| --- | --- |
| Responsibility | What operation or abstraction actually provides; observable behavior. |
| Inputs | Meaning, admissible values, units, coordinate space, nullability, ownership, normalization, aliasing. |
| Output | Meaning of every significant outcome; null, empty, sentinel, identity, mutability, borrowed versus owned, validity period. |
| State | Preconditions, postconditions, invariants, mutation, side effects, callbacks, idempotency, reentrancy. |
| Failure | Exception triggers, typed refusal/failure meanings, partial effects, cleanup, retry and recovery limits. |
| Lifetime | Creation, transfer, release, invalidation, resource generation, owner and disposal. |
| Concurrency | Required thread, synchronization, visibility, ordering, cancellation, completion versus submission. |
| Limitations | Unsupported cases, capability constraints, numerical error, backend differences, blocking and expensive operations when relevant. |
| Rationale | Non-obvious correctness constraints or implementation decisions supported by evidence. |

Not all dimensions apply to every declaration. Omit irrelevant tags and text. Trivial accessors, transparent delegations, obvious constructors and self-explanatory constants MAY be left undocumented **only after review**. A public API type requires a type-level contract. A routine getter may still need documentation when its return is mutable, borrowed, nullable, cached, stale, effective rather than configured, or valid only for a particular lifetime. A private function needs documentation when its preconditions or effects are non-obvious. There is no percentage target or minimum line count.

## 3. Evidence and accuracy

Read the current declaration, its implementations, relevant callers, tests and resource/owner lifecycle. For virtual methods inspect the interface and relevant overrides. For external contracts consult the actual targeted dependency version, source, bytecode signatures or official specification. A declaration's name is not evidence of a guarantee. A test alone is not proof of stronger guarantees than it exercises.

Distinguish enforced preconditions from caller obligations, current implementation behavior from an intended API contract, and observable semantics from implementation notes. Do not describe a proposed design from a task specification as already implemented. Do not invent intent, ownership, thread safety, performance, compatibility, atomicity or recovery guarantees. State verified limitations, including existing defects when a maintainer needs to know them to use the API safely; report discovered defects separately. If evidence is insufficient, defer that claim, not the entire surrounding file audit. Documentation-only agents MUST NOT repair the defect.

## 4. Java documentation conventions

Use traditional `/** ... */` Javadoc, in technical English. Keep the summary short, in the conventional third-person form (`Returns`, `Acquires`, `Submits`, `Represents`); for types use a descriptive noun phrase or direct sentence. The first sentence must work independently in IDE summaries. Use additional paragraphs only for real information. Place prose before block tags, use `<p>` for subsequent paragraphs, use valid Javadoc HTML when needed, and keep formatting consistent with adjacent code. Do not convert to `///` during this campaign.

### 4.1 Methods and constructors

- Describe the actual operation and significant preconditions and effects. Document meaningful parameters in declaration order, including generic parameters when relevant. In documented nontrivial public/extension methods include all applicable required Javadoc tags; do not write placeholder tags just to fill a checklist.
- `@return` explains what the result means, special cases, ownership/lifetime and status semantics; omit for `void` and constructors. A simple return sentence may be sufficient for a trivial internal declaration that merits a comment.
- `@throws` names a real exception and its trigger. Include significant checked and unchecked exceptions callers must handle or avoid. Do not mechanically list every theoretical JVM exception or implementation accident. Typed refusals are return outcomes, not exceptions.
- Use `{@code ...}` for literals, IDs, expressions and small fragments; `{@link ...}` and `@see` for precise, resolvable references to related declarations. Avoid links that add no value. Use `{@value}` when the actual constant value is part of the documentation and the tool supports it.
- Document argument mutation, returned aliases, defensive copies, resource ownership, callbacks, blocking, thread constraints and failure effects whenever significant.
- Use `@since` only for known public API versions, and `@deprecated` for existing deprecated declarations with verified reason and replacement or migration path. Do not introduce annotations or deprecations in a comment pass.

### 4.2 Contracts versus notes

| Form | Use |
| --- | --- |
| Main description and standard tags | Normative caller-visible contract. |
| `@apiNote` | Useful non-normative advice, examples or usage caveats. |
| `@implSpec` | Obligations of implementations/overrides; not a description of a particular algorithm. |
| `@implNote` | Current implementation behavior, verified caveat, cost or rationale which is not an API guarantee. |

Use the last three tags only when supported by the repository's Javadoc tool configuration. If support is not established, use a clearly named ordinary paragraph such as `<p><b>Implementation note:</b> ...` and report the tooling requirement; do not edit Gradle or DocLint flags as a comment-only change. A required caller precondition belongs in the contract, not buried in an implementation note.

### 4.3 Types, fields, records and packages

- A type's description defines responsibility, state/ownership model, lifecycle, concurrency, important invariants and supported usage when relevant. Do not enumerate methods or repeat each member's documentation.
- Document meaningful record components with `@param`, including units, valid ranges, immutability and ownership. Do not repeat their names as descriptions.
- Fields/constants/enum members merit documentation for non-obvious units, sentinels, bit meanings, layout, lifetime, visibility, state transitions or numerical conventions. Group related invariants at their owner when clearer.
- Overrides inherit their base contract. Omit redundant Javadoc; use `{@inheritDoc}` only for useful refinements where needed. A concrete implementation may add verified restrictions or implementation notes without falsely weakening an interface contract.
- Document shared package-level rules in existing `package-info.java` when useful. New package-info files require separate authorization and should follow final package restructuring. Never add annotations or change package declarations during this campaign.

## 5. Implementation comments and known problems

Inline comments are for non-obvious reasons or invariants local to code: a required barrier, unusual ordering, ownership transfer, arithmetic derivation, workaround or compatibility issue. Explain why the constraint matters, not what the next statement visibly does. Long explanations are appropriate only when the algorithm or correctness argument genuinely needs them.

A `TODO` names a specific unfinished action; a `FIXME` names a concrete present defect. Preserve meaningful existing tasks, issue links and workarounds. Remove stale or completed TODOs only after verification. Do not use TODO/FIXME as a vague roadmap, a substitute for documenting a known caller-visible limitation, or a marker for agent progress. Record unresolved documentation claims and discovered bugs in the external campaign report.

Examples (illustrative, not assertions about current implementations):

```java
// Keep the allocation alive until the submission fence signals.
// A zero-sized region is legal here but must not reach the native dispatch.
// FIXME: The copy extent is taken from mip 0 rather than the selected mip.
```

## 6. Subsystem-specific obligations

| Area | Document when relevant |
| --- | --- |
| RHI, GPU resources, GL/VK | Ownership/borrowing, object generation, device identity, thread, submission phase, formats, units, sample counts, usage flags, barriers, layouts, in-flight lifetime, retirement, capability checks and actual fallback limits. |
| Frame graph, passes, effects | Resource read/write intent, lifetime and aliasing, attachment load/store, depth/color semantics, ordering, resolve, hazards, render/compute dependencies and limits. |
| Geometry, mesh, text, MSDF | Vertex/index layout, coordinate space, winding, clipping, projection, glyph metrics, atlas generation, precision, bounds, batching and allocation lifetime. |
| UI framework and animation | Measure/layout units, constraint propagation, dirty state, clipping, hit testing, retained identity, lifetime, interpolation clock/time units, retargeting, cancellation, ordering and invalidation. |
| JS/V8/Javet/native transport | Isolate/thread affinity, native handle ownership, borrowing/closing, buffer bounds, layout/version, encoding, precision, ACK and revision semantics, exceptions, termination, synchronous vs asynchronous completion and publication. |
| Java native/off-heap | Arena/segment lifetime, alignment, capacity, bounds, layout, endianness, pointer ownership, supported threads, native call error behavior and platform support. |
| Settings/model | Configured versus effective state, identity, constraints, validation, visibility/editability/applicability/health, mutation/notification behavior, batch semantics, stale references, restrictions and typed refusal reasons. |
| Persistence/codecs | Format/version, keys, migration, loss/unknown data policy, atomicity/durability boundaries, partial failures, retries, load vs apply semantics. |
| Runtime/lifecycle/events | Owner scope, actual vs desired state, event phase/order/cancellation, failure boundaries, cleanup, reentrancy, suspension, recovery, subscriber lifetime and thread affinity. |
| Input/actions | Physical vs logical keys, focus, PRESS/HOLD, execution gates, pending edges, registration ownership, capture/rebind policy and invalidation. |
| Commands/automation/features | Observable operations, argument semantics, preconditions, state transitions, scheduling, units, failure and cancellation; no gameplay algorithm changes. |
| Networking/protocol | Wire layouts, version, byte order, ranges, sentinels, validation, state ownership and sequencing. |
| Mixins/accessors | Exact target and verified reason for injection, timing relative to target state, effect/cancellation, version-dependent assumptions, actual upstream defect and workaround constraints. No annotation paraphrase. |
| Optional integrations | Required dependency and version/capability assumptions, detection, lifetime, behavior when absent and actual failure policy. |
| Tests | Non-obvious regression scenario, fixture invariants, expected ordering/side effects, parameterized cases and why a test boundary matters. Do not narrate assertions or test method names. |
| Build/codegen/tools | Inputs and outputs, generation invariants, invalidation and caching, determinism, path/version assumptions, side effects, exit/failure behavior, generated source authority. |

## 7. Other source languages

Apply the same contract standard to project-owned GLSL, compute shaders, JS/TS/TSX, Groovy/Gradle, scripts and native code where present. Use native documentation conventions (JSDoc/TSDoc where appropriate, concise shader interface and algorithm comments, script help conventions) instead of Java tags unsupported by the language. Preserve shader `#version`/extension order, binding and packing declarations, macro semantics and `#line` requirements. Document data layout, coordinate space, color space, units, precision, dispatch/workgroup constraints, memory visibility and synchronization where applicable. Do not turn a shader into a visual walkthrough.

Treat generated source as generator-owned: audit and document its authoritative template/generator, not repeatedly overwrite emitted files. Protect tool directives (`@ts-ignore`, `@ts-expect-error`, `@ts-nocheck`, purity pragmas, build directives, docstrings used at runtime, executable PowerShell help/directives, shebangs and equivalent language features). A documentation-only pass cannot alter their behavior. Non-source assets, binaries, lockfiles, vendored code and generated outputs are not targets for blanket comment injection. Identify them in the scope ledger with a precise reason.

## 8. Prohibited writing patterns

Delete or rewrite inaccurate, obsolete or meaningless prose. In particular:

- No marketing, aesthetic praise, unsupported performance or fidelity claims ("fully recreates", "exact vanilla parity", "robust", "seamless", "zero-overhead").
- No rhetorical disclaimers or imagined debates ("This does not attempt to recreate ...", "we intentionally avoid ...") unless a negative statement is a genuine verified contract ("The caller must not close the borrowed view").
- No generic introductions ("This class is responsible for handling various ..."), tautologies, constructor/getter/setter boilerplate, `@return the result`, empty tags, or duplicated inherited documentation.
- No line-by-line code narration, rendering walkthroughs, subjective visuals, hypothetical future architecture, invented intent or made-up guarantees.
- No agent names, task IDs, patch numbers, stage labels, temporary assignment commentary, completion claims or artificial changelogs in production comments. Genuine issue identifiers and relevant upstream version constraints are allowed.
- No `// FIX` without the actual defect; no vague TODOs; no mechanically generated comments of identical shape on every member.
- Do not use `native` as a synonym for built-in, internal, hand-written, Java-side, retained, fast or preferred. That usage is misleading because it conflates ordinary Java/runtime code with actual platform or FFI work. Use the concrete term (`retained`, `renderer`, `draw transport`, `built-in`, `compiled`, `direct`) and rename identifiers consistently.

Reserve `native` for literal platform/FFI/foreign-memory concepts: JNI/JNA/Javet native libraries, OS-native dialogs, foreign memory segments, `ByteOrder.nativeOrder()`, or an upstream API whose name is fixed (for example Minecraft's `NativeImage`). Do not introduce it into project-owned class, method, field, enum, test or file names unless that literal meaning applies.

Do not remove verified legal attribution, protocol constraints, compatibility rationale or significant correctness notes as stylistic cleanup.

## 9. Examples of the expected style

Examples are illustrative only unless explicitly verified against a target revision. Use their structure, never blindly paste the claims.

### Resource lifetime

```java
/**
 * Acquires a temporary texture matching the descriptor.
 *
 * <p>The contents are undefined upon acquisition. The caller must return
 * the texture to the originating pool before releasing its owner scope.
 *
 * @param descriptor the required texture properties
 * @return the borrowed texture
 */
```

### Mutation and result semantics

```java
/**
 * Attempts to replace the configured value.
 *
 * @param candidate the proposed value in milliseconds
 * @return the mutation outcome; a refused request leaves the configured value unchanged
 */
```

### Concurrent API

```java
/**
 * Schedules a write for the supplied key.
 *
 * <p>A subsequent request replaces the pending deadline for the same key.
 * Returning from this method does not imply that the write is durable.
 *
 * @param key the document identity
 * @param delay the debounce interval
 */
```

### A verified limitation or implementation-specific cost

```java
/**
 * Returns a view of the current native buffer.
 *
 * @return a borrowed view, valid until the next buffer reallocation
 * @throws IllegalStateException if the buffer owner is closed
 */
```

### Avoid

```java
/** Gets the value. */
// Check whether the value is null.
/** Provides a robust and efficient rendering solution. */
```

If no useful contract remains, omit the comment. The goal is complete semantic coverage, not comment density.

## 10. License headers and attribution

Retain all existing legal and provenance notices, third-party restrictions and mandatory attribution. Do not replace an upstream copyright with Combatant's. For verified project-authored source missing a required header, use the repository's existing GPLv3 header; if origin is uncertain report it. Keep Java headers before the package declaration, GLSL version/extension prelude before the license, and shebangs/directives intact. Generated artifacts should inherit the correct header from their authoritative generator. Never invent license, authorship, version or provenance.

## 11. Documentation-only execution and validation

- Audit each comment: KEEP, REWRITE, DELETE, ADD (missing meaningful contract), or VERIFY/DEFER (insufficient evidence). Record coverage for files even when no diff is necessary.
- Change only documentation comments and their immediately necessary surrounding whitespace. No implementation, signatures, annotations, imports, visibility, packages, resources, shader expressions, directives, localization, generated output, filenames, broad formatting, encoding/BOM or line-ending changes. Do not edit tests' assertions. Do not add code for a missing contract or fix discovered defects.
- Compare pre/post source with language-aware lexical validation, not regex comment stripping. Preserve literal contents and all non-comment tokens; Java Unicode escape preprocessing, text blocks, line-sensitive syntax, JS ASI, shader preprocessor continuations, tool directives and runtime-sensitive comments must be considered. Token equality alone is insufficient for line-sensitive or comment-sensitive languages; verify these additional invariants and defer any file whose safety cannot be established. Do not claim universal bytecode equivalence: comment edits can change source-line/debug metadata and generated Javadoc.
- Perform patch preflight, syntax/link checks where permitted, protected-header/directive checks and a semantic review against the pinned source. Javadoc/DocLint can catch syntax and link problems, not the truth of claims. Do not enable tools, compile, run tests or modify build configuration without authorization.
- Record evidence for any non-obvious guarantee or limitation, coverage of each source file, changed paths, unresolved claims and defects separately from the source comments. Do not fabricate verification results.

## 12. Acceptance

Every in-scope file has a recorded audit disposition; all its meaningful contracts are documented, inaccuracies and filler are removed, protected comments are intact, and no functional source changes occurred. There is no blanket documentation quota. The owner/integrator validates the final applied patch series against the current integrated revision. New or modified APIs must obey this standard thereafter; earlier documentation approval does not grandfather a stale contract.
