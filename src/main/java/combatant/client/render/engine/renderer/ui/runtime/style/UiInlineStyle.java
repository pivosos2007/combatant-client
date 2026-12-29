/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.render.UiBlendSpec;
import combatant.client.render.engine.text.FontInfo;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sparse inline-style declaration used by script-authored UI nodes.
 *
 * <p>This is not another resolved style object. Only keys that were explicitly
 * authored are stored, so an inline declaration can be layered over utility classes without
 * resetting unrelated class-derived values to {@link UiStyle} defaults.</p>
 */
// TODO: Support sparse modifier composition and overrides consistently for native and scripted components.
public final class UiInlineStyle {
    public static final UiInlineStyle EMPTY = new UiInlineStyle(Map.of());

    private static final Set<String> KNOWN_KEYS = UiAuthoringContract.normalizedStyleKeys();

    private final Map<String, Object> values;
    private final UiFlexBasis flexBasis;
    private final UiInlineDimensions dimensions;
    private final UiGridInline grid;

    public UiInlineStyle(Map<String, ?> source) {
        if (source == null || source.isEmpty()) {
            this.values = Map.of();
            this.flexBasis = null;
            this.dimensions = null;
            this.grid = null;
            return;
        }
        LinkedHashMap<String, Object> normalized = new LinkedHashMap<>(source.size());
        for (Map.Entry<String, ?> entry : source.entrySet()) {
            if (entry.getKey() == null) continue;
            Object value = entry.getValue();
            if (value instanceof String text && !UiAuthoringContract.acceptsStyleValue(entry.getKey(), text)) {
                invalid(
                        "UI inline style '" + entry.getKey() + "' has unknown value '" + text
                                + "'. Expected one of " + UiAuthoringContract.acceptedStyleValues(entry.getKey()) + "."
                );
            }
            normalized.put(normalizeKey(entry.getKey()), value);
        }
        this.values = normalized.isEmpty() ? Map.of() : Collections.unmodifiableMap(normalized);
        validateKnownKeys();
        this.flexBasis = UiFlexBasis.parseInline(values.get("flexbasis"));
        this.dimensions = UiInlineDimensions.parse(values);
        this.grid = UiGridInline.parse(values);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    public Map<String, Object> values() {
        return values;
    }

    /** Applies this sparse declaration over an already resolved base style. */
    public UiStyle apply(UiStyle base) {
        if (values.isEmpty()) return base != null ? base : UiStyle.DEFAULT;
        UiStyle resolvedBase = base != null ? base : UiStyle.DEFAULT;
        UiStyle.Builder builder = UiStyle.builder(resolvedBase);

        if (dimensions != null) builder.inlineDimensions(dimensions);

        Float padding = number("padding");
        if (padding != null) builder.padding(padding);
        applyAxisInsets(builder, true, true);

        Float margin = number("margin");
        if (margin != null) builder.margin(margin);
        applyAxisInsets(builder, false, true);

        applyNumber(builder::gap, "gap");
        applyNumber(builder::lineGap, "linegap");
        Float grow = firstNumber("flexgrow", "grow");
        if (grow != null) builder.grow(grow);
        Float shrink = firstNumber("flexshrink", "shrink");
        if (shrink != null) builder.shrink(shrink);
        if (flexBasis != null) builder.flexBasis(flexBasis);
        if (grid != null) grid.apply(builder, resolvedBase);

        String display = text("display");
        if (display != null) {
            UiDisplay parsed = UiDisplay.parse(display, null);
            if (parsed != null) builder.display(parsed);
            else invalid("UI inline style 'display' currently supports flex or block, got '" + display + "'.");
        }
        String flexDirection = text("flexdirection");
        if (flexDirection != null) {
            UiFlexDirection parsed = UiFlexDirection.parse(flexDirection, null);
            if (parsed != null) builder.flexDirection(parsed);
            else invalid("UI inline style 'flexDirection' has unknown value '" + flexDirection + "'.");
        }
        String flexWrap = text("flexwrap");
        if (flexWrap != null) {
            UiFlexWrap parsed = UiFlexWrap.parse(flexWrap, null);
            if (parsed != null) builder.flexWrap(parsed);
            else invalid("UI inline style 'flexWrap' has unknown value '" + flexWrap + "'.");
        }

        String position = text("position");
        if (position != null) {
            switch (position.trim().toLowerCase(Locale.ROOT)) {
                case "absolute" -> builder.absolute(true);
                case "relative", "static", "flow" -> builder.absolute(false);
                default -> invalid("UI inline style 'position' must be absolute or relative, got '" + position + "'.");
            }
        }
        Boolean absolute = bool("absolute");
        if (absolute != null) builder.absolute(absolute);
        Float left = firstNumber("left", "x");
        Float top = firstNumber("top", "y");
        Float right = number("right");
        Float bottom = number("bottom");
        if (left != null) builder.offsetX(left);
        if (top != null) builder.offsetY(top);
        if (right != null) builder.offsetRight(right);
        if (bottom != null) builder.offsetBottom(bottom);

        String align = firstText("alignitems", "align");
        if (align != null) {
            UiAlign parsed = UiAlign.parse(align, null);
            if (parsed != null) builder.align(parsed);
            else invalid("UI inline style 'alignItems' has unknown value '" + align + "'.");
        }
        String alignSelf = text("alignself");
        if (alignSelf != null) {
            UiAlign parsed = UiAlign.parse(alignSelf, null);
            if (parsed != null) builder.alignSelf(parsed);
            else invalid("UI inline style 'alignSelf' has unknown value '" + alignSelf + "'.");
        }
        String justify = firstText("justifycontent", "justify");
        if (justify != null) {
            UiJustify parsed = UiJustify.parse(justify, null);
            if (parsed != null) builder.justify(parsed);
            else invalid("UI inline style 'justifyContent' has unknown value '" + justify + "'.");
        }
        String alignContent = text("aligncontent");
        if (alignContent != null) {
            UiAlignContent parsed = UiAlignContent.parse(alignContent, null);
            if (parsed != null) builder.alignContent(parsed);
            else invalid("UI inline style 'alignContent' has unknown value '" + alignContent + "'.");
        }
        String overflow = text("overflow");
        if (overflow != null) {
            UiOverflow parsed = UiOverflow.parse(overflow, null);
            if (parsed != null) builder.overflow(parsed);
            else invalid("UI inline style 'overflow' has unknown value '" + overflow + "'.");
        }

        Float radius = firstNumber("borderradius", "radius");
        if (radius != null) builder.radius(radius);
        Integer background = firstColor("backgroundcolor", "background");
        if (background != null) builder.backgroundColor(background);
        Integer strokeColor = firstColor("bordercolor", "strokecolor");
        if (strokeColor != null) builder.strokeColor(strokeColor);
        Float strokeWidth = firstNumber("borderwidth", "strokewidth");
        if (strokeWidth != null) builder.strokeWidth(strokeWidth);

        applyShadow(builder, resolvedBase);

        Boolean blur = bool("blur");
        if (blur != null) builder.blur(blur);
        Float blurQuality = number("blurquality");
        Float blurBrightness = number("blurbrightness");
        Float blurAlpha = number("bluralpha");
        if (blurQuality != null || blurBrightness != null || blurAlpha != null) {
            builder.blur(
                    blurQuality != null ? blurQuality : resolvedBase.blurQuality(),
                    blurBrightness != null ? blurBrightness : resolvedBase.blurBrightness(),
                    blurAlpha != null ? blurAlpha : resolvedBase.blurAlpha()
            );
        }
        Boolean liquidGlass = bool("liquidglass");
        if (liquidGlass != null) builder.liquidGlass(liquidGlass);
        Boolean clip = bool("clip");
        if (clip != null) builder.clip(clip);
        Boolean marquee = bool("marquee");
        if (marquee != null) builder.marquee(marquee);

        Integer textColor = firstColor("color", "textcolor");
        if (textColor != null) builder.textColor(textColor);
        applyFont(builder, resolvedBase);
        // Explicit fontSize takes precedence over multiplicative textScale.
        Float textScale = firstNumber("fontscale", "textscale");
        if (textScale != null) builder.textScale(textScale);
        Float fontSize = number("fontsize");
        if (fontSize != null) builder.fontSize(fontSize);
        Float lineHeight = number("lineheight");
        if (lineHeight != null) builder.lineHeight(lineHeight);
        Boolean textShadow = bool("textshadow");
        if (textShadow != null) builder.textShadow(textShadow);
        String textEffect = text("texteffect");
        Integer textEffectSpeed = integer("texteffectspeed");
        if (textEffect != null || textEffectSpeed != null) {
            builder.textEffect(
                    textEffect != null ? textEffect : resolvedBase.textEffect(),
                    textEffectSpeed != null ? textEffectSpeed : resolvedBase.textEffectSpeed()
            );
        }
        String textBackend = text("textbackend");
        if (textBackend != null) builder.textBackend(textBackend);
        Float maxTextWidth = number("maxtextwidth");
        if (maxTextWidth != null) builder.maxTextWidth(maxTextWidth);
        Boolean ellipsis = bool("ellipsis");
        if (ellipsis != null) builder.ellipsis(ellipsis);
        String whiteSpace = text("whitespace");
        if (whiteSpace != null) {
            String normalized = whiteSpace.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("nowrap") || normalized.equals("normal") || normalized.equals("pre-wrap")) {
                builder.whiteSpace(normalized);
            } else {
                invalid("UI inline style 'whiteSpace' must be nowrap, normal, or pre-wrap; got '" + whiteSpace + "'.");
            }
        }
        String overflowWrap = text("overflowwrap");
        if (overflowWrap != null) {
            String normalized = overflowWrap.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("normal") || normalized.equals("break-word") || normalized.equals("anywhere")) {
                builder.overflowWrap(normalized);
            } else {
                invalid("UI inline style 'overflowWrap' must be normal, break-word, or anywhere; got '" + overflowWrap + "'.");
            }
        }
        Integer maxLines = integer("maxlines");
        if (maxLines != null) builder.maxLines(maxLines);
        String textOverflow = text("textoverflow");
        if (textOverflow != null) {
            String normalized = textOverflow.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("clip") || normalized.equals("ellipsis")) {
                builder.textOverflow(normalized);
            } else {
                invalid("UI inline style 'textOverflow' must be clip or ellipsis; got '" + textOverflow + "'.");
            }
        }
        String textAlign = text("textalign");
        if (textAlign != null) builder.textAlign(textAlign);
        String cursor = text("cursor");
        if (cursor != null) builder.cursor(cursor);
        String blend = text("blend");
        if (blend != null) builder.blend(UiBlendSpec.parse(blend));
        Float opacity = number("opacity");
        if (opacity != null) builder.opacity(opacity);

        Boolean layerValue = bool("layer");
        if (layerValue != null) builder.layer(layerValue);
        boolean layer = layerValue != null ? layerValue : resolvedBase.layer();
        Float zIndexValue = number("zindex");
        if (zIndexValue != null) {
            float rounded = Math.round(zIndexValue);
            if (!Float.isFinite(zIndexValue) || zIndexValue != rounded
                    || rounded < UiStyle.MIN_Z_INDEX || rounded > UiStyle.MAX_Z_INDEX) {
                invalid("UI inline style 'zIndex' must be an integer in ["
                        + UiStyle.MIN_Z_INDEX + ", " + UiStyle.MAX_Z_INDEX + "].");
            } else if (rounded != 0 && !layer) {
                invalid("UI inline style 'zIndex' requires layer: true.");
            } else {
                builder.zIndex((int) rounded);
            }
        }
        String layerClip = text("layerclip");
        if (layerClip != null) {
            UiLayerClip parsed = UiLayerClip.parse(layerClip);
            if (parsed == null) {
                invalid("UI inline style 'layerClip' must be none, bounds, or rounded; got '" + layerClip + "'.");
            } else if (parsed != UiLayerClip.NONE && !layer) {
                invalid("UI inline style 'layerClip' requires layer: true.");
            } else {
                builder.layerClip(parsed);
            }
        }
        applyNumber(builder::translateX, "translatex");
        applyNumber(builder::translateY, "translatey");
        Float scale = number("scale");
        if (scale != null) {
            if (!(scale > 0.0f)) invalid("UI inline style 'scale' must be positive finite.");
            else builder.scale(scale);
        }
        UiTransformOrigin originX = origin("transformoriginx", true);
        if (originX != null) builder.transformOriginX(originX);
        UiTransformOrigin originY = origin("transformoriginy", false);
        if (originY != null) builder.transformOriginY(originY);

        return builder.build();
    }

    /** Resolves an authored origin token; invalid values fall back to null after validation. */
    private UiTransformOrigin origin(String key, boolean horizontal) {
        if (!values.containsKey(key)) return null;
        Object raw = values.get(key);
        if (raw == null) return null;
        if (raw instanceof Number number) {
            float value = number.floatValue();
            if (Float.isFinite(value)) return new UiTransformOrigin(value, false);
            invalid("UI inline style '" + key + "' must be finite.");
            return null;
        }
        if (raw instanceof String text) {
            String normalized = text.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("center")) return UiTransformOrigin.CENTER;
            if (horizontal && normalized.equals("left")) return new UiTransformOrigin(0.0f, true);
            if (horizontal && normalized.equals("right")) return new UiTransformOrigin(1.0f, true);
            if (!horizontal && normalized.equals("top")) return new UiTransformOrigin(0.0f, true);
            if (!horizontal && normalized.equals("bottom")) return new UiTransformOrigin(1.0f, true);
            try {
                if (normalized.endsWith("%")) {
                    float percent = Float.parseFloat(normalized.substring(0, normalized.length() - 1));
                    if (Float.isFinite(percent)) return new UiTransformOrigin(percent / 100.0f, true);
                } else {
                    float value = Float.parseFloat(normalized);
                    if (Float.isFinite(value)) return new UiTransformOrigin(value, false);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        invalid("UI inline style '" + key + "' must be a finite length, percentage, or "
                + (horizontal ? "left/center/right" : "top/center/bottom") + ".");
        return null;
    }

    private void applyAxisInsets(UiStyle.Builder builder, boolean padding, boolean includeSides) {
        Float horizontal = firstNumber(padding ? "paddingx" : "marginx", padding ? "paddinghorizontal" : "marginhorizontal");
        Float vertical = firstNumber(padding ? "paddingy" : "marginy", padding ? "paddingvertical" : "marginvertical");
        if (padding) {
            if (horizontal != null) {
                builder.paddingLeft(horizontal);
                builder.paddingRight(horizontal);
            }
            if (vertical != null) {
                builder.paddingTop(vertical);
                builder.paddingBottom(vertical);
            }
            if (includeSides) {
                applyNumber(builder::paddingLeft, "paddingleft");
                applyNumber(builder::paddingTop, "paddingtop");
                applyNumber(builder::paddingRight, "paddingright");
                applyNumber(builder::paddingBottom, "paddingbottom");
            }
        } else {
            if (horizontal != null) {
                builder.marginLeft(horizontal);
                builder.marginRight(horizontal);
            }
            if (vertical != null) {
                builder.marginTop(vertical);
                builder.marginBottom(vertical);
            }
            if (includeSides) {
                applyNumber(builder::marginLeft, "marginleft");
                applyNumber(builder::marginTop, "margintop");
                applyNumber(builder::marginRight, "marginright");
                applyNumber(builder::marginBottom, "marginbottom");
            }
        }
    }

    private void applyShadow(UiStyle.Builder builder, UiStyle base) {
        Object raw = first("boxshadow", "shadow");
        if (raw instanceof Boolean enabled && !enabled) {
            builder.clearShadow();
            return;
        }

        Integer color = base.shadowColor();
        float blur = base.shadowBlur();
        float innerAlpha = base.shadowInnerAlpha();
        boolean touched = false;

        if (raw instanceof Map<?, ?> map) {
            Object rawColor = map.get("color");
            if (rawColor != null) {
                color = color(rawColor, color != null ? color : 0x66000000, "boxShadow.color");
                touched = true;
            }
            Object rawBlur = map.get("blur");
            if (rawBlur != null) {
                Float parsed = numeric(rawBlur, null, "boxShadow.blur");
                if (parsed != null) {
                    blur = parsed;
                    touched = true;
                }
            }
            Object rawInnerAlpha = map.get("innerAlpha");
            if (rawInnerAlpha != null) {
                Float parsed = numeric(rawInnerAlpha, null, "boxShadow.innerAlpha");
                if (parsed != null) {
                    innerAlpha = parsed;
                    touched = true;
                }
            }
        } else if (raw != null && !(raw instanceof Boolean)) {
            invalid("UI inline style 'boxShadow' must be an object or false.");
        }

        Integer directColor = color("shadowcolor");
        if (directColor != null) {
            color = directColor;
            touched = true;
        }
        Float directBlur = number("shadowblur");
        if (directBlur != null) {
            blur = directBlur;
            touched = true;
        }
        Float directInnerAlpha = number("shadowinneralpha");
        if (directInnerAlpha != null) {
            innerAlpha = directInnerAlpha;
            touched = true;
        }
        if (touched) {
            builder.shadow(color != null ? color : 0x66000000, blur, innerAlpha);
        }
    }

    private void applyFont(UiStyle.Builder builder, UiStyle base) {
        String family = text("fontfamily");
        Object weightRaw = values.get("fontweight");
        String styleRaw = text("fontstyle");
        String roleRaw = text("fontrole");
        if (family == null && weightRaw == null && styleRaw == null && roleRaw == null) return;

        TextRole role = roleRaw != null ? TextRole.parse(roleRaw) : base.fontRole();
        if (roleRaw != null && role == null) invalid("Unknown UI inline style 'fontRole': " + roleRaw);
        if (role != null) builder.fontRole(role);
        FontInfo inherited = base.font();
        if (role != null && inherited.family() == null) inherited = role.defaultFont();
        int weight = inherited.weight();
        FontInfo.Style style = inherited.style();
        if (weightRaw != null) {
            int parsed = weightRaw instanceof Number number && Double.isFinite(number.doubleValue())
                    && number.doubleValue() == number.intValue() ? number.intValue()
                    : weightRaw instanceof String text ? FontInfo.parseWeight(text) : -1;
            if (parsed < 1 || parsed > 1000) {
                invalid("UI inline style 'fontWeight' must be a weight from 1 to 1000 or a recognized name.");
            } else {
                weight = parsed;
            }
        }
        if (styleRaw != null) {
            switch (styleRaw.trim().toLowerCase(Locale.ROOT)) {
                case "normal" -> style = FontInfo.Style.NORMAL;
                case "italic" -> style = FontInfo.Style.ITALIC;
                case "oblique" -> style = FontInfo.Style.OBLIQUE;
                default -> invalid("Unknown UI inline style 'fontStyle': " + styleRaw);
            }
        }
        builder.font(new FontInfo(family != null ? family : inherited.family(), weight, style, inherited.width()));
    }

    private void validateKnownKeys() {
        if (!UiRuntimeValidation.enabled()) return;
        for (String key : values.keySet()) {
            if (!KNOWN_KEYS.contains(key)) {
                throw UiRuntimeValidation.invalid("Unknown UI inline style property '" + key + "'.");
            }
        }
    }

    private Object first(String... keys) {
        for (String key : keys) {
            if (values.containsKey(key)) return values.get(key);
        }
        return null;
    }

    private Float firstNumber(String... keys) {
        for (String key : keys) {
            if (!values.containsKey(key)) continue;
            Object raw = values.get(key);
            return raw == null ? null : numeric(raw, null, key);
        }
        return null;
    }

    private String firstText(String... keys) {
        for (String key : keys) {
            if (!values.containsKey(key)) continue;
            Object raw = values.get(key);
            if (raw == null) return null;
            if (raw instanceof String value) return value;
            invalid("UI inline style '" + key + "' must be string.");
            return null;
        }
        return null;
    }

    private Integer firstColor(String... keys) {
        for (String key : keys) {
            if (!values.containsKey(key)) continue;
            Object raw = values.get(key);
            return raw == null ? null : color(raw, 0x00000000, key);
        }
        return null;
    }

    private Float number(String key) {
        Object raw = values.get(key);
        if (raw == null) return null;
        return numeric(raw, null, key);
    }

    private Integer integer(String key) {
        Float value = number(key);
        return value != null ? Math.round(value) : null;
    }

    private Boolean bool(String key) {
        Object raw = values.get(key);
        if (raw == null) return null;
        if (raw instanceof Boolean value) return value;
        invalid("UI inline style '" + key + "' must be boolean.");
        return null;
    }

    private String text(String key) {
        Object raw = values.get(key);
        if (raw == null) return null;
        if (raw instanceof String value) return value;
        invalid("UI inline style '" + key + "' must be string.");
        return null;
    }

    private Integer color(String key) {
        Object raw = values.get(key);
        if (raw == null) return null;
        return color(raw, 0x00000000, key);
    }

    private static Float numeric(Object raw, Float fallback, String key) {
        if (raw instanceof Number value) {
            float converted = value.floatValue();
            if (Float.isFinite(converted)) return converted;
            invalid("UI inline style '" + key + "' must be finite numeric.");
            return fallback;
        }
        if (raw instanceof String value) {
            try {
                float parsed = Float.parseFloat(value);
                if (Float.isFinite(parsed)) return parsed;
            } catch (NumberFormatException ignored) {
            }
        }
        invalid("UI inline style '" + key + "' must be finite numeric.");
        return fallback;
    }

    private static int color(Object raw, int fallback, String key) {
        if (raw instanceof Number value) return value.intValue();
        if (raw instanceof String value) {
            String text = value.trim();
            if (text.equalsIgnoreCase("transparent")) return 0x00000000;
            String name = text;
            float alpha = -1.0f;
            int slash = text.indexOf('/');
            if (slash >= 0) {
                name = text.substring(0, slash);
                try {
                    alpha = Float.parseFloat(text.substring(slash + 1)) / 100.0f;
                } catch (NumberFormatException ignored) {
                    invalid("UI inline style '" + key + "' has invalid color alpha '" + text + "'.");
                }
            }
            int color = name.startsWith("#")
                    ? UiColor.parse(name, fallback)
                    : UiThemeRegistry.current().color(name, fallback);
            return alpha >= 0.0f ? UiColor.multiplyAlpha(color, alpha) : color;
        }
        invalid("UI inline style '" + key + "' must be a color string or integer.");
        return fallback;
    }

    private void applyNumber(FloatConsumer consumer, String key) {
        Float value = number(key);
        if (value != null) consumer.accept(value);
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, String> NORMALIZED_KEYS =
            new java.util.concurrent.ConcurrentHashMap<>(256);

    private static String normalizeKey(String raw) {
        return NORMALIZED_KEYS.computeIfAbsent(raw, UiInlineStyle::computeNormalizedKey);
    }

    private static String computeNormalizedKey(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '-' || c == '_' || Character.isWhitespace(c)) continue;
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return out.toString();
    }

    private static void invalid(String message) {
        if (UiRuntimeValidation.enabled()) throw UiRuntimeValidation.invalid(message);
    }

    @FunctionalInterface
    private interface FloatConsumer {
        void accept(float value);
    }
}
