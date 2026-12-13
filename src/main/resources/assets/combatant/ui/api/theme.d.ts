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
export type UiThemeDefinition = {
  colors: Record<UiColorRole, UiThemeColor>;
  spacing: Record<UiSpacingRole, number>;
  radii: Record<UiRadiusRole, number>;
  typography: Record<UiTypographyRole, UiTypographyTokens>;
  densities: Record<UiDensityName, UiDensityTokens>;
  interaction: UiInteractionTokens;
};
/** Null clears optional font overrides, restoring native resolution of those fields. */
export type UiTypographyOverride = Partial<Pick<UiTypographyTokens, "fontSize" | "lineHeight">> & {
  [K in "fontFamily" | "fontWeight" | "fontStyle"]?: UiTypographyTokens[K] | null;
};
export type UiThemeOverrides = {
  colors?: Partial<UiThemeDefinition["colors"]>;
  spacing?: Partial<UiThemeDefinition["spacing"]>;
  radii?: Partial<UiThemeDefinition["radii"]>;
  typography?: Partial<Record<UiTypographyRole, UiTypographyOverride>>;
  densities?: Partial<Record<UiDensityName, Partial<UiDensityTokens>>>;
  interaction?: Partial<UiInteractionTokens>;
};
declare const scopeIdentity: unique symbol;
export type UiThemeScope = Readonly<{
  [scopeIdentity]: true;
  colors: Readonly<UiThemeDefinition["colors"]>;
  spacing: Readonly<UiThemeDefinition["spacing"]>;
  radii: Readonly<UiThemeDefinition["radii"]>;
  typography: { readonly [R in UiTypographyRole]: Readonly<UiTypographyTokens & { fontRole: R }> };
  densities: Readonly<Record<UiDensityName, Readonly<UiDensityTokens>>>;
  density: UiDensityName;
  metrics: Readonly<UiDensityTokens>;
  interaction: Readonly<UiInteractionTokens>;
}>;
export declare const theme: Readonly<{
  /** Creates a complete, validated scope; density defaults to regular. */
  define(definition: UiThemeDefinition, density?: UiDensityName): UiThemeScope;
  /** Shares unchanged token groups and profiles; does not mutate the parent. */
  derive(scope: UiThemeScope, overrides?: UiThemeOverrides, density?: UiDensityName): UiThemeScope;
  /** Evaluates the factory once for this scope and compiles via ui.styleRecipe. */
  recipe<const V extends UiStyleVariants = {}>(scope: UiThemeScope,
    factory: (scope: UiThemeScope) => UiStyleRecipeDefinition<V>): UiStyleRecipe<V>;
  /** Compiles a native sparse style modifier from tokens in this scope. */
  modifier(scope: UiThemeScope, factory: (scope: UiThemeScope) => UiInlineStyle): UiModifier;
}>;
