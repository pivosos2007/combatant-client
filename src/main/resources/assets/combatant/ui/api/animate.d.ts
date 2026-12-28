/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Native float properties consumed by the shared renderer/runtime. */
export type AnimatedProperty =
    | "runtimeOpacity"
    | "paintTranslateX"
    | "paintTranslateY"
    | "paintScale"
    | "phase";
/** Built-in easing name (for example "OUT_CUBIC", "ease-out-cubic", "linear") or cubic-bezier controls. */
export type AnimateEasing = string | readonly [number, number, number, number]
    | Readonly<{kind: "bezier"; x1: number; y1: number; x2: number; y2: number}>;
export type AnimateDirection = "normal" | "reverse" | "alternate" | "alternate-reverse";
export type AnimateFill = "none" | "backwards" | "forwards" | "both";
export interface AnimateTimingOptions {
    readonly durationMs?: number;
    readonly delayMs?: number;
    readonly easing?: AnimateEasing;
    readonly iterations?: number | "infinite";
    readonly direction?: AnimateDirection;
    readonly fill?: AnimateFill;
}
export interface AnimateTweenTrack {
    readonly kind: "tween";
    readonly property: AnimatedProperty;
    readonly from: number;
    readonly to: number;
    readonly durationMs: number;
    readonly delayMs: number;
    readonly easing: Exclude<AnimateEasing, string> | string;
    readonly iterations: number | "infinite";
    readonly direction: AnimateDirection;
    readonly fill: AnimateFill;
}
export interface AnimateKeyframe {
    readonly atMs: number;
    readonly value: number;
    readonly easing?: AnimateEasing;
}
export interface AnimateKeyframesTrack {
    readonly kind: "keyframes";
    readonly property: AnimatedProperty;
    readonly keys: readonly AnimateKeyframe[];
    readonly durationMs: number;
    readonly delayMs: number;
    readonly easing: "LINEAR";
    readonly iterations: number | "infinite";
    readonly direction: AnimateDirection;
    readonly fill: AnimateFill;
}
export interface AnimateSpringOptions {
    readonly stiffness?: number;
    readonly damping?: number;
    readonly mass?: number;
    readonly delayMs?: number;
    readonly restDelta?: number;
    readonly restSpeed?: number;
    readonly durationMs?: number;
    readonly bounce?: number;
}
export interface AnimateSpringTrack {
    readonly kind: "spring";
    readonly property: AnimatedProperty;
    readonly from: number;
    readonly to: number;
    readonly stiffness: number;
    readonly damping: number;
    readonly mass: number;
    readonly delayMs: number;
    readonly restDelta: number;
    readonly restSpeed: number;
}
export type AnimateTrack = AnimateTweenTrack | AnimateKeyframesTrack | AnimateSpringTrack;
export interface AnimatePlanSpec {
    readonly mount?: readonly AnimateTrack[];
    readonly loop?: readonly AnimateTweenTrack[];
    readonly id?: string;
}
export interface AnimatePlan {
    readonly id?: string;
    readonly mount: readonly AnimateTrack[];
    readonly loop: readonly AnimateTweenTrack[];
}
export interface AnimateGlyph {
    readonly char: string;
    readonly index: number;
}
export declare const animate: Readonly<{
    readonly properties: readonly AnimatedProperty[];
    /** Animate one float property over time; options control delay, easing, repeats, direction and fill. */
    tween(property: AnimatedProperty, from: number, to: number, options?: AnimateTimingOptions): AnimateTweenTrack;
    /** Animate through explicit keyframes; the final key defines the duration. */
    keyframes(property: AnimatedProperty, keys: readonly AnimateKeyframe[], options?: AnimateTimingOptions): AnimateKeyframesTrack;
    /** Physics spring, accepting stiffness/damping/mass or durationMs/bounce. */
    spring(property: AnimatedProperty, from: number, to: number, options?: AnimateSpringOptions): AnimateSpringTrack;
    /** Infinite linear/eased loop, typically for phase clocks or drifting transforms. */
    loop(property: AnimatedProperty, from: number, to: number, durationMs: number, options?: AnimateTimingOptions): AnimateTweenTrack;
    /** Serializable node.props.animation descriptor. `id` changes restart mount tracks. */
    plan(spec?: AnimatePlanSpec): AnimatePlan;
    /** Code-point split shared by staggered text components. */
    glyphs(text: string): readonly AnimateGlyph[];
}>;
