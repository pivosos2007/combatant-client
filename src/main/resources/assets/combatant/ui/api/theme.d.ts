/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier, UiStyleRecipe, UiStyleRecipeDefinition, UiStyleVariants } from "./ui.js";
import type { UiResolvedColor } from "./paint.js";

/** Theme color token or direct color string. */
export type UiColor = `#${string}` | string;

/** Text effect name consumed by UiTextEffectRenderer. */
export type UiTextEffect = "none" | "flow" | "pulse" | "stripe" | string;

/** Utility-token class string parsed by UiStyleParser. */
export type UiStyleClass = string;

/** Resolved colors use Combatant's alpha-first hexadecimal convention. */
export type UiThemeColor = UiResolvedColor;
export type UiColorRole = "background" | "surface" | "raised" | "field" | "border" | "muted" | "text"
  | "accent" | "accentHover" | "accentPress" | "onAccent" | "danger" | "disabled"
  | "control" | "controlMuted" | "disabledSurface" | "selected" | "focus";
export type UiSpacingRole = "xs" | "sm" | "md" | "lg" | "xl";
export type UiRadiusRole = "sm" | "md" | "lg" | "xl";
export type UiTypographyRole = NonNullable<UiInlineStyle["fontRole"]>;
export type UiDensityName = "compact" | "regular" | "comfortable";
export type UiTypographyTokens = {
  fontSize: number;
  lineHeight: number;
  fontFamily?: string;
  fontWeight?: number;
  fontStyle?: NonNullable<UiInlineStyle["fontStyle"]>;
};
export type UiDensityTokens = {
  controlHeight: number;
  rowHeight: number;
  controlPaddingX: number;
  controlGap: number;
};
export type UiInteractionTokens = {
  hoverAlpha: number;
  pressAlpha: number;
  disabledOpacity: number;
  focusRingWidth: number;
};
export type UiThemeValue = UiThemeColor | number | boolean;
declare const referenceIdentity: unique symbol;
export type UiThemeReference<T extends UiThemeValue> = Readonly<{ [referenceIdentity]: T }>;
export type UiThemeVariable<T extends UiThemeValue = UiThemeValue> = T | UiThemeReference<T>;
export type UiThemeVariables = Readonly<Record<string, UiThemeVariable>>;
export type UiResolvedThemeVariable<T> = T extends UiThemeReference<infer R> ? R
  : T extends UiThemeColor ? UiThemeColor : T extends number ? number : T extends boolean ? boolean : never;
export type UiThemeDefinition<V extends UiThemeVariables = UiThemeVariables> = {
  colors: Record<UiColorRole, UiThemeColor>;
  spacing: Record<UiSpacingRole, number>;
  radii: Record<UiRadiusRole, number>;
  typography: Record<UiTypographyRole, UiTypographyTokens>;
  densities: Record<UiDensityName, UiDensityTokens>;
  interaction: UiInteractionTokens;
  /** Optional semantic variables: finite numbers, booleans, ARGB colors or built-in token references. */
  variables?: V;
};
/** Null clears optional font overrides, restoring native resolution of those fields. */
export type UiTypographyOverride = Partial<Pick<UiTypographyTokens, "fontSize" | "lineHeight">> & {
  [K in "fontFamily" | "fontWeight" | "fontStyle"]?: UiTypographyTokens[K] | null;
};
export type UiThemeOverrides<V extends UiThemeVariables = UiThemeVariables> = {
  colors?: Partial<UiThemeDefinition["colors"]>;
  spacing?: Partial<UiThemeDefinition["spacing"]>;
  radii?: Partial<UiThemeDefinition["radii"]>;
  typography?: Partial<Record<UiTypographyRole, UiTypographyOverride>>;
  densities?: Partial<Record<UiDensityName, Partial<UiDensityTokens>>>;
  interaction?: Partial<UiInteractionTokens>;
  /** Undefined inherits. A child may replace a declared variable with one of the same kind. */
  variables?: keyof V extends never ? Readonly<Record<string, never>>
    : { readonly [K in keyof V]?: UiThemeVariable<UiResolvedThemeVariable<V[K]>> };
};
declare const scopeIdentity: unique symbol;
export type UiThemeScope<V extends UiThemeVariables = UiThemeVariables> = Readonly<{
  [scopeIdentity]: V;
  colors: Readonly<UiThemeDefinition["colors"]>;
  spacing: Readonly<UiThemeDefinition["spacing"]>;
  radii: Readonly<UiThemeDefinition["radii"]>;
  typography: { readonly [R in UiTypographyRole]: Readonly<UiTypographyTokens & { fontRole: R }> };
  densities: Readonly<Record<UiDensityName, Readonly<UiDensityTokens>>>;
  density: UiDensityName;
  metrics: Readonly<UiDensityTokens>;
  interaction: Readonly<UiInteractionTokens>;
  variables: { readonly [K in keyof V]: UiResolvedThemeVariable<V[K]> };
}>;
export declare const theme: Readonly<{
  /** Creates a complete, validated scope; density defaults to regular. */
  define<const V extends UiThemeVariables>(definition: UiThemeDefinition<V> & { variables: V }, density?: UiDensityName): UiThemeScope<V>;
  define(definition: UiThemeDefinition, density?: UiDensityName): UiThemeScope<{}>;
  /** References resolve in the effective scope; no references to other custom variables. */
  ref(group: 'colors', key: UiColorRole): UiThemeReference<UiThemeColor>;
  ref(group: 'spacing', key: UiSpacingRole): UiThemeReference<number>;
  ref(group: 'radii', key: UiRadiusRole): UiThemeReference<number>;
  ref(group: 'metrics', key: keyof UiDensityTokens): UiThemeReference<number>;
  ref(group: 'interaction', key: keyof UiInteractionTokens): UiThemeReference<number>;
  ref(group: 'typography', role: UiTypographyRole, metric: 'fontSize' | 'lineHeight'): UiThemeReference<number>;
  /** Shares unchanged token groups and profiles; does not mutate the parent. */
  derive<const V extends UiThemeVariables>(scope: UiThemeScope<V>, overrides?: UiThemeOverrides<NoInfer<V>>, density?: UiDensityName): UiThemeScope<V>;
  /** Evaluates the factory once for this scope and compiles via ui.styleRecipe. */
  recipe<const V extends UiStyleVariants = {}, S extends UiThemeScope = UiThemeScope>(scope: S,
    factory: (scope: S) => UiStyleRecipeDefinition<V>): UiStyleRecipe<V>;
  /** Compiles a native sparse style modifier from tokens in this scope. */
  modifier<S extends UiThemeScope>(scope: S, factory: (scope: S) => UiInlineStyle): UiModifier;
}>;
