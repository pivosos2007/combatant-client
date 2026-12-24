/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { AnimationBatchCapacity, ControlCommand, Easing, Reply } from './animation.js';
import type { UiInt64 } from './ui.js';

/** Native easing of normalized progress; output may overshoot [0, 1].
 * Custom coefficients are converted to binary32 when the catalog is compiled. */
export type MotionEasing = keyof typeof Easing
    /** Overshoot coefficient must be finite, non-negative and representable as binary32. */
    | Readonly<{kind:'back'; variant:'IN_BACK'|'OUT_BACK'|'IN_OUT_BACK'; overshoot:number}>
    /** Amplitude is in [1, Float.MAX_VALUE / 2]; period is in [0.0001, 10000],
     * measured in normalized progress of one segment (half the interval for in-out). */
    | Readonly<{kind:'elastic'; direction:'in'|'out'|'in-out'; amplitude:number; period:number}>
    | Readonly<{kind:'bezier'; x1:number; y1:number; x2:number; y2:number}>
    | Readonly<{kind:'steps'; count:number; position:'jump-start'|'jump-end'|'jump-none'|'jump-both'}>
    | Readonly<{kind:'sampled'; samples:readonly number[]}>;
export interface MotionTiming {
    /** Milliseconds, rounded to the nearest nanosecond within the safe integer range. */
    readonly durationMs:number;
    readonly delayMs?:number;
    /** Includes the initial traversal. */
    readonly iterations?:number|'infinite';
    readonly direction?:'normal'|'reverse'|'alternate'|'alternate-reverse';
    readonly fill?:'none'|'backwards'|'forwards'|'both';
}
export interface MotionKey {
    readonly atMs:number;
    readonly value:number;
    /** Hermite tangents in value units per second; default zero. */
    readonly incoming?:number;
    readonly outgoing?:number;
    /** Segment mode/easing belong to the outgoing segment; omit both on the final key. */
    readonly mode?:'step'|'linear'|'hermite';
    readonly easing?:MotionEasing;
}
interface Settle {readonly positionTolerance:number; readonly velocityTolerance:number}
interface Spring {readonly frequencyHz:number; readonly dampingRatio:number}
interface Exponential {readonly rate:number}
interface Endpoints {readonly from:number; readonly to:number}
interface Velocity {readonly velocity?:number}
export type MotionTimelineNode = Readonly<
    {kind:'track'; name:string; target?:string; priority?:number; mode?:'replace'|'additive'|'weighted'; weight?:number}
    | {kind:'wait'; durationMs:number}
    | {kind:'marker'; id:number}
    | {kind:'sequence'|'parallel'; children:readonly MotionTimelineNode[]}
    | {kind:'stagger'; intervalMs:number; children:readonly MotionTimelineNode[]}
    | {kind:'at'; offsetMs:number; child:MotionTimelineNode}
    | {kind:'rate'; numerator:number; denominator:number; child:MotionTimelineNode}>;
/** Track names reference earlier finite tween/keyframe definitions. Each timeline
 * declares 1..256 unique target names in native owner admission order. The catalog
 * also has a total target budget of 65536. Duration is derived from the tree.
 * Overlap uses parallel/at. Target count and uniqueness are checked at compilation. */
export type MotionTimeline = Readonly<Omit<MotionTiming,'durationMs'> & {
    kind:'timeline'; targets:readonly string[]; root:MotionTimelineNode;
}>;
export type MotionTimelineFor<T extends readonly string[]> = Readonly<Omit<MotionTiming,'durationMs'> & {
    kind:'timeline'; targets:T; root:MotionTimelineNode;
}>;
/** Immutable timeline options accepted by the timeline builder; duration derives from the root. */
export type MotionTimelineTiming = Readonly<Omit<MotionTiming,'durationMs'>>;
/** Sparse blend options for one timeline track referencing a finite tween/keyframe definition. */
export type MotionTrackOptions = Readonly<{
    target?: string;
    priority?: number;
    mode?: 'replace' | 'additive' | 'weighted';
    weight?: number;
}>;
/** Scalar tracks and scalar timelines. Decay asymptotes (from + velocity / rate)
 * must fit finite binary32; initial spring coefficients must remain finite binary64.
 * Retarget initial conditions and the actual value domain are validated by the native owner. */
export type MotionDefinition = Readonly<
    ({kind:'tween'; easing?:MotionEasing} & MotionTiming & Endpoints)
    | ({kind:'keyframes'; keys:readonly MotionKey[]} & MotionTiming)
    | ({kind:'spring'} & Spring & Settle & Endpoints & Velocity)
    | ({kind:'smoothing'} & Exponential & Settle & Endpoints)
    | ({kind:'decay'; from:number} & Exponential & Settle & Velocity)
    | ({kind:'retarget-spring'; to:number} & Spring & Settle)
    | ({kind:'retarget-smoothing'; to:number} & Exponential & Settle)
    | ({kind:'retarget-decay'} & Exponential & Settle)
    | MotionTimeline>;
export type MotionDefinitions = Readonly<Record<string, MotionDefinition>>;
declare const catalogBrand: unique symbol;
declare const catalogDefinitionsBrand: unique symbol;
export interface MotionCatalog<Name extends string, D extends MotionDefinitions = MotionDefinitions> {
    readonly names: readonly Name[];
    readonly [catalogBrand]: Name;
    readonly [catalogDefinitionsBrand]: D;
}
declare const targetBrand: unique symbol;
/** Exchange-local reference to an explicitly owner-admitted native target. */
export interface MotionTarget {readonly [targetBrand]: never}
/** Host-projected native address. Safe integer numbers and bigint are accepted;
 * every field must be an exact positive signed i64. Numbers are normalized before
 * token comparison and transport; the low-level AnimationAddress remains bigint-only. */
export type MotionAddress = Readonly<{session:UiInt64; token:UiInt64; revision:UiInt64}>;
export type MotionDestination = Readonly<
    {target:MotionTarget; address?:never} | {address:MotionAddress; target?:never}>;
export type MotionPlayback<Name extends string> = MotionDestination & Readonly<{name:Name}>;
export type MotionControl = MotionDestination & Readonly<{kind:ControlCommand['kind']}>;
declare const transitionBrand: unique symbol;
type NamesOfKind<D extends MotionDefinitions, K extends MotionDefinition['kind']> = {
    [P in keyof D]-?: Extract<D[P], {kind:K}> extends never ? never : `${Extract<P,string|number>}`
}[keyof D];
/** A named scalar definition or a pair from one physical driver family. Timeline
 * groups require explicit playback. Exact destinations are checked when compiled,
 * including catalogs whose definition types have been widened. */
export type MotionTransitionSelection<Name extends string, D extends MotionDefinitions = MotionDefinitions> = (Name & NamesOfKind<D,Exclude<MotionDefinition['kind'],'timeline'>>)
    | Readonly<{play:Name & NamesOfKind<D,'spring'>; retarget:Name & NamesOfKind<D,'retarget-spring'>}>
    | Readonly<{play:Name & NamesOfKind<D,'smoothing'>; retarget:Name & NamesOfKind<D,'retarget-smoothing'>}>;
/** A detached state-to-definition map tied to the catalog that compiled it. */
export interface MotionTransition<Name extends string, State extends string> {
    readonly states: readonly State[];
    readonly [transitionBrand]: readonly [Name, State];
    /** Capture one typed observation; target/session admission is checked at submission. */
    observe(target:MotionTarget,state:State):MotionObservation<Name>;
}
/** Common-state scalar channels, not a native timeline group or an atomic transaction. */
export interface MotionTransitionGroup<Name extends string, Channel extends string, State extends string> {
    readonly channels: readonly Channel[];
    readonly states: readonly State[];
    /** Require one distinct managed target per channel. The exchange admits the
     * returned observations independently, in channel order, subject to mailbox
     * capacity and authoritative receipts. Reobserve current state until settled. */
    observe(targets:Readonly<Record<Channel,MotionTarget>>,state:State):readonly MotionObservation<Name>[];
}
type MotionGroupState<C> = C extends MotionTransition<string,infer State> ? State : never;
type TimelineNames<D extends MotionDefinitions> = NamesOfKind<D,'timeline'>;
type TimelineTargets<D extends MotionDefinitions,N extends string> = {
    [K in keyof D]: N extends `${Extract<K,string|number>}`
        ? D[K] extends {readonly targets:infer T extends readonly string[]} ? Readonly<T> : readonly string[]
        : never
}[keyof D];

declare const observationBrand: unique symbol;
/** Detached authoring request. Not a playback command or a native capability. */
export interface MotionObservation<Name extends string> {readonly [observationBrand]: Name}
export type MotionContext<Name extends string> = Readonly<
    {ready:false; session:bigint; reply:Reply|null}
    | {ready:true; session:bigint; reply:Reply|null;
       /** Wire-space bounds; native admission may impose smaller limits. */
       capacity:AnimationBatchCapacity;
       /** Bind a host-projected address once. Successful play ACKs advance its private revision;
        * stale ACKs, successful forget, session changes and rejected packets retire the handle.
        * This is not native target admission. */
       bind(address:MotionAddress):MotionTarget;
       /** One batch per callback; play, retarget or play-timeline follows the named definition.
        * Once bound, a target must be addressed through its handle. A successful
        * timeline play consumes the native group; its handle then supports control
        * only. A new timeline requires a new owner-admitted group.
        * Each native token may occur only once, whether addressed directly or by a handle;
        * a different revision of the same token is not another target. Invalid or oversized
        * batches are rejected before sending. Use a later callback and the native receipt
        * for a subsequent operation on that target. */
       playback(commands:readonly MotionPlayback<Name>[]):bigint;
       /** Same single-token and wire-capacity rules as playback. */
       control(commands:readonly MotionControl[]):bigint;
       /** Submit observations from any plans compiled against this catalog in one native batch.
        * An empty observation array is a no-op. Each target occurs at most once, even when unchanged.
        * First observation plays its definition;
        * equal states are suppressed only after an OK ACK. A no-op returns null without using
        * the writer. Explicit play/cancel and unsuccessful completion invalidate suppression.
        * A changed scalar PLAY with an outstanding managed receipt cancels and collects
        * before replay. Control takes precedence over playback for the whole callback;
        * reobserve current state on subsequent callbacks (no queued desired state).
        * Only a fitting prefix of a batch is submitted, reserving an ACK for every
        * command and a possible terminal receipt for each scalar COLLECT. Unsent
        * observations are not acknowledged. A mailbox too small for the first
        * required operation is rejected explicitly, including cancellation when the
        * mailbox cannot hold its subsequent scalar completion. Native admission may still fail.
        * The returned request may identify control rather than playback. A terminal receipt
        * must be collected even after INACTIVE cancellation or retarget of an
        * acknowledged scalar playback, including explicit playback commands. Fixed endpoints may jump;
        * select a native retarget definition for continuity on an admitted compatible
        * physical track. A paired state plays initially, retargets a compatible acknowledged
        * physical driver, and on INACTIVE collects the old receipt before playing again.
        * Other rejection codes do not trigger fallback. Initial endpoints are authored,
        * not sampled from native state. Timeline definitions and consumed timeline
        * control routes are not admitted to scalar transition plans. */
       transition(updates:readonly MotionObservation<Name>[]):bigint|null}>;
export declare const motion: Readonly<{
    /** Compile once at module scope. No JS sampling, clocks or writable model state. */
    define<const D extends MotionDefinitions>(definitions:D):MotionCatalog<`${Extract<keyof D,string|number>}`, D>;
    /** Map state names to existing definitions at module scope. No state ownership is acquired. */
    transition<Name extends string,D extends MotionDefinitions,const S extends Readonly<Record<string,MotionTransitionSelection<NoInfer<Name>,NoInfer<D>>>>>(catalog:MotionCatalog<Name,D>, states:S):MotionTransition<Name,`${Extract<keyof S,string|number>}`>;
    /** Compile 1..256 named scalar channels once. All plans must belong to this
     * exact catalog and declare identical state sets (runtime checked). */
    transitionGroup<Name extends string,D extends MotionDefinitions,const C extends Readonly<Record<string,MotionTransition<NoInfer<Name>,string>>>>(
        catalog:MotionCatalog<Name,D>,channels:C):MotionTransitionGroup<Name,`${Extract<keyof C,string|number>}`,MotionGroupState<C[keyof C]>>;
    /** Immutable target order for host admission of a named timeline, not a
     * native address or resource grant. Scalar names are rejected. */
    timelineTargets<Name extends string,D extends MotionDefinitions,N extends Name & TimelineNames<NoInfer<D>>>(
        catalog:MotionCatalog<Name,D>,name:N):TimelineTargets<D,N>;
    /** Install on the first callback of each session; invoke handler on subsequent callbacks.
     * A rejected/replaced table yields ready:false; no automatic retry. The native owner
     * remains responsible for admitting targets and their lifecycle. */
    exchange<Name extends string>(catalog:MotionCatalog<Name>, handler:(context:MotionContext<NoInfer<Name>>)=>void):(buffer:ArrayBuffer)=>void;
    /** Cold timeline-node constructors; definitions remain subject to motion.define validation. */
    track(name: string, options?: MotionTrackOptions): MotionTimelineNode;
    wait(durationMs: number): MotionTimelineNode;
    marker(id: number): MotionTimelineNode;
    sequence(children: readonly MotionTimelineNode[]): MotionTimelineNode;
    parallel(children: readonly MotionTimelineNode[]): MotionTimelineNode;
    stagger(intervalMs: number, children: readonly MotionTimelineNode[]): MotionTimelineNode;
    at(offsetMs: number, child: MotionTimelineNode): MotionTimelineNode;
    rate(numerator: number, denominator: number, child: MotionTimelineNode): MotionTimelineNode;
    /** Build a named timeline definition with a validated target list and root node. */
    timeline<const T extends readonly string[]>(targets: T, root: MotionTimelineNode,
        options?: MotionTimelineTiming): MotionTimelineFor<T>;
}>;
