/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier, UiStyleRecipe, UiStyleRecipeDefinition, UiStyleVariants } from "./ui.js";
import type { UiResolvedColor } from "./paint.js";
import type { UiMotionDeclaration, UiResolvedInteractionMotion } from "./interaction.js";

/** Theme color token or direct color string. */
export type UiColor = `#${string}` | string;

/** Text effect name consumed by UiTextEffectRenderer. */
export type UiTextEffect = "none" | "flow" | "pulse" | "stripe" | string;

/** Utility-token class string parsed by UiStyleParser. */
export type UiStyleClass = string;

/** Resolved colors use Combatant's alpha-first hexadecimal convention. */
export type UiThemeColor = UiResolvedColor;
/** Semantic palette roles required by a complete theme. */
export type UiColorRole = "background" | "surface" | "raised" | "field" | "border" | "muted" | "text"
  | "accent" | "accentHover" | "accentPress" | "onAccent" | "danger" | "disabled"
  | "control" | "controlMuted" | "disabledSurface" | "selected" | "focus";
/** Logical spacing token names. */
export type UiSpacingRole = "xs" | "sm" | "md" | "lg" | "xl";
/** Logical corner-radius token names. */
export type UiRadiusRole = "sm" | "md" | "lg" | "xl";
/** Native font role retained when a typography profile is resolved. */
export type UiTypographyRole = NonNullable<UiInlineStyle["fontRole"]>;
/** Names of the three required density profiles; one is effective in each scope. */
export type UiDensityName = "compact" | "regular" | "comfortable";
/** Positive finite native-representable font size and line height in logical units. Optional family/weight/style override native resolution. */
export type UiTypographyTokens = {
  fontSize: number;
  lineHeight: number;
  fontFamily?: string;
  fontWeight?: number;
  fontStyle?: NonNullable<UiInlineStyle["fontStyle"]>;
};
/** Logical dimensions; control/row heights must remain positive in binary32, padding/gap are nonnegative. */
export type UiDensityTokens = {
  controlHeight: number;
  rowHeight: number;
  controlPaddingX: number;
  controlGap: number;
};
/** Alpha and opacity fractions in [0,1]; focus ring width is a nonnegative logical extent. */
export type UiInteractionTokens = {
  hoverAlpha: number;
  pressAlpha: number;
  disabledOpacity: number;
  focusRingWidth: number;
};
/** Resolved scalar theme-variable kinds. Motion tokens use a separate typed map. */
export type UiThemeValue = UiThemeColor | number | boolean;
declare const referenceIdentity: unique symbol;
/** Opaque reference resolved against effective built-in tokens, not a native resource or scalar value. */
export type UiThemeReference<T extends UiThemeValue> = Readonly<{ [referenceIdentity]: T }>;
export type UiThemeVariable<T extends UiThemeValue = UiThemeValue> = T | UiThemeReference<T>;
/** Named custom variables; at most 256 own enumerable nonblank string data entries. */
export type UiThemeVariables = Readonly<Record<string, UiThemeVariable>>;
export type UiResolvedThemeVariable<T> = T extends UiThemeReference<infer R> ? R
  : T extends UiThemeColor ? UiThemeColor : T extends number ? number : T extends boolean ? boolean : never;
/** Result shape after recursively replacing built-in theme references. */
export type UiResolvedThemeValue<T> =
  T extends UiThemeReference<infer R> ? R
  : T extends readonly (infer U)[] ? readonly UiResolvedThemeValue<U>[]
  : T extends object ? { readonly [K in keyof T]: UiResolvedThemeValue<T[K]> }
  : T;
/** Named duration/easing declarations for retained interaction state, not timeline definitions. */
export type UiThemeMotions = Readonly<Record<string, UiMotionDeclaration>>;
/** Complete authored theme. Optional custom variable and motion maps establish the names a child may override. */
export type UiThemeDefinition<V extends UiThemeVariables = UiThemeVariables, M extends UiThemeMotions = UiThemeMotions> = {
  colors: Record<UiColorRole, UiThemeColor>;
  spacing: Record<UiSpacingRole, number>;
  radii: Record<UiRadiusRole, number>;
  typography: Record<UiTypographyRole, UiTypographyTokens>;
  densities: Record<UiDensityName, UiDensityTokens>;
  interaction: UiInteractionTokens;
  /** Optional semantic variables: finite numbers, booleans, ARGB colors or built-in token references. */
  variables?: V;
  /** Up to 256 named retained-interaction transitions. Omitted map resolves to an empty map. */
  motions?: M;
};
/** Null clears optional font overrides, restoring native resolution of those fields. */
export type UiTypographyOverride = Partial<Pick<UiTypographyTokens, "fontSize" | "lineHeight">> & {
  [K in "fontFamily" | "fontWeight" | "fontStyle"]?: UiTypographyTokens[K] | null;
};
/** Sparse nested-scope replacements. Undefined inherits; null only clears optional font fields. */
export type UiThemeOverrides<V extends UiThemeVariables = UiThemeVariables, M extends UiThemeMotions = UiThemeMotions> = {
  colors?: Partial<UiThemeDefinition["colors"]>;
  spacing?: Partial<UiThemeDefinition["spacing"]>;
  radii?: Partial<UiThemeDefinition["radii"]>;
  typography?: Partial<Record<UiTypographyRole, UiTypographyOverride>>;
  densities?: Partial<Record<UiDensityName, Partial<UiDensityTokens>>>;
  interaction?: Partial<UiInteractionTokens>;
  /** Undefined inherits. A child may replace a declared variable with one of the same kind. */
  variables?: keyof V extends never ? Readonly<Record<string, never>>
    : { readonly [K in keyof V]?: UiThemeVariable<UiResolvedThemeVariable<V[K]>> };
  /** Replaces a complete duration/easing pair for an existing name; undefined inherits. */
  motions?: keyof M extends never ? Readonly<Record<string, never>>
    : { readonly [K in keyof M]?: UiMotionDeclaration };
};
declare const scopeIdentity: unique symbol;
declare const motionIdentity: unique symbol;
/** Effective immutable token scope. Unchanged groups may be shared with a parent; no native authority or ambient theme state. */
export type UiThemeScope<V extends UiThemeVariables = UiThemeVariables, M extends UiThemeMotions = UiThemeMotions> = Readonly<{
  [scopeIdentity]: V;
  [motionIdentity]: M;
  colors: Readonly<UiThemeDefinition["colors"]>;
  spacing: Readonly<UiThemeDefinition["spacing"]>;
  radii: Readonly<UiThemeDefinition["radii"]>;
  typography: { readonly [R in UiTypographyRole]: Readonly<UiTypographyTokens & { fontRole: R }> };
  densities: Readonly<Record<UiDensityName, Readonly<UiDensityTokens>>>;
  density: UiDensityName;
  metrics: Readonly<UiDensityTokens>;
  interaction: Readonly<UiInteractionTokens>;
  /** Values resolved against this scope, including its effective density. */
  variables: { readonly [K in keyof V]: UiResolvedThemeVariable<V[K]> };
  /** Frozen normalized pairs directly admissible as retained motion declarations. */
  motions: { readonly [K in keyof M]: UiResolvedInteractionMotion };
}>;
export declare const theme: Readonly<{
  /** Creates a complete validated scope; density defaults to regular. Declared custom names
   * and variable kinds are fixed for descendants. Invalid tokens throw before a scope is created. */
  define<const V extends UiThemeVariables, const M extends UiThemeMotions>(
    definition: UiThemeDefinition<V, M> & { variables: V; motions: M }, density?: UiDensityName): UiThemeScope<V, M>;
  define<const V extends UiThemeVariables>(definition: UiThemeDefinition<V> & { variables: V },
    density?: UiDensityName): UiThemeScope<V, {}>;
  define<const M extends UiThemeMotions>(definition: UiThemeDefinition<UiThemeVariables, M> & { motions: M },
    density?: UiDensityName): UiThemeScope<{}, M>;
  define(definition: UiThemeDefinition, density?: UiDensityName): UiThemeScope<{}, {}>;
  /** Built-in references resolve in the effective scope; custom variable/motion references are not supported. */
  ref(group: 'colors', key: UiColorRole): UiThemeReference<UiThemeColor>;
  ref(group: 'spacing', key: UiSpacingRole): UiThemeReference<number>;
  ref(group: 'radii', key: UiRadiusRole): UiThemeReference<number>;
  ref(group: 'metrics', key: keyof UiDensityTokens): UiThemeReference<number>;
  ref(group: 'interaction', key: keyof UiInteractionTokens): UiThemeReference<number>;
  ref(group: 'typography', role: UiTypographyRole, metric: 'fontSize' | 'lineHeight'): UiThemeReference<number>;
  /** Derives an explicit nested scope, retaining the parent when definitions and resolved
   * groups are unchanged. A child cannot introduce custom names or change scalar variable kinds.
   * Motion overrides are whole pairs; equal normalized pairs share their previous identity. */
  derive<const V extends UiThemeVariables, const M extends UiThemeMotions = {}>(scope: UiThemeScope<V, M>,
    overrides?: UiThemeOverrides<NoInfer<V>, NoInfer<M>>, density?: UiDensityName): UiThemeScope<V, M>;
  /** Recursively resolves built-in token references inside a plain style/descriptor value,
   * returning a frozen copy without mutating the input. Foreign objects, accessors, cycles
   * and excessive nesting are rejected. */
  resolve<S extends UiThemeScope, T>(scope: S, value: T): UiResolvedThemeValue<T>;
  /** Evaluates the factory once per call and compiles via ui.styleRecipe. Recompile on scope changes; no automatic cache or subscription. */
  recipe<const V extends UiStyleVariants = {}, S extends UiThemeScope = UiThemeScope>(scope: S,
    factory: (scope: S) => UiStyleRecipeDefinition<V>): UiStyleRecipe<V>;
  /** Evaluates the factory once and compiles a sparse style modifier. Later scope changes do not update it. */
  modifier<S extends UiThemeScope>(scope: S, factory: (scope: S) => UiInlineStyle): UiModifier;
}>;
