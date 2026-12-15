/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

export const Easing: Readonly<{
    LINEAR: 1; SMOOTHSTEP: 2; SMOOTHERSTEP: 3;
    IN_SINE: 4; OUT_SINE: 5; IN_OUT_SINE: 6; IN_QUAD: 7; OUT_QUAD: 8; IN_OUT_QUAD: 9;
    IN_CUBIC: 10; OUT_CUBIC: 11; IN_OUT_CUBIC: 12; IN_QUART: 13; OUT_QUART: 14; IN_OUT_QUART: 15;
    IN_QUINT: 16; OUT_QUINT: 17; IN_OUT_QUINT: 18; IN_EXPO: 19; OUT_EXPO: 20; IN_OUT_EXPO: 21;
    IN_CIRC: 22; OUT_CIRC: 23; IN_OUT_CIRC: 24; IN_BACK: 25; OUT_BACK: 26; IN_OUT_BACK: 27;
    OUT_BOUNCE: 28; IN_BOUNCE: 29; IN_OUT_BOUNCE: 30; IN_ELASTIC: 31; OUT_ELASTIC: 32; IN_OUT_ELASTIC: 33;
}>;
export type Curve = typeof Easing[keyof typeof Easing]
    | {kind:'back'; variant:25|26|27; overshoot:number}
    | {kind:'elastic'; direction:'in'|'out'|'in-out'; amplitude:number; period:number}
    | {kind:'bezier'; x1:number; y1:number; x2:number; y2:number}
    | {kind:'steps'; count:number; position:'jump-start'|'jump-end'|'jump-none'|'jump-both'}
    | {kind:'sampled'; samples:readonly number[]};
export interface Timing {
    durationNanos: bigint;
    delayNanos?: bigint;
    /** Includes the initial traversal; -1n is infinite. */
    iterations?: bigint;
    direction?: 'normal'|'reverse'|'alternate'|'alternate-reverse';
    fill?: 'none'|'backwards'|'forwards'|'both';
}
export interface Keyframe {
    timeNanos: bigint; value:number; incoming?:number; outgoing?:number;
    /** Required on all but the last key. Easing is a zero-based table index. */
    mode?:'step'|'linear'|'hermite'; easing?:number;
}
export type TimelineNode = {kind:'track'; definition:bigint} | {kind:'wait'; durationNanos:bigint}
    | {kind:'marker'; id:number} | {kind:'sequence'|'parallel'; children:readonly TimelineNode[]}
    | {kind:'stagger'; intervalNanos:bigint; children:readonly TimelineNode[]}
    | {kind:'at'; offsetNanos:bigint; child:TimelineNode}
    | {kind:'rate'; numerator:number; denominator:number; child:TimelineNode};
export interface TimelineBinding {leaf:number; target:number; priority?:number; mode?:'replace'|'additive'|'weighted'; weight?:number}
interface Settle {positionTolerance:number; velocityTolerance:number}
interface SpringCoefficients {angularFrequency:number; dampingRatio:number}
interface ExponentialCoefficients {rate:number}
export type Definition = {id:bigint} & (
    {kind:'tween'; timing:Timing; from:number; to:number; easing:number}
    | {kind:'keyframes'; timing:Timing; keys:readonly Keyframe[]}
    | ({kind:'spring'; position:number; target:number; velocity:number} & SpringCoefficients & Settle)
    | ({kind:'smoothing'; position:number; target:number} & ExponentialCoefficients & Settle)
    | ({kind:'decay'; position:number; velocity:number} & ExponentialCoefficients & Settle)
    | ({kind:'retarget-spring'; target:number} & SpringCoefficients & Settle)
    | ({kind:'retarget-smoothing'; target:number} & ExponentialCoefficients & Settle)
    | ({kind:'retarget-decay'} & ExponentialCoefficients & Settle)
    | {kind:'timeline'; timing:Timing; root:TimelineNode; targetCount:number; bindings:readonly TimelineBinding[]});
/** Issued only by the native document owner. A successful play ACK supplies the next revision in c. */
export interface AnimationAddress {readonly session:bigint; readonly token:bigint; readonly revision:bigint}
export interface PlaybackCommand {kind:'play'|'retarget'|'play-timeline'; address:AnimationAddress; definition:bigint; tableRevision:bigint}
export interface ControlCommand {kind:'collect'|'cancel-keep'|'cancel-restore'|'forget'; address:AnimationAddress}
interface ReceiptBase {readonly request:bigint; readonly address:AnimationAddress; readonly a:number; readonly b:number; readonly c:bigint; readonly d:bigint}
export type Receipt = ReceiptBase & (
    {readonly kind:'ack'; readonly code:0|1|2|3|4|5|6|7}
    | {readonly kind:'marker'; readonly code:0}
    | {readonly kind:'completion'; readonly code:1|2|3|4|5});
export interface Reply {
    readonly ticket:bigint; readonly status:'ok'|'invalid-packet'|'capacity'|'rejected';
    readonly definitionRevision:bigint; readonly records:readonly Receipt[];
}
/** Wire-space upper bounds, not a grant of native route or command capacity.
 * Each command consumes one receipt; collect can need additional event slots. */
export interface AnimationBatchCapacity {
    readonly playback:number;
    readonly control:number;
    readonly receipts:number;
}
export interface AnimationExchange {
    readonly session:bigint;
    /** True on the first invocation of a new owner session; all previous addresses are stale. */
    readonly changed:boolean;
    readonly definitionRevision:bigint;
    readonly reply:Reply|null;
    readonly capacity:AnimationBatchCapacity;
    /** One packet per invocation. Definitions replace the complete installed table.
     * A successful response must acknowledge this exact revision. Command and failure
     * replies carry no wire revision; definitionRevision retains the last valid installation. */
    install(revision:bigint, easings:readonly Curve[], definitions:readonly Definition[]):void;
    /** Returns the first request ID; subsequent IDs are consecutive.
     * Batches exceeding the wire-space command/ACK capacity are rejected locally. */
    playback(commands:readonly PlaybackCommand[]):bigint;
    control(commands:readonly ControlCommand[]):bigint;
}
/** Export the returned function as animationExchange. Use its writer only during the synchronous
 * callback. Malformed reply metadata or incompatible ACK statuses throw before the
 * handler is invoked. No automatic retries, scheduling, native target admission or JS sampling. */
export function createAnimationExchange(handler:(exchange:AnimationExchange)=>void):(buffer:ArrayBuffer)=>void;
