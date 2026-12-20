/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier } from './ui.js';

/** Logical/relative dimensions, native sizing policies, ratio and flex constraints. */
export type UiFrameConstraints = Readonly<Pick<UiInlineStyle,
  'width' | 'height' | 'minWidth' | 'maxWidth' | 'minHeight' | 'maxHeight' |
  'flexGrow' | 'flexShrink' | 'flexBasis' | 'aspectRatio'
>>;

/**
 * Logical UI units. Padding is nonnegative; margins may be signed. Within one layer,
 * sides override axes, which override the all-sides value. Undefined fields are omitted.
 */
export type UiSpacingConstraints = Readonly<Pick<UiInlineStyle,
  'padding' | 'paddingX' | 'paddingY' | 'paddingLeft' | 'paddingTop' | 'paddingRight' | 'paddingBottom' |
  'margin' | 'marginX' | 'marginY' | 'marginLeft' | 'marginTop' | 'marginRight' | 'marginBottom'
>>;

/**
 * Absolute offsets are signed logical UI units relative to the native parent allocation.
 * Omitted anchors are absent from this profile; independent node/class anchors are not cleared.
 * Explicit frame dimensions and margins retain their native precedence.
 */
export type UiPositionProfile = Readonly<
  | ({ mode: 'absolute' } & Pick<UiInlineStyle, 'left' | 'top' | 'right' | 'bottom'>)
  | { mode: Exclude<NonNullable<UiInlineStyle['position']>, 'absolute'>; left?: never; top?: never; right?: never; bottom?: never }
>;

/** Native overflow and clip policy, including canonical style aliases.
 * Scrolling modes (including their aliases) require an existing native scroll node. */
export type UiViewportMode = NonNullable<UiInlineStyle['overflow']>;

/** Native row/column flow profile. gap and lineGap are nonnegative finite logical extents.
 * wrap selects single-line or multi-line flex wrapping; alignContent distributes flex lines;
 * justify and alignContent accept the same aliases as canonical inline style. */
export type UiFlowProfile = Readonly<{
  direction: NonNullable<UiInlineStyle['flexDirection']>;
  gap?: number;
  lineGap?: number;
  wrap?: NonNullable<UiInlineStyle['flexWrap']>;
  align?: UiInlineStyle['alignItems'];
  justify?: UiInlineStyle['justifyContent'];
  alignContent?: UiInlineStyle['alignContent'];
}>;

/** Logical fixed extent or one or more native track tokens separated by whitespace. */
export type UiGridTrack = string | number;
/** Arrays concatenate track groups, up to 65536 total tracks. Use 'none' as the entire template to reset. */
export type UiGridTemplate = string | readonly UiGridTrack[];
export type UiGridProfile = Readonly<{
  columns?: UiGridTemplate | null;
  rows?: UiGridTemplate | null;
  gap?: number;
  align?: UiInlineStyle['alignItems'];
  justify?: UiInlineStyle['justifyContent'];
}>;
export type UiGridItem = Readonly<{
  row?: UiInlineStyle['gridRow'];
  column?: UiInlineStyle['gridColumn'];
  rowSpan?: UiInlineStyle['rowSpan'];
  columnSpan?: UiInlineStyle['columnSpan'];
}>;

export type UiFlowBreakpoint = Readonly<{
  /** Inclusive lower bound in logical UI units. Thresholds must be positive and strictly increasing after binary32 rounding. */
  minWidth: number;
  minHeight?: never;
  /** Overrides the preceding profile. Omitted properties carry forward. */
  flow: Partial<UiFlowProfile>;
}>;

export type UiHeightFlowBreakpoint = Readonly<{
  /** Inclusive lower bound in logical UI units. Thresholds must be positive and strictly increasing after binary32 rounding. */
  minHeight: number;
  minWidth?: never;
  flow: Partial<UiFlowProfile>;
}>;

type UiLayoutFields = {
  frame?: UiFrameConstraints;
  gridItem?: UiGridItem;
  spacing?: UiSpacingConstraints;
  position?: UiPositionProfile;
  viewport?: UiViewportMode;
  /** Per-item cross-axis alignment override inside a flex row or column. */
  alignSelf?: NonNullable<UiInlineStyle['alignSelf']>;
};
// A single profile chooses at most one container strategy, just like readLayout.
// Independent responsive intervals can still switch strategies.
type UiContainerProfile<F> =
  | { flow?: F; grid?: never }
  | { flow?: never; grid?: UiGridProfile };
export type UiLayoutProfile = Readonly<UiLayoutFields & UiContainerProfile<UiFlowProfile>>;

/** Sparse override of an existing profile. The first flow declaration requires a direction. */
export type UiLayoutOverride = Readonly<UiLayoutFields & UiContainerProfile<Partial<UiFlowProfile>>>;

export type UiLayoutBreakpoint = Readonly<{
  /** Inclusive lower bound in logical UI units. Thresholds must be positive and strictly increasing after binary32 rounding. */
  minWidth: number;
  minHeight?: never;
  layout: UiLayoutOverride;
}>;

export type UiHeightLayoutBreakpoint = Readonly<Omit<UiLayoutBreakpoint, 'minWidth' | 'minHeight'> & { minHeight: number; minWidth?: never }>;

/** Logical-size rectangle in binary32 precision: inclusive minimum, exclusive maximum, omitted bound is unbounded on that side. */
export type UiAdaptiveLayoutRule = Readonly<{
  layout: UiLayoutOverride;
} & (
  | { minWidth: number; maxWidth?: number; minHeight?: number; maxHeight?: number }
  | { minWidth?: number; maxWidth: number; minHeight?: number; maxHeight?: number }
  | { minWidth?: number; maxWidth?: number; minHeight: number; maxHeight?: number }
  | { minWidth?: number; maxWidth?: number; minHeight?: number; maxHeight: number }
)>;

export declare const layout: Readonly<{
  /** Root-preserving modifier. Same-unit bounds compare in native binary32 precision;
   * authored values are preserved. Native measure/arrange remains authoritative for actual size. */
  frame(constraints: UiFrameConstraints): UiModifier;
  /** Selects native row/column flow and clears any grid template on the existing container.
   * Direction, alignment, justification, wrap, lineGap and alignContent use the same
   * canonical names and aliases as direct inline style; gap/lineGap reject negative or
   * nonfinite values. */
  flow(profile: UiFlowProfile): UiModifier;
  /** Native grid template override; null inherits and 'none' clears.
   * Alignment and justification use the same aliases as direct inline style. */
  grid(profile: UiGridProfile): UiModifier;
  /** Sparse placement of this node in its parent grid; does not change its own container flow. */
  gridItem(profile: UiGridItem): UiModifier;
  readonly track: Readonly<{
    fixed(size: number): string;
    auto(): 'auto';
    /** Expands a fixed positive integer count of a nonempty track pattern to a native track string.
     * The expanded template is limited to 65536 tracks. Available-space-dependent repetition is not supported. */
    repeat(count: number, ...pattern: [UiGridTrack, ...UiGridTrack[]]): string;
    fr(weight: number): string;
    minmax(min: number, max: number | 'auto'): string;
    minmaxFr(min: number, weight: number): string;
  }>;
  /** Sparse inset modifier using the shared canonical style precedence. */
  spacing(constraints: UiSpacingConstraints): UiModifier;
  /** Sets native positioning on the existing node, without introducing an overlay owner or wrapper. */
  position(profile: UiPositionProfile): UiModifier;
  /**
   * Sets overflow and its corresponding clip flag on an existing native container.
   * Use visible/hidden (or clip) on non-scroll containers, and scroll-x/scroll-y/scroll
   * (or x/y/auto) on scroll nodes. Aliases are normalized before checking node compatibility.
   * Does not replace the node, reset scroll state, override ancestor clips or establish a portal.
   */
  viewport(mode: UiViewportMode): UiModifier;
  /** Compiles a single sparse layout profile using the same lowering as responsive profiles.
   * Supports wrapped flow fields and per-item alignSelf alongside frame, gridItem, spacing,
   * position and viewport profiles. */
  profile(profile: UiLayoutProfile): UiModifier;
  /**
   * Compiles the profiles once. Select using a caller-supplied available width, in logical UI units
   * (for example ctx.width). This does not read measured container geometry or subscribe to it.
   * Pass axis 'height' with minHeight breakpoints to select on caller-supplied available height.
   * Thresholds and sampled sizes use native binary32 precision. The returned modifier is reused while the selected interval is unchanged.
   */
  responsiveFlow(base: UiFlowProfile, breakpoints: readonly UiFlowBreakpoint[], axis?: 'width'):
    (availableWidth: number) => UiModifier;
  responsiveFlow(base: UiFlowProfile, breakpoints: readonly UiHeightFlowBreakpoint[], axis: 'height'):
    (availableHeight: number) => UiModifier;
  /**
   * Compiles cumulative frame, flow/grid, grid item, spacing, position and viewport profiles into one modifier per interval. Select with a
   * caller-supplied available width (default) or height (axis: 'height') in logical units.
   * A selector uses only the chosen axis; width and height breakpoint fields cannot be mixed.
   * Thresholds and sampled sizes use native binary32 precision.
   * Apply the result to the original node,
   * not a node already modified for a different interval. Omitted fields carry forward;
   * spacing declarations override affected edges of preceding profiles. A supplied position profile
   * replaces the preceding position profile (including its anchors); omit position to carry it forward.
   * For responsive anchor replacement, author the anchors only in the responsive profiles rather
   * than in independent node styles or classes. Viewport policy carries forward until replaced;
   * each selected policy must be compatible with the original node type. The first profile that
   * introduces flow must supply its direction. Flow clears grid columns/rows; grid restores only authored tracks.
   * A single profile cannot declare both flow and grid. Native layout owns geometry.
   */
  responsive(base: UiLayoutProfile, breakpoints: readonly UiLayoutBreakpoint[], axis?: 'width'):
    (availableWidth: number) => UiModifier;
  responsive(base: UiLayoutProfile, breakpoints: readonly UiHeightLayoutBreakpoint[], axis: 'height'):
    (availableHeight: number) => UiModifier;
  /**
   * Selects the first matching rectangle in declaration order, or the base if none match.
   * Each rule independently overrides the base; matching rules never accumulate. Bounds must
   * be finite nonnegative numbers, and each interval must be nonempty after binary32 rounding. At least one bound is
   * required per rule. Both dimensions are caller-supplied logical space, not measured geometry.
   * Profiles are compiled once and the selected modifier is reused; apply to the original node.
   */
  adaptive(base: UiLayoutProfile, rules: readonly UiAdaptiveLayoutRule[]):
    (availableWidth: number, availableHeight: number) => UiModifier;
}>;
