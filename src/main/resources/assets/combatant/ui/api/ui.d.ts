/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// BEGIN GENERATED UI CONTRACT
// Generated from tools/ui-script-compiler/ui.schema.json; run generateUiApiContract to update.

/** Runtime authoring contract exposed by ui.contract. */
export type UiAuthoringContract = {
  readonly version: number;
  readonly nodeTypes: readonly UiNodeType[];
  readonly styleKeys: readonly (keyof UiInlineStyle)[];
  /** Legacy/alternate authoring keys normalized to one canonical style key by ui.js. */
  readonly styleAliases: Readonly<Record<string, keyof UiInlineStyle>>;
};

/** Node kinds understood by the runtime layout/render/input layers. */
export type UiNodeType =
  | "root"
  | "panel"
  | "row"
  | "column"
  | "stack"
  | "text"
  | "image"
  | "svg"
  | "shape"
  | "connector"
  | "vector"
  | "path"
  | "item"
  | "button"
  | "scroll"
  | "spacer"
  | "input"
  | "input_text"
  | "checkbox"
  | "slider"
  | "divider"
  | "canvas";

/** String reference dispatched through UiActionRegistry. */
export type UiActionRef = string;

/** Event map stored on a node spec. Values reference registered runtime actions. */
export type UiEvents = {
  /** Fired by pointer release on the same pressed node. */
  click?: UiActionRef;
  /** Fired by secondary pointer release on the same pressed node. */
  secondaryClick?: UiActionRef;
  /** Fired by auxiliary pointer release on the same pressed node. */
  auxiliaryClick?: UiActionRef;
  /** Value change event for host-backed controls. */
  change?: UiActionRef;
  /** Text/input event for host-backed controls. */
  input?: UiActionRef;
  /** Scroll event for scroll containers or host-backed controls. */
  scroll?: UiActionRef;
};

/** Convenience event aliases normalized into events. */
export type UiEventAliases = {
  onClick?: UiActionRef;
  onSecondaryClick?: UiActionRef;
  onAuxiliaryClick?: UiActionRef;
  onChange?: UiActionRef;
  onInput?: UiActionRef;
  onScroll?: UiActionRef;
};

/** Cross-axis alignment used by row/column/stack assignment. */
export type UiAlign = "start" | "center" | "end" | "stretch";

/** Main-axis free-space placement used by row/column/stack assignment. */
export type UiJustify = "start" | "center" | "end" | "between" | "around" | "evenly";

/** Overflow mode. Non-visible modes clip and may use scroll state. */
export type UiOverflow = "visible" | "hidden" | "scroll-x" | "scroll-y" | "scroll";

export type UiInlineStyle = {
  width?: number | `${number}%` | "auto" | "fill" | "fit" | null;
  height?: number | `${number}%` | "auto" | "fill" | "fit" | null;
  minWidth?: number | `${number}%` | null;
  minHeight?: number | `${number}%` | null;
  maxWidth?: number | `${number}%` | null;
  maxHeight?: number | `${number}%` | null;
  /** Positive border-box width/height ratio; zero disables and null inherits. */
  aspectRatio?: number | null;
  /** Native whitespace-separated tracks; none clears columns and inherited rows; null inherits. */
  gridTemplateColumns?: string | null;
  /** Native explicit row tracks; none clears explicit rows; omitted rows are implicit auto. */
  gridTemplateRows?: string | null;
  /** Zero-based grid row (0–65535); auto resets the coordinate; null inherits. */
  gridRow?: number | "auto" | null;
  /** Zero-based grid column (0–65535); auto resets the coordinate; null inherits. */
  gridColumn?: number | "auto" | null;
  /** Grid row span (integer 1–65536); 1 resets the span; null inherits. */
  rowSpan?: number | null;
  /** Grid column span (integer 1–65536); 1 resets the span; null inherits. */
  columnSpan?: number | null;
  padding?: number;
  paddingX?: number;
  /** @deprecated Prefer paddingX. */
  paddingHorizontal?: number;
  paddingY?: number;
  /** @deprecated Prefer paddingY. */
  paddingVertical?: number;
  paddingLeft?: number;
  paddingTop?: number;
  paddingRight?: number;
  paddingBottom?: number;
  margin?: number;
  marginX?: number;
  /** @deprecated Prefer marginX. */
  marginHorizontal?: number;
  marginY?: number;
  /** @deprecated Prefer marginY. */
  marginVertical?: number;
  marginLeft?: number;
  marginTop?: number;
  marginRight?: number;
  marginBottom?: number;
  /** Nonnegative logical main-axis gap between flex items and grid tracks: */
  /** finite numbers only; negative, nonfinite and non-numeric values are rejected. */
  gap?: number;
  /** Nonnegative logical cross-axis gap between wrapped flex lines; omitted uses gap. */
  lineGap?: number;
  /** @deprecated Prefer flexGrow. */
  grow?: number;
  flexGrow?: number;
  /** Explicit main-axis shrink weight. Default 0 preserves legacy fixed-size behavior. */
  /** @deprecated Prefer flexShrink. */
  shrink?: number;
  flexShrink?: number;
  /** Preferred flex main-axis border-box size in logical units or unsigned decimal percent. Null inherits; auto explicitly resets. */
  flexBasis?: number | "auto" | `${number}%` | null;
  /** Browser-like container flow. display:flex defaults to row; block maps to vertical flow. */
  display?: "flex" | "block";
  flexDirection?: "row" | "column" | "horizontal" | "vertical" | "x" | "y" | "col";
  /** Flex-line wrapping for row and column containers: nowrap keeps one line; wrap breaks lines in available main-axis space. */
  flexWrap?: "nowrap" | "wrap";
  position?: "absolute" | "relative" | "static" | "flow";
  /** @deprecated Prefer position: "absolute" or "relative". */
  absolute?: boolean;
  left?: number;
  top?: number;
  right?: number;
  bottom?: number;
  /** @deprecated Prefer left. */
  x?: number;
  /** @deprecated Prefer top. */
  y?: number;
  /** @deprecated Prefer alignItems. */
  align?: "start" | "center" | "end" | "stretch" | "left" | "right" | "top" | "bottom" | "middle" | "fill";
  alignItems?: "start" | "center" | "end" | "stretch" | "left" | "right" | "top" | "bottom" | "middle" | "fill";
  /** Cross-axis alignment override for this flex item; omitted inherits alignItems. */
  alignSelf?: "start" | "center" | "end" | "stretch" | "left" | "right" | "top" | "bottom" | "middle" | "fill";
  /** @deprecated Prefer justifyContent. */
  justify?: "start" | "center" | "end" | "between" | "around" | "evenly" | "left" | "right" | "top" | "bottom" | "middle" | "space-between" | "space-around" | "space-evenly";
  justifyContent?: "start" | "center" | "end" | "between" | "around" | "evenly" | "left" | "right" | "top" | "bottom" | "middle" | "space-between" | "space-around" | "space-evenly";
  /** Cross-axis distribution of wrapped flex lines: start, center, end, stretch, between, around, evenly and compatible aliases. */
  alignContent?: "start" | "center" | "end" | "stretch" | "between" | "around" | "evenly" | "left" | "right" | "top" | "bottom" | "middle" | "fill" | "space-between" | "space-around" | "space-evenly";
  overflow?: "visible" | "hidden" | "clip" | "scroll-x" | "scroll-y" | "scroll" | "x" | "y" | "auto";
  /** @deprecated Prefer borderRadius for ordinary layout boxes. */
  radius?: number;
  borderRadius?: number;
  /** @deprecated Prefer backgroundColor. */
  background?: string | number;
  backgroundColor?: string | number;
  borderColor?: string | number;
  /** @deprecated Prefer borderColor. */
  strokeColor?: string | number;
  borderWidth?: number;
  /** @deprecated Prefer borderWidth. */
  strokeWidth?: number;
  /** @deprecated Prefer boxShadow. */
  shadow?: false | { color?: string | number; blur?: number; innerAlpha?: number };
  boxShadow?: false | { color?: string | number; blur?: number; innerAlpha?: number };
  shadowColor?: string | number;
  shadowBlur?: number;
  shadowInnerAlpha?: number;
  blur?: boolean;
  blurQuality?: number;
  blurBrightness?: number;
  blurAlpha?: number;
  liquidGlass?: boolean;
  clip?: boolean;
  marquee?: boolean;
  color?: string | number;
  /** @deprecated Prefer color. */
  textColor?: string | number;
  fontRole?: "display" | "heading" | "body" | "action" | "label" | "identity" | "numeric" | "technical";
  fontFamily?: string;
  /** Numeric font weight 1–1000 or a named weight such as medium or semibold. */
  fontWeight?: number | string;
  fontStyle?: "normal" | "italic" | "oblique";
  /** Preferred authored font size in logical UI units. 18 equals backend scale 1.0. */
  fontSize?: number;
  /** Optional line-box height in logical UI units. */
  lineHeight?: number;
  /** @deprecated Legacy multiplicative backend scale. Prefer fontSize. */
  fontScale?: number;
  /** @deprecated Legacy multiplicative backend scale. Prefer fontSize. */
  textScale?: number;
  textShadow?: boolean;
  textEffect?: string;
  textEffectSpeed?: number;
  textBackend?: string;
  maxTextWidth?: number;
  ellipsis?: boolean;
  /** Text wrapping mode. nowrap preserves legacy single-line behavior; pre-wrap preserves authored spaces and line breaks. */
  whiteSpace?: "nowrap" | "normal" | "pre-wrap";
  /** Long-token wrapping policy used when whiteSpace allows wrapping. */
  overflowWrap?: "normal" | "break-word" | "anywhere";
  /** Maximum rendered line count. 0/undefined means unlimited. */
  maxLines?: number;
  /** Overflow handling for constrained text. */
  textOverflow?: "clip" | "ellipsis";
  textAlign?: "left" | "center" | "right" | "end" | string;
  cursor?: string;
  blend?: string;
  /** Multiplies this node and its rendered subtree alpha. On a layer:true node the value is applied once to the finished layer (group opacity). */
  opacity?: number;
  /** Establishes an isolated retained paint layer (stacking context). The node and its subtree paint in layer order with isolated batches; opacity and runtimeOpacity apply once to the finished layer. */
  layer?: boolean;
  /** Integer paint and hit-test order among siblings; only valid with layer:true. Higher values paint later (in front); ties preserve tree order. */
  zIndex?: number;
  /** Clips a layer:true node and its subtree to its transformed bounds (bounds) or rounded contour using borderRadius (rounded). Analytic anti-aliased clip without stencil. */
  layerClip?: "none" | "bounds" | "rounded";
  /** Paint-only horizontal translation in logical UI units. Layout bounds and layout flow are unchanged. */
  translateX?: number;
  /** Paint-only vertical translation in logical UI units. Layout bounds and layout flow are unchanged. */
  translateY?: number;
  /** Positive uniform paint-only scale about the transform origin. Layout bounds, layout flow and hit testing use the transformed geometry. */
  scale?: number;
  /** Horizontal transform origin relative to the node bounds: logical units from the left edge, a percentage, or left/center/right. Defaults to center. */
  transformOriginX?: number | `${number}%` | "left" | "center" | "right";
  /** Vertical transform origin relative to the node bounds: logical units from the top edge, a percentage, or top/center/bottom. Defaults to center. */
  transformOriginY?: number | `${number}%` | "top" | "center" | "bottom";
};

/** Layout fields that can be placed inline on node init objects. */
export type UiLayoutProps = {
  /** Logical or relative width, or native auto/fill/fit policy. Null inherits. */
  width?: UiInlineStyle["width"];
  /** Logical or relative height, or native auto/fill/fit policy. Null inherits. */
  height?: UiInlineStyle["height"];
  /** Minimum width in logical units or percent of the definite parent inner viewport. Null inherits. */
  minWidth?: UiInlineStyle["minWidth"];
  /** Minimum height in logical units or percent of the definite parent inner viewport. Null inherits. */
  minHeight?: UiInlineStyle["minHeight"];
  /** Maximum width in logical units or percent of the definite parent inner viewport. Null inherits. */
  maxWidth?: UiInlineStyle["maxWidth"];
  /** Maximum height in logical units or percent of the definite parent inner viewport. Null inherits. */
  maxHeight?: UiInlineStyle["maxHeight"];
  /** Preferred border-box aspect ratio. Independent explicit sizes retain native precedence. */
  aspectRatio?: UiInlineStyle["aspectRatio"];
  gridTemplateColumns?: UiInlineStyle["gridTemplateColumns"];
  gridTemplateRows?: UiInlineStyle["gridTemplateRows"];
  gridRow?: UiInlineStyle["gridRow"];
  gridColumn?: UiInlineStyle["gridColumn"];
  rowSpan?: UiInlineStyle["rowSpan"];
  columnSpan?: UiInlineStyle["columnSpan"];
  /** Spacing fields use canonical logical UI units and are scaled once at paint time. */
  padding?: UiInlineStyle["padding"];
  paddingX?: UiInlineStyle["paddingX"];
  paddingHorizontal?: UiInlineStyle["paddingHorizontal"];
  paddingY?: UiInlineStyle["paddingY"];
  paddingVertical?: UiInlineStyle["paddingVertical"];
  paddingLeft?: UiInlineStyle["paddingLeft"];
  paddingTop?: UiInlineStyle["paddingTop"];
  paddingRight?: UiInlineStyle["paddingRight"];
  paddingBottom?: UiInlineStyle["paddingBottom"];
  margin?: UiInlineStyle["margin"];
  marginX?: UiInlineStyle["marginX"];
  marginHorizontal?: UiInlineStyle["marginHorizontal"];
  marginY?: UiInlineStyle["marginY"];
  marginVertical?: UiInlineStyle["marginVertical"];
  marginLeft?: UiInlineStyle["marginLeft"];
  marginTop?: UiInlineStyle["marginTop"];
  marginRight?: UiInlineStyle["marginRight"];
  marginBottom?: UiInlineStyle["marginBottom"];
  /** Nonnegative logical gap between flex items or grid tracks; omitted inherits. */
  gap?: UiInlineStyle["gap"];
  /** Cross-axis gap between wrapped flex lines; falls back to gap when omitted. */
  lineGap?: UiInlineStyle["lineGap"];
  /** @deprecated Prefer style.flexGrow (or flexGrow while using legacy promoted props). */
  grow?: UiInlineStyle["grow"];
  /** Main-axis grow weight inside row/column layout. */
  flexGrow?: UiInlineStyle["flexGrow"];
  /** @deprecated Prefer style.flexShrink (or flexShrink while using legacy promoted props). */
  shrink?: UiInlineStyle["shrink"];
  /** Explicit main-axis shrink weight. */
  flexShrink?: UiInlineStyle["flexShrink"];
  /** Preferred flex main-axis basis; percentages resolve against the definite parent inner viewport. */
  flexBasis?: UiInlineStyle["flexBasis"];
  /** Browser-style flow aliases promoted into inline style. */
  display?: UiInlineStyle["display"];
  flexDirection?: UiInlineStyle["flexDirection"];
  /** Wraps flex items onto additional lines when main-axis space is exhausted. */
  flexWrap?: UiInlineStyle["flexWrap"];
  /** Browser-style position. Canonical values are absolute or relative; static/flow remain legacy aliases. */
  position?: UiInlineStyle["position"];
  /** Removes the node from normal parent flow and uses x/y offsets. */
  absolute?: UiInlineStyle["absolute"];
  /** Canonical inset aliases. left/top override x/y when both are supplied. */
  left?: UiInlineStyle["left"];
  top?: UiInlineStyle["top"];
  right?: UiInlineStyle["right"];
  bottom?: UiInlineStyle["bottom"];
  /** @deprecated Legacy absolute x alias. Prefer left. */
  x?: UiInlineStyle["x"];
  /** @deprecated Legacy absolute y alias. Prefer top. */
  y?: UiInlineStyle["y"];
  /** Parent-controlled cross-axis alignment. left/right/top/bottom are web-style aliases. */
  align?: UiInlineStyle["align"];
  alignItems?: UiInlineStyle["alignItems"];
  /** Per-item cross-axis alignment override inside a flex row or column. */
  alignSelf?: UiInlineStyle["alignSelf"];
  /** Parent-controlled main-axis placement. */
  justify?: UiInlineStyle["justify"];
  justifyContent?: UiInlineStyle["justifyContent"];
  /** Packs, stretches, or distributes wrapped flex lines on the cross axis. */
  alignContent?: UiInlineStyle["alignContent"];
  /** Overflow and scroll behavior. */
  overflow?: UiInlineStyle["overflow"];
};

/** Plain object shape returned by script render functions. */
export type UiNode = {
  /** Runtime node kind. */
  type: UiNodeType;
  /** Stable reconciliation key. Use keys for dynamic lists. */
  key?: string;
  /** Utility token class string parsed by UiStyleParser. */
  class?: string;
  /** React-style alias merged with class. */
  className?: string;
  /** Sparse inline style applied after class tokens. */
  style?: UiInlineStyle;
  /** Raw data props visible to renderers, input, and asset providers. */
  props?: Record<string, unknown>;
  /** Event bindings by event name. */
  events?: UiEvents;
  /** Extra debug/tooling metadata. */
  meta?: Record<string, unknown>;
  /** Child nodes. */
  children?: UiNode[];
} & UiLayoutProps & UiEventAliases;

/** Complete detached opening declaration consumed by native portal admission. */
export type UiPortalOpening = Readonly<{
  mode: "non-modal" | "modal";
  side: "top" | "bottom" | "left" | "right";
  alignment: "start" | "center" | "end";
  width: number;
  height: number;
  gap: number;
  viewportInset: number;
  flip: boolean;
  minAnchorWidth: boolean;
  minWidth: number;
  minHeight: number;
  escape: boolean;
  outsidePrimary: boolean;
}>;

/** Portal authoring options; omitted fields use the generated policy defaults. */
export type UiPortalOptions = Readonly<{
  mode?: UiPortalOpening["mode"];
  side?: UiPortalOpening["side"];
  alignment?: UiPortalOpening["alignment"];
  width: UiPortalOpening["width"];
  height: UiPortalOpening["height"];
  gap?: UiPortalOpening["gap"];
  viewportInset?: UiPortalOpening["viewportInset"];
  flip?: UiPortalOpening["flip"];
  minAnchorWidth?: UiPortalOpening["minAnchorWidth"];
  minWidth?: UiPortalOpening["minWidth"];
  minHeight?: UiPortalOpening["minHeight"];
  escape?: UiPortalOpening["escape"];
  outsidePrimary?: UiPortalOpening["outsidePrimary"];
}>;

/** Detached metadata of a native-admitted material; not a definition handle or input permission. */
export type UiMaterialParameterMetadata = Readonly<{
  name: string;
} & (
  | { kind: "float"; unit: "SCALAR" | "FRACTION" | "LOGICAL_PX" | "DEGREES" | "NANOMETRES"; defaultValue: number; range: readonly [number, number] | null }
  | { kind: "argb"; unit: "ARGB"; defaultValue: number; range: null }
  | { kind: "bool"; unit: "VALUE"; defaultValue: boolean; range: null }
  | { kind: "int"; unit: "SCALAR" | "FRACTION" | "LOGICAL_PX" | "DEGREES" | "NANOMETRES" | "VALUE"; defaultValue: number; range: readonly [number, number] | null }
  | { kind: "vec2"; unit: "SCALAR" | "FRACTION" | "LOGICAL_PX" | "DEGREES" | "NANOMETRES"; defaultValue: readonly [number, number]; range: readonly [number, number] | null }
  | { kind: "vec3"; unit: "SCALAR" | "FRACTION" | "LOGICAL_PX" | "DEGREES" | "NANOMETRES"; defaultValue: readonly [number, number, number]; range: readonly [number, number] | null }
  | { kind: "vec4"; unit: "SCALAR" | "FRACTION" | "LOGICAL_PX" | "DEGREES" | "NANOMETRES"; defaultValue: readonly [number, number, number, number]; range: readonly [number, number] | null }
)>;
export type UiMaterialMetadata = Readonly<{
  id: string;
  parameters: readonly UiMaterialParameterMetadata[];
  defaultInputs: Readonly<{ lighting: "NONE" | "CAPTURED_SCENE" | "CURRENT_TARGET"; explicitBackdrop: boolean; materialTexture: boolean }>;
}>;

/** Exact node identity segment on the owner path; never a joined string or child index. */
export type UiSurfaceMaterialPathSegment = Readonly<{
  /** Stable reconciliation key of the node on the exact owner path. */
  key: string;
  /** Exact lower-case native node kind on the owner path. */
  type: UiNodeType;
}>;
/** One owner-admitted material description; informational metadata only. */
export type UiSurfaceMaterialEntry = Readonly<{
  /** Root-to-node path including the root, preserving exact keys and native node kinds. */
  path: readonly UiSurfaceMaterialPathSegment[];
  /** Detached metadata from the current native definition; not a definition handle, lease or permission. */
  material: UiMaterialMetadata;
}>;
/** Detached surface material metadata for one owner grant revision; never a resource grant. */
export type UiSurfaceMaterials = Readonly<{
  /** Exact positive owner revision (i64); values outside the safe integer range decode as bigint. */
  revision: UiInt64;
  /** Empty for an explicitly bound empty grant set; ordinary contexts omit surfaceMaterials entirely. */
  entries: readonly UiSurfaceMaterialEntry[];
}>;

/** Per-render host inputs. Snapshot mutation is not a host state write or a mounted subscription. */
export type UiRenderContext<P extends object = Record<string, unknown>> = Readonly<{
  /** Exact host frame counter (i64). */
  frame: UiInt64;
  /** Host time value in seconds. */
  time: number;
  /** Delta time in seconds. */
  delta: number;
  /** Host surface width in logical UI units. */
  width: number;
  /** Host surface height in logical UI units. */
  height: number;
  /** Detached plain snapshot props; treat recursively as read-only. */
  props: UiSnapshot<P>;
  /** Detached owner material metadata for this exact grant revision; distinct from any same-named props field. Absent on ordinary contexts; an explicitly bound empty grant set is present with entries: []. Informational only: never a resource handle, grant, capability or native override. Mutation affects only this invocation. */
  surfaceMaterials?: UiSurfaceMaterials;
}>;
// END GENERATED UI CONTRACT

/** Asset kind name passed to UiAssetResolver and UiAssetRegistry. */
export type UiAssetKind =
  | "texture"
  | "gui-sprite"
  | "svg"
  | "player-head"
  | "media-artwork"
  | "item"
  | string;

/** Common asset fields copied into node props. */
export type UiAsset = {
  /** Asset kind. Alias: kind. */
  assetType?: UiAssetKind;
  /** Asset id, usually a Minecraft identifier string. Alias: id. */
  asset?: string;
  /** Asset id alias. */
  id?: string;
  /** Intrinsic width used by layout when explicit width is absent. */
  intrinsicWidth?: number;
  /** Intrinsic height used by layout when explicit height is absent. */
  intrinsicHeight?: number;
};


export type UiViewBox =
  | string
  | readonly [number, number, number, number]
  | { x?: number; y?: number; minX?: number; minY?: number; width: number; height: number };

/** Shared SVG/data coordinate container. Child vector primitives resolve against this viewBox. */
export type UiVectorNode = UiNode & {
  type: "vector";
  viewBox?: UiViewBox;
  viewBoxX?: number;
  viewBoxY?: number;
  viewBoxWidth?: number;
  viewBoxHeight?: number;
  /** SVG-like y-down by default; "up"/"cartesian" makes positive y point upward for charts. */
  yAxis?: "down" | "up" | "cartesian" | "math";
  coordinateSystem?: "down" | "up" | "cartesian" | "math";
  /** ViewBox fit mode. "meet" fits uniformly, "slice" covers uniformly, "none" stretches X/Y independently. */
  preserveAspectRatio?: string;
  viewBoxAlign?: string;
};

/** Text node shape. */
export type UiTextNode = Omit<UiNode, "align"> & {
  type: "text";
  /** Text content. */
  text?: string;
  /** ViewBox-space text position inside ui.vector/ui.plot. Explicit by design: top-level x/y remain legacy layout aliases. */
  vectorX?: number;
  vectorY?: number;
  /** Horizontal anchor for vector-positioned text. */
  textAnchor?: "start" | "middle" | "center" | "end" | "right";
  /** Vertical anchor for vector-positioned text. */
  verticalAnchor?: "top" | "middle" | "center" | "bottom" | "end";
  coordinateSpace?: "viewBox" | "local" | "bounds";
  /** Convenience alias promoted into style.fontSize. Uses logical UI units. */
  fontSize?: number;
  /** Convenience alias promoted into style.lineHeight. */
  lineHeight?: number;
  /** Convenience alias promoted into style.fontRole. */
  fontRole?: UiInlineStyle["fontRole"];
  /** Convenience alias promoted into style.fontFamily. */
  fontFamily?: string;
  /** Convenience alias promoted into style.fontWeight. */
  fontWeight?: UiInlineStyle["fontWeight"];
  /** Convenience alias promoted into style.fontStyle. */
  fontStyle?: UiInlineStyle["fontStyle"];
  /** Maximum rendered text width in logical UI units. Layout maxWidth remains available through style/maxWidth. */
  maxTextWidth?: number;
  /** Legacy text-alignment alias accepted by normalize(). */
  align?: "left" | "center" | "right" | "end";
  /** Text alignment inside the node bounds. */
  textAlign?: "left" | "center" | "right" | "end";
  /** Enables text shortening when maxTextWidth is set. */
  ellipsis?: boolean;
  whiteSpace?: UiInlineStyle["whiteSpace"];
  overflowWrap?: UiInlineStyle["overflowWrap"];
  maxLines?: number;
  textOverflow?: UiInlineStyle["textOverflow"];
  /** Enables clipping mode for scrolling/fading text behavior. */
  marquee?: boolean;
  runtimeMarquee?: boolean;
  marqueeAlways?: boolean;
  marqueeSpeed?: number;
  marqueeHoldMs?: number;
  /** Glow color (ARGB or color string), independent of the foreground glyph color. */
  textGlowColor?: string | number;
  /** Glow radius in logical UI units, clamped to 0..4 before render scaling. */
  textGlowWidth?: number;
  /** Glow strength in the 0..1 range. */
  textGlowStrength?: number;
};

/** Image-like node shape. */
export type UiImageNode = UiNode & UiAsset & {
  type: "image" | "svg";
  /** Image fit mode. */
  fit?: "contain" | "cover" | "stretch";
  /** Optional tint value consumed by renderer bridges. */
  tint?: string;
};


export type UiCornerKind = "square" | "rounded" | "chamfered" | "concave" | "notched" | "custom";

export type UiCornerSpec =
  | UiCornerKind
  | number
  | {
      kind?: UiCornerKind;
      type?: UiCornerKind;
      radius?: number;
      radiusX?: number;
      radiusY?: number;
      cut?: number;
      chamfer?: number;
      cutX?: number;
      cutY?: number;
    };

export type UiCornerMap = {
  tl?: UiCornerSpec;
  tr?: UiCornerSpec;
  br?: UiCornerSpec;
  bl?: UiCornerSpec;
  topLeft?: UiCornerSpec;
  topRight?: UiCornerSpec;
  bottomRight?: UiCornerSpec;
  bottomLeft?: UiCornerSpec;
};

export type UiEdgeKind = "straight" | "notch" | "notched" | "inset" | "cut" | "custom";

export type UiEdgeSpec =
  | UiEdgeKind
  | {
      kind?: UiEdgeKind;
      type?: UiEdgeKind;
      width?: number;
      size?: number;
      depth?: number;
      offset?: number | "center";
    };

export type UiEdgeMap = {
  top?: UiEdgeSpec;
  right?: UiEdgeSpec;
  bottom?: UiEdgeSpec;
  left?: UiEdgeSpec;
};

export type UiCompoundCircleSource = {
  /** Local center x inside the shape node. */
  x: number;
  /** Local center y inside the shape node. */
  y: number;
  radius?: number;
  r?: number;
};

export type UiCompoundBoxSource = {
  /** Local box origin inside the shape node. */
  x?: number;
  y?: number;
  width?: number;
  height?: number;
  w?: number;
  h?: number;
};

/** Code-drawn rectangle/implicit primitive. */
export type UiShapeNode = UiNode & {
  type: "shape";
  shape?:
    | "rect"
    | "quad"
    | "gradient"
    | "rect-gradient"
    | "quad-gradient"
    | "rounded"
    | "rounded-rect"
    | "rounded-gradient"
    | "rounded-gradient-quad"
    | "rounded-conic-gradient"
    | "rounded-stroke-gradient"
    | "rounded-stroke-angular"
    | "grid-beam"
    | "metal-fx"
    | "halo-glow"
    | "category-surface"
    | "rounded-soft-shadow"
    | "rounded-shadow"
    | "rounded-glow"
    | "squircle-glow"
    | "radial-glow-masked"
    | "rounded-rect-gradient"
    | "rounded-corners"
    | "rounded-rect-corners"
    | "chamfered"
    | "beveled"
    | "cut-corner"
    | "notched"
    | "circle"
    | "circle-stroke"
    | "circle-soft-shadow"
    | "ring"
    | "arc"
    | "arc-stroke"
    | "arc-flat"
    | "arc-gradient"
    | "box"
    | "mixed"
    | "flex"
    | "flex-box"
    | "primitive"
    | "island-blob"
    | "island_blob"
    | "metaball"
    | "metaballs"
    | "smooth-box-union"
    | "smooth_box_union"
    | "compound-sdf"
    | "compound_sdf"
    | "chamfered";
  /** Optional viewBox-space rectangle geometry when this shape is inside ui.vector/ui.plot. */
  vectorX?: number;
  vectorY?: number;
  vectorWidth?: number;
  vectorHeight?: number;
  coordinateSpace?: "viewBox" | "local" | "bounds";
  /** Local center x for circle and arc shapes. Inside a vector container this is a viewBox coordinate. */
  cx?: number;
  /** Local center y for circle and arc shapes. Inside a vector container this is a viewBox coordinate. */
  cy?: number;
  /** Radius for rounded rectangles, circles, and arcs. */
  radius?: number;
  /** Top-left radius for rounded-corners shapes. */
  radiusTL?: number;
  /** Top-right radius for rounded-corners shapes. */
  radiusTR?: number;
  /** Bottom-right radius for rounded-corners shapes. */
  radiusBR?: number;
  /** Bottom-left radius for rounded-corners shapes. */
  radiusBL?: number;
  /** Stroke thickness for circle-stroke/ring and arc shapes. */
  thickness?: number;
  /** Arc start angle in degrees. */
  startAngle?: number;
  /** Arc end angle in degrees. */
  endAngle?: number;
  /** Linear gradient start color for gradient shapes and arc-gradient. */
  startColor?: string | number;
  /** Linear gradient end color for gradient shapes and arc-gradient. */
  endColor?: string | number;
  /** Linear gradient angle in degrees. 0 is left-to-right, 90 is top-to-bottom. */
  angle?: number;
  /** Linear gradient offset in pixels. */
  offset?: number;
  /** Explicit per-corner fill color. Overrides start/end interpolation for rect and rounded gradients. */
  topLeftColor?: string | number;
  topRightColor?: string | number;
  bottomRightColor?: string | number;
  bottomLeftColor?: string | number;
  cTopLeft?: string | number;
  cTopRight?: string | number;
  cBottomRight?: string | number;
  cBottomLeft?: string | number;
  /** Linear stroke gradient. Falls back to startColor/endColor when omitted. */
  strokeStartColor?: string | number;
  strokeEndColor?: string | number;
  strokeAngle?: number;
  strokeOffset?: number;
  strokeTopLeftColor?: string | number;
  strokeTopRightColor?: string | number;
  strokeBottomRightColor?: string | number;
  strokeBottomLeftColor?: string | number;
  /** Flexible per-corner geometry. Allows mixed rounded/chamfered/square corners. */
  corners?: UiCornerMap;
  cornerTL?: UiCornerSpec;
  cornerTR?: UiCornerSpec;
  cornerBR?: UiCornerSpec;
  cornerBL?: UiCornerSpec;
  cornerTopLeft?: UiCornerSpec;
  cornerTopRight?: UiCornerSpec;
  cornerBottomRight?: UiCornerSpec;
  cornerBottomLeft?: UiCornerSpec;
  /**
   * Morph each rounded corner toward this logical-pixel radius with the parent
   * selected-state motion. Useful for Material 3 connected button groups and
   * other composable controls. Omit to retain static corner geometry.
   */
  cornerMorphTo?: number;
  /** Flexible per-edge modifiers. */
  edges?: UiEdgeMap;
  edgeTop?: UiEdgeSpec;
  edgeRight?: UiEdgeSpec;
  edgeBottom?: UiEdgeSpec;
  edgeLeft?: UiEdgeSpec;
  cut?: number;
  chamfer?: number;
  bevel?: number;
  notchWidth?: number;
  notchDepth?: number;
  /** Primary shape fill color. */
  fill?: string | number;
  stroke?: string | number;
  strokeWidth?: number;
  /** For exterior glow, additional source-edge feather width in logical pixels. */
  softness?: number;
  /** For rounded-shadow, maximum downward reach in logical pixels. */
  spread?: number;
  /** Legacy exterior halo reach, in logical pixels. Overridden by haloRadius. */
  glow?: number;
  /** Superellipse exponent for squircle-glow. Defaults to 4. */
  exponent?: number;
  /** Exterior glow core width in logical pixels; defaults to zero. */
  coreWidth?: number;
  /** Exterior halo reach beyond the core, in logical pixels. */
  haloRadius?: number;
  /** Exterior glow alpha multiplier in [0, 1]. */
  glowIntensity?: number;
  glowFalloff?: "linear" | "smooth" | "gaussian" | "exponential" | "core-halo";
  glowRadius?: number;
  blur?: number;
  /** Deep-interior soft-shadow coverage multiplier in [0, 1]. */
  innerAlpha?: number;
  /** Smooth-min radius used by IslandBlob and smooth-box-union. */
  smoothing?: number;
  smoothness?: number;
  /** Up to four circle sources for IslandBlob/metaball shapes. Coordinates are local to the node. */
  sources?: UiCompoundCircleSource[];
  /** First/second local rounded boxes for smooth-box-union. */
  first?: UiCompoundBoxSource;
  second?: UiCompoundBoxSource;
  firstRadius?: number;
  secondRadius?: number;
  /** Default two-circle IslandBlob separation when sources are omitted. */
  separation?: number;
  /** Enables the existing liquid-glass material on compatible analytic primitives. */
  liquidGlass?: boolean;
  glassPreset?: "light" | "balanced" | "heavy" | "hud-small" | "hud-large" | "health" | string;
  /** Optional Voronoi structure on top of the current material (primitive shapes only). */
  structureMode?: "voronoi" | "voronoi-cracks" | "voronoi-crystal" | "voronoi-relief" | string;
  structureCellSize?: number;
  structureJitter?: number;
  structureLineWidth?: number;
  structureDepth?: number;
  structureOpacity?: number;
  structureSeed?: number;
  structureColor?: string | number;
  materialMode?: string;
  materialAccent?: string | number;
  materialDetailScale?: number;
  materialRoughness?: number;
  materialBevelStrength?: number;
  materialResponse?: number;
  /** Standard surfaces are procedural; set true to opt into the KTX PBR maps. Ice always uses its texture. */
  materialMicrotexture?: boolean;
  materialThemeSync?: boolean;
  /** Physical scale of procedural grain or machining (larger means broader patterns). */
  materialPatternScale?: number;
  materialTileSize?: number;
  materialNormalStrength?: number;
  materialHeightStrength?: number;
  materialRelief?: number;
  materialRoughnessVariation?: number;
  materialMetallic?: number;
  materialSpecularStrength?: number;
  materialTintStrength?: number;
  materialAnisotropy?: number;
  materialDirection?: number;
  /** Explicit opt-in: samples a snapshot of the background, not the material's own output. */
  materialSceneLighting?: boolean;
  materialSceneSource?: "current" | "captured";
  materialSceneStrength?: number;
  materialSceneRadius?: number;
  materialCoatOpacity?: number;
  /** Local, deterministic ice material for solid primitives and optional glass composition. */
  iceSeed?: number;
  iceDensity?: number;
  iceFrost?: number;
  iceCracks?: number;
  iceBlueAbsorption?: number;
  /** Displacement of the captured background in framebuffer pixels; glass only. */
  iceDisplacementPx?: number;
  iceFacetContrast?: number;
  /** Maximum extra clean-source reveal along ice fractures; glass only. */
  iceClarity?: number;
  /** Enable ice composition on liquid glass without replacing its optical model. */
  glassIce?: boolean;
  glassMaterial?: "ice" | string;
  glassTint?: string | number;
  glassAlpha?: number;
  blurAlpha?: number;
  glassOptics?: "reactive-refraction" | "reactive-smoked" | "etched-glass" | "soft-lens" | string;
  glassRefraction?: number;
  glassBevelWidth?: number;
  glassBevelDepth?: number;
  /** Relative optical depth of the refracting medium; zero disables geometric bending. */
  glassOpticalThickness?: number;
  /** Refractive index of the lens medium. */
  glassIOR?: number;
  /** Surface and transmitted-image roughness [0..1]. */
  glassRoughness?: number;
  /** Frosted subsurface scattering [0..1]. */
  glassFrost?: number;
  glassThemeBlend?: number;
  effectMode?: number;
  effectClipKey?: string;
  effectClipRadius?: number;
  effectSeedKey?: string;
  effectPalette?: readonly (string | number)[];
  effectParams?: readonly number[];
  /** Thin-film coating thickness in nanometers. */
  glassFilmThicknessNm?: number;
  /** Angular interference contribution [0..1]. */
  glassFilmStrength?: number;
  /** Pointer-reactive surface film response [0..1]. */
  glassCoatingResponse?: number;
  /** Fluid optical response only when explicitly enabled on this surface. */
  glassInteraction?: boolean;
  glassTintStrength?: number;
  glassBlurScale?: number;
  /** Optional liquidGL-like SDF deformation; never implied by reactive refraction. */
  glassDeformShape?: boolean;
  /** Opt-in ordered snapshot of underlying UI/lenses; incurs an extra capture. */
  glassStacked?: boolean;
  glassAberration?: number;
  glassMagnification?: number;
  glassTiltX?: number;
  glassTiltY?: number;
  glassSpecular?: boolean;
  glassInteractionStrength?: number;
  glassInteractionRadius?: number;
  glassInteractionViscosity?: number;
  glassCleanReveal?: number;
  /** Enables a stable per-surface frosted refraction jitter. */
  glassFrosted?: boolean;
  /** Frosted jitter amplitude in logical pixels, clamped to 0..4. */
  glassFrostedJitter?: number;
  /** Inner-glow strength, clamped to 0..1. */
  glassInnerGlow?: number;
  /** Inner-glow falloff distance in logical pixels. */
  glassInnerGlowSize?: number;
  /** Inner-glow ARGB or #RRGGBB/#AARRGGBB color. */
  glassInnerGlowColor?: string | number;
  color?: string | number;
  highlight?: string | number;
  shadow?: string | number;
};

/** Code-drawn connector primitive. Coordinates are local to node bounds. */
export type UiConnectorNode = UiNode & {
  type: "connector";
  connector?:
    | "line"
    | "cable"
    | "bezier"
    | "orthogonal"
    | "node-edge"
    | "spline"
    | "spline-area"
    | "rounded-edge"
    | "rounded-node-edge"
    | "rounded-orthogonal";
  x1?: number;
  y1?: number;
  x2?: number;
  y2?: number;
  cx1?: number;
  cy1?: number;
  cx2?: number;
  cy2?: number;
  /** Source rounded rectangle x coordinate, local to connector node bounds. */
  sourceX?: number;
  /** Source rounded rectangle y coordinate, local to connector node bounds. */
  sourceY?: number;
  /** Source rounded rectangle width. Alias: sourceW. */
  sourceWidth?: number;
  /** Source rounded rectangle width alias. */
  sourceW?: number;
  /** Source rounded rectangle height. Alias: sourceH. */
  sourceHeight?: number;
  /** Source rounded rectangle height alias. */
  sourceH?: number;
  /** Source rounded rectangle radius used to resolve the border anchor. */
  sourceRadius?: number;
  /** Target rounded rectangle x coordinate, local to connector node bounds. */
  targetX?: number;
  /** Target rounded rectangle y coordinate, local to connector node bounds. */
  targetY?: number;
  /** Target rounded rectangle width. Alias: targetW. */
  targetWidth?: number;
  /** Target rounded rectangle width alias. */
  targetW?: number;
  /** Target rounded rectangle height. Alias: targetH. */
  targetHeight?: number;
  /** Target rounded rectangle height alias. */
  targetH?: number;
  /** Target rounded rectangle radius used to resolve the border anchor. */
  targetRadius?: number;
  /** Local x coordinate for orthogonal connector middle column. */
  midX?: number;
  points?: Array<{ x: number; y: number }> | number[];
  /** Local y coordinate used as the bottom edge of a spline area fill. Defaults to node height. */
  baseline?: number;
  fillStartColor?: string | number;
  fillEndColor?: string | number;
  fillBottomStartColor?: string | number;
  fillBottomEndColor?: string | number;
  stroke?: string | number;
  strokeWidth?: number;
  /** Path gradient start/end. Connectors use path progress; rounded anchors are handled before gradient draw. */
  startColor?: string | number;
  endColor?: string | number;
  strokeStartColor?: string | number;
  strokeEndColor?: string | number;
  outerStartColor?: string | number;
  outerEndColor?: string | number;
  innerStartColor?: string | number;
  innerEndColor?: string | number;
  outer?: string | number;
  inner?: string | number;
  segments?: number;
  closed?: boolean;
};

/** Generic vector path/series primitive. Inside ui.vector/ui.plot, coordinates resolve in the shared viewBox. */
export type UiPathNode = UiNode & {
  type: "path";
  /** Explicit local points. Flat [x,y,...] and object point arrays are both accepted. */
  points?: Array<{ x: number; y: number }> | number[];
  /** Numeric series mapped across this node's bounds. Useful for charts/sparklines. */
  values?: Array<number | { x?: number; value?: number; y?: number }>;
  /** Data-space alias for values. Points with x use a proportional x-axis instead of equal slots. */
  data?: Array<number | { x?: number; value?: number; y?: number }>;
  /** Treat explicit points as normalized 0..1 coordinates inside node bounds. This opts out of parent viewBox coordinates. */
  normalized?: boolean;
  /** Force path coordinates back to local node bounds even inside a vector container. */
  coordinateSpace?: "viewBox" | "local" | "bounds";
  curve?: "linear" | "spline" | "smooth";
  closed?: boolean;
  /** Backward-compatible y-domain aliases. Omitted bounds are inferred from observed data. */
  domainMin?: number;
  domainMax?: number;
  /** Explicit data-space domains for irregular line/area charts. */
  xDomainMin?: number;
  xDomainMax?: number;
  yDomainMin?: number;
  yDomainMax?: number;
  /** Virtual x slots. If larger than values.length, the series is right-aligned. */
  historySlots?: number;
  clampValues?: boolean;
  /** Enables area-to-baseline fill. */
  area?: boolean;
  /** Local-pixel baseline override. */
  baseline?: number;
  /** Data-space baseline; defaults to zero and clamps to the visible y-domain when clampValues is enabled. */
  baselineValue?: number;
  fill?: string | number;
  fillStartColor?: string | number;
  fillEndColor?: string | number;
  fillBottomColor?: string | number;
  fillBottomStartColor?: string | number;
  fillBottomEndColor?: string | number;
  stroke?: string | number;
  strokeStartColor?: string | number;
  strokeEndColor?: string | number;
  strokeWidth?: number;
  glow?: string | number;
  glowStartColor?: string | number;
  glowEndColor?: string | number;
  glowWidth?: number;
  strokeLinecap?: "butt" | "round" | "square";
  strokeLinejoin?: "miter" | "round" | "bevel";
};

/**
 * Authoring-side child input. Nested iterables are flattened, booleans/null/undefined are dropped,
 * and string/number children become ordinary text nodes.
 */
export type UiChildInput = UiNode | string | number | readonly UiChildInput[] | Iterable<UiChildInput> | boolean | null | undefined;

/** Fragment token accepted by ui.h/ui.createElement. */
export type UiFragment = Readonly<{ __combatantUiFragment: true }>;
/** Lightweight function component. Components return the same declarative nodes as render(ctx). */
export type UiComponent<P = Record<string, unknown>> = (props: P & { children?: UiNode[] }) => UiChildInput;
export type UiElementType<P = Record<string, unknown>> = UiNodeType | UiComponent<P> | UiFragment;

/** Static style variants; axis order and compound declaration order determine precedence. */
export type UiStyleVariants = Readonly<Record<string, Readonly<Record<string, UiInlineStyle>>>>;
export type UiStyleSelection<V extends UiStyleVariants> = {
  readonly [K in keyof V]?: Extract<keyof V[K], string>;
};
/** Ordered sparse recipe declaration. Missing axes inherit defaults; matching compounds apply in declaration order. */
export type UiStyleRecipeDefinition<V extends UiStyleVariants> = {
  base?: UiInlineStyle;
  variants?: V;
  defaults?: UiStyleSelection<NoInfer<V>>;
  /** Dense own data entries in index order; custom iterators are not consulted. */
  compound?: readonly { when: UiStyleSelection<NoInfer<V>>; style: UiInlineStyle }[];
};
/** Reusable recipe over static layers; selection does not read native node state. */
export type UiStyleRecipe<V extends UiStyleVariants> = {
  /** Returns a fresh flattened style record starting at the recipe base, not an existing node. */
  (selection?: UiStyleSelection<V>, layers?: { theme?: UiInlineStyle; override?: UiInlineStyle }): UiInlineStyle;
  /**
   * Compiles ordered base, theme, selected variants, compounds and override operations.
   * Use on the original node when earlier style fields must be cleared or retained in sequence.
   * The returned modifier is reusable; it compiles the selected layers when called. Nested style values follow the existing style compiler contract.
   * @throws TypeError if selection or individual style layers are invalid. Combined style
   * constraints and component guards may also reject the modifier when it is applied.
   */
  modifier(selection?: UiStyleSelection<V>, layers?: { theme?: UiInlineStyle; override?: UiInlineStyle }): UiModifier;
};

/** Returns a normalized node without changing its native type or identity or mutating the input. */
export type UiModifier = (node: UiNode) => UiNode;
export type UiSemanticOptions<S extends string = string> = {
  key?: string;
  children?: UiChildInput;
  slots?: [S] extends [never] ? never : Partial<Record<S, UiChildInput>>;
  modifiers?: readonly UiModifier[];
};
export type UiSemanticScope<S extends string = string> = {
  readonly key: string;
  readonly localKey: string;
  readonly children: readonly UiNode[];
  readonly slots: Readonly<Partial<Record<S, readonly UiNode[]>>>;
};
export type UiSemanticComponent<P extends object, S extends string = string> =
  (props: P & UiSemanticOptions<S>) => UiNode;
/** Values allowed inside an array returned directly from render; iterables must be lowered with ui.fragment. */
export type UiRenderChild = UiNode | string | number | boolean | null | undefined | readonly UiRenderChild[];
/** Packet root: a node or array of children. The runtime wraps arrays in a transparent ROOT node. */
export type UiRenderOutput = UiNode | readonly UiRenderChild[];

/** Native shorthand properties lowered into node.props by both direct factories and JSX. */
export type UiNodeInputProps = {
  interactive?: boolean;
  disabled?: boolean;
  pointerEvents?: "auto" | "none";
  intrinsicWidth?: number;
  intrinsicHeight?: number;
};
type UiNodeInit<N extends object> = Omit<N, "type" | "children"> & UiNodeInputProps & { children?: UiChildInput };
export type NodeInit = UiNodeInit<UiNode>;
export type TextInit = UiNodeInit<UiTextNode> | string;
export type ImageInit = UiNodeInit<UiImageNode> | string;
export type ShapeInit = UiNodeInit<UiShapeNode>;
/** Vector helpers consume top-level width/height as geometry, not layout constraints. */
export type VectorShapeInit = Omit<ShapeInit, "width" | "height"> & { width?: number; height?: number };
export type VectorInit = UiNodeInit<UiVectorNode>;
export type PlotInit = Omit<VectorInit, "viewBox" | "yAxis" | "coordinateSystem"> & {
  viewBox?: UiViewBox;
  xDomain?: readonly [number, number];
  yDomain?: readonly [number, number];
};
export type PathInit = UiNodeInit<UiPathNode>;
export type ConnectorInit = UiNodeInit<UiConnectorNode>;
export type LineInit = PathInit & { x1?: number; y1?: number; x2?: number; y2?: number };

/** Canonical native kinds and their existing authoring fields. Custom data belongs in props. */
export type UiIntrinsicElements = {
  [K in UiNodeType]: (
    K extends "text" ? Exclude<TextInit, string>
    : K extends "image" | "svg" ? Exclude<ImageInit, string>
    : K extends "shape" ? ShapeInit
    : K extends "vector" ? VectorInit
    : K extends "path" ? PathInit
    : K extends "connector" ? ConnectorInit
    : K extends "item" ? NodeInit & { alpha?: number }
    : NodeInit);
};

type UiCallable = (props: never) => UiChildInput;
/** Function components receive normalized child arrays; authoring accepts raw child input. */
type UiElementProps<P> = P extends object ? {
  [K in keyof P]: K extends "children"
    ? [NonNullable<P[K]>] extends [never] ? P[K]
    : NonNullable<P[K]> extends readonly UiNode[] ? UiChildInput : P[K]
    : P[K];
} : Record<never, never>;
type UiElementChildren<P> = "children" extends keyof P
  ? UiChildInput[] extends P["children"] ? UiChildInput[] : []
  : UiChildInput[];
type UiElementArgsFor<P> = ({} extends P
  ? [init?: P | null, ...children: UiElementChildren<P>]
  : [init: P, ...children: UiElementChildren<P>])
  | ("children" extends keyof P
    ? UiChildInput[] extends P["children"]
      ? [init: {} extends Omit<P, "children"> ? Omit<P, "children"> | null : Omit<P, "children">,
        child: UiChildInput, ...children: UiChildInput[]]
      : never
    : never);
type UiElementArgs<P> = P extends unknown ? UiElementArgsFor<UiElementProps<P>> : never;

/** Host snapshot used by compact HUD stat widgets before Java rendering is replaced. */
export type CompactHudStatProps = {
  [key: string]: unknown;
  id: string;
  visible: boolean;
  rootX: number;
  rootY: number;
  width: number;
  height: number;
  radius: number;
  scale: number;
  backgroundEffect: "None" | "Blur" | "Glass" | string;
  backgroundTheme: boolean;
  blurAlpha: number;
  bgPrimary: string;
  bgSecondary: string;
  stroke: string;
  strokeWidth: number;
  softness: number;
  iconVisible: boolean;
  iconKind: "texture" | "glyph" | string;
  iconId: string;
  iconGlyph: string;
  iconFont: string;
  iconX: number;
  iconY: number;
  iconW: number;
  iconH: number;
  iconFontSize: number;
  iconColor: string;
  dividerVisible: boolean;
  dividerX: number;
  dividerY: number;
  dividerW: number;
  dividerH: number;
  dividerColor: string;
  valueVisible: boolean;
  valueText: string;
  valueFont: string;
  valueFontSize: number;
  valueX: number;
  valueY: number;
  valueW: number;
  valueColor: string;
  unitVisible: boolean;
  unitText: string;
  unitFont: string;
  unitFontSize: number;
  unitX: number;
  unitY: number;
  unitW: number;
  unitColor: string;
  extraVisible: boolean;
  extraText: string;
  extraFont: string;
  extraFontSize: number;
  extraX: number;
  extraY: number;
  extraW: number;
  extraColor: string;
  labelEffect: "NONE" | "MIX" | "FLOW" | "PULSE" | "STRIPE" | string;
  labelEffectSpeed: number;
  effectTime: number;
  digitAnimation: boolean;
  previousValue: string;
  digitProgress: number;
  digitOffset: number;
};

/** Factory available to JS/TS authors; the runtime loads this API from the canonical ui.js resource. */
export interface UiFactory {
  /** Canonical runtime contract; mirrors ui.contract.json. */
  readonly contract: UiAuthoringContract;
  /** Constructs native nodes, normalized fragments or function component results. */
  h<K extends UiNodeType>(type: K, init?: UiIntrinsicElements[NoInfer<K>] | null, ...children: UiChildInput[]): UiNode;
  h(type: UiFragment, init?: { children?: UiChildInput } | null, ...children: UiChildInput[]): UiNode[];
  h<C extends UiCallable>(type: C, ...args: UiElementArgs<Parameters<NoInfer<C>>[0]>): ReturnType<C>;
  createElement<K extends UiNodeType>(type: K, init?: UiIntrinsicElements[NoInfer<K>] | null, ...children: UiChildInput[]): UiNode;
  createElement(type: UiFragment, init?: { children?: UiChildInput } | null, ...children: UiChildInput[]): UiNode[];
  createElement<C extends UiCallable>(type: C, ...args: UiElementArgs<Parameters<NoInfer<C>>[0]>): ReturnType<C>;
  /**
   * Defines a single-root authoring component lowered to existing native node kinds.
   * Declare default-valued inputs optional in P. Default objects are shared values.
   */
  component<P extends object, S extends string = string>(
    id: string, defaults: Partial<P>,
    render: (props: Readonly<P & UiSemanticOptions<S>>, scope: UiSemanticScope<S>) => UiNode
  ): UiSemanticComponent<P, S>;
  /** Fragment token for ui.h/ui.createElement. */
  readonly Fragment: UiFragment;
  /** Flattens children and returns a fragment array. */
  fragment(...children: UiChildInput[]): UiNode[];
  /** Returns child when condition is truthy, otherwise null. */
  when(condition: unknown, child: UiChildInput): UiChildInput;
  node<K extends UiNodeType>(type: K, init?: UiIntrinsicElements[NoInfer<K>], ...children: UiChildInput[]): UiNode;
  root(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  panel(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  row(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  column(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  stack(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  vector(init?: VectorInit, ...children: UiChildInput[]): UiVectorNode;
  plot(init?: PlotInit, ...children: UiChildInput[]): UiVectorNode;
  /** Text can be authored as ui.text("hello") or ui.text({ style: ... }, "hello"). */
  text(init?: TextInit | number, ...children: Array<string | number | boolean | null | undefined>): UiTextNode;
  image(init: ImageInit): UiImageNode;
  svg(init: ImageInit): UiImageNode;
  shape(init?: ShapeInit): UiShapeNode;
  box(init?: ShapeInit): UiShapeNode;
  /** ViewBox/data-space rectangle. x/y/width/height are geometry, never layout; use style.left/top for layout. */
  rect(init?: VectorShapeInit): UiShapeNode;
  circle(init?: ShapeInit): UiShapeNode;
  /** Chart/scatter point. x/y are viewBox coordinates inside ui.vector/ui.plot; radius is a logical UI size. */
  point(init?: ShapeInit & { x?: number; y?: number; r?: number; radius?: number }): UiShapeNode;
  /** ViewBox/data-space rectangle helper for bars and ranges. */
  bar(init?: VectorShapeInit & { x?: number; y?: number; w?: number; h?: number }): UiShapeNode;
  /** ViewBox/data-space rounded rectangle. x/y/width/height are geometry, never layout. */
  rounded(init?: VectorShapeInit & { radius?: number; r?: number }): UiShapeNode;
  chamfered(init?: ShapeInit & { cut?: number; chamfer?: number }): UiShapeNode;
  squircle(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; profile?: "soft" | "standard" | "tight"; power?: number; exponent?: number }): UiShapeNode;
  /** Absolute-layout rounded surface helper. x/y/w/h are logical UI layout coordinates; prefer style for new reusable components. */
  roundedRect(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedGradient(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedGradientQuad(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedStrokeGradient(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedSoftShadow(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedShadow(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  roundedGlow(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  radialGlow(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number }): UiShapeNode;
  circleSoftShadow(init?: ShapeInit & { x?: number; y?: number; size?: number; radius?: number }): UiShapeNode;
  blurSurface(init?: ShapeInit & { x?: number; y?: number; w?: number; h?: number; radius?: number; r?: number; alpha?: number; brightness?: number }): UiShapeNode;
  clip(init?: NodeInit & { x?: number; y?: number; w?: number; h?: number }): UiNode;
  clippedText(init?: NodeInit & { text?: string; x?: number; y?: number; w?: number; h?: number; textClass?: string; color?: string | number; measuredWidth?: number; fadeWidth?: number; scrollTime?: number; scrollDelay?: number; scrollSpeed?: number; fade?: boolean; centerWhenFits?: boolean }): UiNode;
  num(value: unknown, fallback?: number): number;
  str(value: unknown, fallback?: string): string;
  bool(value: unknown, fallback?: boolean): boolean;
  clamp(value: unknown, min?: number, max?: number): number;
  fmt(value: number, digits?: number, fallback?: string): string;
  cls(...parts: Array<string | false | null | undefined>): string;
  style(...parts: Array<UiInlineStyle | false | null | undefined>): UiInlineStyle;
  /** Static sparse layers: base, explicit theme, selected variants, compounds, override. */
  styleRecipe<const V extends UiStyleVariants = {}>(definition: UiStyleRecipeDefinition<V>): UiStyleRecipe<V>;
  /** Compiles a sparse root-style overlay. Does not create a layout/paint wrapper. */
  styleModifier(style: UiInlineStyle): UiModifier;
  /** Applies root-preserving modifiers in order to any normalized node. */
  modify(node: UiNode, ...modifiers: UiModifier[]): UiNode;
  children(...parts: UiChildInput[]): UiNode[];
  absolute(x?: number, y?: number, w?: number, h?: number, extra?: UiInlineStyle): UiInlineStyle;
  /** Absolute inset helper using canonical left/top/right/bottom style names. */
  inset(init?: { left?: number; top?: number; right?: number; bottom?: number; width?: number; height?: number } & UiInlineStyle): UiInlineStyle;
  /** @deprecated Utility-class positioning is legacy-only. Prefer style: ui.absolute(...). */
  abs(x?: number, y?: number, w?: number, h?: number, extra?: string): string;
  /** @deprecated ctx.props is deep-converted to plain JS objects; use ordinary property access. */
  prop<T = unknown>(value: unknown, key: string, fallback?: T): T | unknown;
  /** @deprecated ctx.props collections are deep-converted to plain JS arrays. */
  arr<T = unknown>(value: unknown): T[];
  color: {
    /** Reads a string color from a plain object or host map-like value. */
    get(value: unknown, key: string, fallback?: string): string;
    alpha(hex: string, alpha?: number, fallback?: string): string;
    opacity(hex: string, fallback?: number): number;
  };
  connector(init?: ConnectorInit): UiConnectorNode;
  path(init?: PathInit): UiPathNode;
  line(init?: LineInit): UiPathNode;
  polyline(init?: PathInit): UiPathNode;
  spline(init?: PathInit): UiPathNode;
  area(init?: PathInit): UiPathNode;
  item(init?: NodeInit & { /** Multiplies item alpha for this node. */ alpha?: number }): UiNode;
  button(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  scroll(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  spacer(init?: NodeInit): UiNode;
  inputText(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  checkbox(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  slider(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  divider(init?: NodeInit): UiNode;
  canvas(init?: NodeInit, ...children: UiChildInput[]): UiNode;
  corner: {
    square(): UiCornerSpec;
    rounded(radius?: number, radiusY?: number): UiCornerSpec;
    chamfered(cut?: number, cutY?: number): UiCornerSpec;
    concave(radius?: number): UiCornerSpec;
    all(corner: UiCornerSpec): UiCornerMap;
    mixed(tl: UiCornerSpec, tr?: UiCornerSpec, br?: UiCornerSpec, bl?: UiCornerSpec): UiCornerMap;
  };
  edge: {
    straight(): UiEdgeSpec;
    notch(width?: number, depth?: number, offset?: number | "center"): UiEdgeSpec;
    inset(depth?: number): UiEdgeSpec;
  };
}

export declare const ui: UiFactory;

/** JSX types for the compiler's ui.h / ui.Fragment factory, scoped to this module. */
export declare namespace ui {
  namespace JSX {
    /** Use ui.h with a native kind for a statically single-node result. */
    type Element = UiChildInput;
    type ElementType = UiNodeType | UiCallable;
    type IntrinsicElements = UiIntrinsicElements;
    interface ElementChildrenAttribute { children: unknown }
    type LibraryManagedAttributes<C, P> = UiElementProps<P>;
  }
}

/** An exact host i64: safe integer values decode to number, larger values to bigint. */
export type UiInt64 = number | bigint;
/** Plain values the host can expose in a render snapshot; not live native objects. */
export type UiSnapshotValue = null | undefined | boolean | number | bigint | string
  | readonly UiSnapshotValue[] | { readonly [key: string]: UiSnapshotValue };
/** A readonly view of authored snapshot fields, retaining tuple/union/optional information. */
export type UiSnapshot<T> = T extends (...args: never[]) => unknown ? never
  : T extends object ? { readonly [K in keyof T]: UiSnapshot<T[K]> } : T;

/** Synchronous script render function. Use ui.fragment to lower non-array iterables. */
export type UiRenderFunction<P extends object = Record<string, unknown>> =
  (ctx: UiRenderContext<P>) => UiRenderOutput;

/** Named render or default-object render entry. No JavaScript lifecycle hook is invoked by this binder. */
export type UiComponentModule<P extends object = Record<string, unknown>> = {
  /** Optional metadata for tooling. */
  meta?: Record<string, unknown>;
  render: UiRenderFunction<P>;
};

/** @internal Shared validation for sparse native flex factors. */
export declare function normalizeFlexFactor(key: string, value: number | null | undefined): number | null | undefined;
/** @internal Shared flex-basis normalization for node and layout authoring. */
export declare function normalizeFlexBasis(value: UiInlineStyle["flexBasis"]): UiInlineStyle["flexBasis"];
/** @internal Shared validation for sparse size, bounds and ratio authoring. */
export declare function normalizeLayoutExtent(
  key: "width" | "height" | "minWidth" | "minHeight" | "maxWidth" | "maxHeight" | "aspectRatio",
  value: number | string | null | undefined
): number | string | null | undefined;
/** @internal Canonical scalar Grid wire field normalization shared with layout helpers. */
export declare function normalizeGridValue(
  key: "gridTemplateColumns" | "gridTemplateRows" | "gridRow" | "gridColumn" | "rowSpan" | "columnSpan",
  value: number | string | null | undefined
): number | string | null | undefined;
/** @internal Attaches a library-owned authoring invariant to a normalized root, not a native capability. */
export declare function guardComponentRoot<N extends UiNode, E>(
  node: N, validate: (node: N, expected: E) => void, expected: E,
  validateStyle?: (node: N, expected: E) => void
): N;
/** @internal Adds an invariant to a returned kit root without discarding its existing guard. */
export declare function extendComponentRootGuard<N extends UiNode, E>(
  node: N, validate: (node: N, expected: E) => void, expected: E
): N;
/** @internal Exact authored base key for a component with a direct native root. */
export declare function componentBaseKey<P extends object, S extends string>(
  component: UiSemanticComponent<P, S>, localKey?: string
): string;
/** @internal Tests a returned root's retained semantic chain, not descendants or key text. */
export declare function hasNestedComponentType(node: UiNode, outerKey: string, type: string): boolean;
