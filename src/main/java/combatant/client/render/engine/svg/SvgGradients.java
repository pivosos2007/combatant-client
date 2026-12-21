/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.jetbrains.annotations.Nullable;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.Paint;
import java.awt.PaintContext;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.ColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Local SVG gradient definitions and their detached paint bindings. Stops use the common
 * UI gradient model; native bindings use existing paint domains. Unrepresentable affine
 * radial, focal radial and reflected gradients use the same stops in the CPU fallback.
 * No external resource lookup or GPU ownership is introduced here.
 */
final class SvgGradients {
    private static final int MAX_DEFINITIONS = 128;
    private static final int MAX_STOPS = 64;
    private static final int MAX_REFERENCE_DEPTH = 16;
    private static final Pattern TRANSFORM = Pattern.compile("\\G[\\s,]*(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^()]*)\\)");
    private static final Pattern TRANSFORM_NUMBER = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");
    private static final List<String> ATTRIBUTES = List.of("gradientUnits", "gradientTransform", "spreadMethod",
            "x1", "y1", "x2", "y2", "cx", "cy", "r", "fx", "fy", "fr", "color-interpolation");
    private SvgGradients() {}

    /**
     * Resolves same-document references once while parsing. Missing, cyclic, oversized or
     * unsupported declarations are absent from the returned map; size-dependent coordinate
     * validation happens at binding. The caller applies the paint server's explicit fallback
     * if present. Element/DOM references do not escape.
     */
    static Map<String, Definition> parse(Element root) {
        var elements = new HashMap<String, Element>();
        var ambiguous = new HashSet<String>();
        var nodes = root.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element e) || !gradientTag(e)) continue;
            String id = e.getAttribute("id").trim();
            if (id.isEmpty()) continue;
            if (elements.containsKey(id)) ambiguous.add(id);
            if (elements.size() >= MAX_DEFINITIONS && !elements.containsKey(id)) continue;
            elements.putIfAbsent(id, e);
        }
        ambiguous.forEach(elements::remove);
        var inheritedColors = inheritedColors(root);
        var resolved = new HashMap<String, Definition>();
        for (String id : elements.keySet()) {
            try {
                Raw raw = inherit(id, elements, new HashSet<>(), inheritedColors);
                resolved.put(id, definition(raw));
            } catch (IllegalArgumentException ignored) {
                // Invalid definitions cannot silently become solid gradients.
            }
        }
        return Map.copyOf(resolved);
    }

    /** CSS color is inherited, so currentColor on a stop observes document ancestors as well as the gradient. */
    private static Map<Element, String> inheritedColors(Element root) {
        var colors = new IdentityHashMap<Element, String>();
        var stack = new ArrayDeque<Element>();
        colors.put(root, resolveDeclaredColor(root, "black"));
        stack.push(root);
        while (!stack.isEmpty()) {
            Element parent = stack.pop();
            String inherited = colors.get(parent);
            for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (!(child instanceof Element element)) continue;
                colors.put(element, resolveDeclaredColor(element, inherited));
                stack.push(element);
            }
        }
        return colors;
    }

    private static String resolveDeclaredColor(Element element, String inherited) {
        String declared = declaredStyleValue(element, "color");
        if (declared == null) return inherited;
        return SvgStyleUtil.parsePaint(declared, 0xFF000000) == null ? inherited : declared;
    }

    private static boolean gradientTag(Element element) {
        return "linearGradient".equals(element.getTagName()) || "radialGradient".equals(element.getTagName());
    }

    private record Stop(float offset, int color) {}
    private record Raw(boolean radial, Map<String, String> attributes, List<Stop> stops) {}

    private static Raw inherit(String id, Map<String, Element> elements, Set<String> visiting,
                               Map<Element, String> inheritedColors) {
        Element e = elements.get(id);
        if (e == null || visiting.size() >= MAX_REFERENCE_DEPTH || !visiting.add(id))
            throw new IllegalArgumentException("Invalid SVG gradient reference");
        try {
            boolean radial = "radialGradient".equals(e.getTagName());
            var attributes = new HashMap<String, String>();
            List<Stop> stops = List.of();
            String href = e.hasAttribute("href") ? e.getAttribute("href") : e.getAttribute("xlink:href");
            if (!href.isBlank()) {
                if (!href.startsWith("#")) throw new IllegalArgumentException("External SVG gradient reference");
                Raw parent = inherit(href.substring(1), elements, visiting, inheritedColors);
                if (parent.radial != radial) throw new IllegalArgumentException("Cross-kind SVG gradient inheritance");
                attributes.putAll(parent.attributes);
                stops = parent.stops;
            }
            for (String attr : ATTRIBUTES) {
                if (e.hasAttribute(attr)) attributes.put(attr, e.getAttribute(attr).trim());
            }
            String interpolation = styleValue(e, "color-interpolation", attributes.get("color-interpolation"));
            if (interpolation != null) attributes.put("color-interpolation", interpolation);
            var own = new ArrayList<Stop>();
            for (Node node = e.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (!(node instanceof Element stop) || !"stop".equals(stop.getTagName())) continue;
                if (own.size() >= MAX_STOPS) throw new IllegalArgumentException("SVG gradient stop budget");
                String inheritedColor = inheritedColors.get(e);
                if (inheritedColor == null) inheritedColor = styleValue(e, "color", "black");
                Integer currentColor = SvgStyleUtil.parsePaint(styleValue(stop, "color", inheritedColor), 0xFF000000);
                Integer color = SvgStyleUtil.parsePaint(styleValue(stop, "stop-color", "black"),
                        currentColor == null ? 0xFF000000 : currentColor);
                if (color == null) throw new IllegalArgumentException("Invalid SVG gradient stop color");
                float alpha = scalar(styleValue(stop, "stop-opacity", "1"));
                float offset = scalar(styleValue(stop, "offset", "0"));
                if (!own.isEmpty()) offset = Math.max(offset, own.getLast().offset);
                own.add(new Stop(offset, scaleAlpha(color, alpha)));
            }
            if (!own.isEmpty()) stops = List.copyOf(own);
            return new Raw(radial, attributes, stops);
        } finally {
            visiting.remove(id);
        }
    }

    private static String styleValue(Element element, String property, String fallback) {
        String result = declaredStyleValue(element, property);
        return result == null ? fallback : result;
    }

    private static String declaredStyleValue(Element element, String property) {
        String result = element.hasAttribute(property) ? element.getAttribute(property).trim() : null;
        // Inline style wins over the presentation attribute. External CSS is not evaluated.
        for (String declaration : element.getAttribute("style").split(";")) {
            int colon = declaration.indexOf(':');
            if (colon > 0 && property.equalsIgnoreCase(declaration.substring(0, colon).trim()))
                result = declaration.substring(colon + 1).trim();
        }
        return result;
    }

    private static float scalar(String raw) {
        Length l = Length.parse(raw);
        if (l.pixels) throw new IllegalArgumentException("Invalid SVG scalar unit");
        return (float) Math.clamp(l.value, 0.0, 1.0);
    }

    private record Length(double value, boolean percent, boolean pixels) {
        static Length parse(String raw) {
            String s = raw.trim();
            boolean percent = s.endsWith("%"), pixels = s.endsWith("px");
            if (percent) s = s.substring(0, s.length() - 1);
            if (pixels) s = s.substring(0, s.length() - 2);
            double value = Double.parseDouble(s) / (percent ? 100.0 : 1.0);
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite SVG gradient coordinate");
            return new Length(value, percent, pixels);
        }
        double resolve(boolean bbox, double origin, double extent) {
            if (bbox) {
                if (pixels) throw new IllegalArgumentException("Absolute objectBoundingBox gradient coordinate");
                return value;
            }
            return percent ? origin + value * extent : value;
        }
    }

    private static Definition definition(Raw raw) {
        var attrs = raw.attributes;
        boolean bbox = switch (attrs.getOrDefault("gradientUnits", "objectBoundingBox")) {
            case "objectBoundingBox" -> true;
            case "userSpaceOnUse" -> false;
            default -> throw new IllegalArgumentException("Unsupported SVG gradient units");
        };
        String interpolation = attrs.getOrDefault("color-interpolation", "sRGB");
        if (!"sRGB".equalsIgnoreCase(interpolation) && !"auto".equalsIgnoreCase(interpolation))
            throw new IllegalArgumentException("Unsupported SVG gradient interpolation");
        String spread = attrs.getOrDefault("spreadMethod", "pad");
        boolean reflect = "reflect".equals(spread);
        var mode = switch (spread) {
            case "pad", "reflect" -> UiGradientStops.Spread.PAD;
            case "repeat" -> UiGradientStops.Spread.REPEAT;
            default -> throw new IllegalArgumentException("Unsupported SVG gradient spread");
        };
        var stops = new ArrayList<>(raw.stops);
        if (stops.isEmpty()) stops.add(new Stop(0f, 0));
        if (stops.getFirst().offset > 0f) stops.addFirst(new Stop(0f, stops.getFirst().color));
        if (stops.getLast().offset < 1f) stops.add(new Stop(1f, stops.getLast().color));
        // Explicit endpoint padding gives repeat the SVG [0,1] period, not the stop subrange.
        float[] offsets = new float[stops.size()];
        int[] colors = new int[stops.size()];
        for (int i = 0; i < offsets.length; i++) {
            offsets[i] = stops.get(i).offset;
            colors[i] = stops.get(i).color;
        }
        return new Definition(raw.radial, bbox, reflect, Map.copyOf(attrs),
                UiGradientStops.of(offsets, colors, mode, UiGradientStops.Interpolation.STRAIGHT_SRGB));
    }

    @FunctionalInterface
    interface Sampler { int argb(double x, double y); }

    /**
     * One viewport-relative paint. Native paint is null only when the existing GPU domain
     * cannot represent the coordinate map; the same resolved stops remain sampleable.
     */
    record Bound(@Nullable UiPaint nativePaint, Sampler sampler, boolean visible) {
        static Bound solid(int argb) {
            return new Bound(UiPaint.solid(argb), (x, y) -> argb, (argb >>> 24) != 0);
        }
    }

    /** Immutable resolved definition, independent of geometry, draw size and GPU state. */
    record Definition(boolean radial, boolean bbox, boolean reflect,
                      Map<String, String> attrs, UiGradientStops stops) {
        Definition {
            attrs = Map.copyOf(attrs);
            java.util.Objects.requireNonNull(stops);
        }

        private Length length(String name, String fallback) {
            return Length.parse(attrs.getOrDefault(name, fallback));
        }

        /**
         * Maps the gradient coordinate system into an origin-relative draw viewport.
         * Shape bounds are in untransformed SVG user coordinates, including for strokes;
         * the shape transform is applied after the implicit object box and gradientTransform.
         */
        Bound bind(Rectangle2D viewport, Rectangle2D shapeBounds, AffineTransform shapeToDraw,
                   double width, double height, float opacity) {
            if (bbox && (!(shapeBounds.getWidth() > 0) || !(shapeBounds.getHeight() > 0))) return Bound.solid(0);
            if (width == 0 || height == 0 || !Double.isFinite(width) || !Double.isFinite(height))
                throw new IllegalArgumentException("Invalid SVG gradient viewport");
            var scaled = stops.withAlphaScale(opacity);
            if (!scaled.hasVisibleAlpha()) return Bound.solid(0);
            var toDraw = new AffineTransform(shapeToDraw);
            if (bbox) {
                toDraw.translate(shapeBounds.getX(), shapeBounds.getY());
                toDraw.scale(shapeBounds.getWidth(), shapeBounds.getHeight());
            }
            toDraw.concatenate(gradientTransform(attrs.get("gradientTransform")));
            var inverse = inverse(toDraw);
            double ox = viewport.getX(), oy = viewport.getY(), w = viewport.getWidth(), h = viewport.getHeight();
            if (!radial) {
                double x1 = length("x1", "0%").resolve(bbox, ox, w);
                double y1 = length("y1", "0%").resolve(bbox, oy, h);
                double dx = length("x2", "100%").resolve(bbox, ox, w) - x1;
                double dy = length("y2", "0%").resolve(bbox, oy, h) - y1;
                double denominator = dx * dx + dy * dy;
                if (denominator == 0) return Bound.solid(scaled.color(scaled.count() - 1));
                double a = (inverse.getScaleX() * dx + inverse.getShearY() * dy) / denominator;
                double b = (inverse.getShearX() * dx + inverse.getScaleY() * dy) / denominator;
                double c = ((inverse.getTranslateX() - x1) * dx + (inverse.getTranslateY() - y1) * dy) / denominator;
                if (!finite(a, b, c)) throw new IllegalArgumentException("Unrepresentable SVG linear gradient");
                if (!reflect && width > 0 && height > 0) {
                    try {
                        return nativeBound(new UiGradient.AffineLinear((float) (a * width), (float) (b * height), (float) c),
                                scaled, width, height);
                    } catch (IllegalArgumentException ignored) { /* precise CPU coordinate remains available */ }
                }
                return new Bound(null, (x, y) -> sample(scaled, reflect, x * a + y * b + c), true);
            }

            double cx = length("cx", "50%").resolve(bbox, ox, w);
            double cy = length("cy", "50%").resolve(bbox, oy, h);
            double r = length("r", "50%").resolve(bbox, 0, Math.hypot(w, h) / Math.sqrt(2));
            double focalX = attrs.containsKey("fx") ? length("fx", "").resolve(bbox, ox, w) : cx;
            double focalY = attrs.containsKey("fy") ? length("fy", "").resolve(bbox, oy, h) : cy;
            double fr = length("fr", "0").resolve(bbox, 0, Math.hypot(w, h) / Math.sqrt(2));
            if (r < 0 || fr != 0) throw new IllegalArgumentException("Unsupported SVG radial focal radius");
            if (r == 0) return Bound.solid(scaled.color(scaled.count() - 1));
            if (!finite(cx, cy, r, focalX, focalY)) throw new IllegalArgumentException("Nonfinite SVG radial gradient");
            double fx = (focalX - cx) / r, fy = (focalY - cy) / r;
            double f = Math.hypot(fx, fy);
            if (!Double.isFinite(f)) throw new IllegalArgumentException("Unrepresentable SVG radial focus");
            if (f >= 1.0) { fx *= .999999 / f; fy *= .999999 / f; }
            double a = toDraw.getScaleX(), b = toDraw.getShearX(), c = toDraw.getShearY(), d = toDraw.getScaleY();
            double rx = r * Math.hypot(a, b), ry = r * Math.hypot(c, d);
            double cross = a * c + b * d;
            if (!reflect && fx == 0 && fy == 0 && width > 0 && height > 0
                    && Math.abs(cross) <= 1e-10 * Math.hypot(a, b) * Math.hypot(c, d)) {
                Point2D center = toDraw.transform(new Point2D.Double(cx, cy), null);
                try {
                    return nativeBound(new UiGradient.Radial((float) (center.getX() / width), (float) (center.getY() / height),
                            (float) (rx / width), (float) (ry / height)), scaled, width, height);
                } catch (IllegalArgumentException ignored) { /* precise CPU coordinate remains available */ }
            }
            final double focusX = fx, focusY = fy;
            double remaining = 1 - fx * fx - fy * fy;
            return new Bound(null, (x, y) -> {
                double px = (inverse.getScaleX() * x + inverse.getShearX() * y + inverse.getTranslateX() - cx) / r - focusX;
                double py = (inverse.getShearY() * x + inverse.getScaleY() * y + inverse.getTranslateY() - cy) / r - focusY;
                double dot = focusX * px + focusY * py;
                double distanceSquared = px * px + py * py;
                double root = Math.sqrt(dot * dot + distanceSquared * remaining);
                // The rationalized root avoids cancellation when the ray points away from the focus.
                double t = dot < 0 ? distanceSquared / (root - dot) : (dot + root) / remaining;
                return sample(scaled, reflect, t);
            }, true);
        }
    }

    /** Validates the supported SVG transform list before using the existing transform parser. */
    private static AffineTransform gradientTransform(String value) {
        if (value == null || value.isBlank()) return new AffineTransform();
        var matcher = TRANSFORM.matcher(value);
        int end = 0;
        var normalized = new StringBuilder();
        while (matcher.find()) {
            String args = matcher.group(2);
            var numbers = TRANSFORM_NUMBER.matcher(args);
            int after = 0, count = 0;
            while (numbers.find()) {
                String separator = args.substring(after, numbers.start());
                if (!separator.matches("[\\s,]*") || (after != 0 && separator.isEmpty()
                        && args.charAt(numbers.start()) != '-' && args.charAt(numbers.start()) != '+'))
                    throw new IllegalArgumentException("Invalid SVG gradient transform arguments");
                if (!Double.isFinite(Double.parseDouble(numbers.group())))
                    throw new IllegalArgumentException("Nonfinite SVG gradient transform");
                after = numbers.end();
                count++;
            }
            if (!args.substring(after).isBlank()) throw new IllegalArgumentException("Invalid SVG gradient transform arguments");
            boolean valid = switch (matcher.group(1)) {
                case "matrix" -> count == 6;
                case "translate", "scale" -> count == 1 || count == 2;
                case "rotate" -> count == 1 || count == 3;
                case "skewX", "skewY" -> count == 1;
                default -> false;
            };
            if (!valid) throw new IllegalArgumentException("Invalid SVG gradient transform arity");
            normalized.append(matcher.group(1)).append('(').append(args).append(") ");
            end = matcher.end();
        }
        if (end == 0 || !value.substring(end).isBlank())
            throw new IllegalArgumentException("Unsupported SVG gradient transform");
        return SvgStyleUtil.parseTransform(normalized.toString());
    }

    /**
     * Geometric bounds of the authored path in its user coordinate system. Path2D's
     * bounding box can include Bézier control points outside the actual outline; solve
     * the per-axis derivative roots instead. Existing SVG arc-to-cubic approximation is
     * preserved, and stroke expansion does not enlarge the object bounding box.
     */
    static Rectangle2D objectBounds(Shape shape) {
        var iterator = shape.getPathIterator(null);
        double[] xy = new double[6];
        double x = 0, y = 0, sx = 0, sy = 0;
        var bounds = new Bounds();
        while (!iterator.isDone()) {
            switch (iterator.currentSegment(xy)) {
                case PathIterator.SEG_MOVETO -> { sx = x = xy[0]; sy = y = xy[1]; }
                case PathIterator.SEG_LINETO -> {
                    bounds.add(x, y); bounds.add(xy[0], xy[1]); x = xy[0]; y = xy[1];
                }
                case PathIterator.SEG_QUADTO -> {
                    bounds.add(x, y); bounds.add(xy[2], xy[3]);
                    bounds.quadratic(x, xy[0], xy[2], true);
                    bounds.quadratic(y, xy[1], xy[3], false);
                    x = xy[2]; y = xy[3];
                }
                case PathIterator.SEG_CUBICTO -> {
                    bounds.add(x, y); bounds.add(xy[4], xy[5]);
                    bounds.cubic(x, xy[0], xy[2], xy[4], true);
                    bounds.cubic(y, xy[1], xy[3], xy[5], false);
                    x = xy[4]; y = xy[5];
                }
                case PathIterator.SEG_CLOSE -> { bounds.add(x, y); bounds.add(sx, sy); x = sx; y = sy; }
                default -> throw new IllegalArgumentException("Unsupported SVG path segment");
            }
            iterator.next();
        }
        return bounds.rectangle();
    }

    private static final class Bounds {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;

        void add(double x, double y) { axis(x, true); axis(y, false); }
        void axis(double value, boolean x) {
            if (x) { minX = Math.min(minX, value); maxX = Math.max(maxX, value); }
            else { minY = Math.min(minY, value); maxY = Math.max(maxY, value); }
        }

        void quadratic(double p0, double p1, double p2, boolean x) {
            double denominator = p0 - 2 * p1 + p2;
            if (denominator == 0) return;
            double t = (p0 - p1) / denominator;
            if (t > 0 && t < 1) axis(mix(mix(p0, p1, t), mix(p1, p2, t), t), x);
        }

        void cubic(double p0, double p1, double p2, double p3, boolean x) {
            double a = -p0 + 3 * p1 - 3 * p2 + p3;
            double b = 2 * (p0 - 2 * p1 + p2);
            double c = p1 - p0;
            if (a == 0) {
                if (b != 0) cubicAt(p0, p1, p2, p3, -c / b, x);
                return;
            }
            double discriminant = b * b - 4 * a * c;
            if (discriminant < 0) return;
            double root = Math.sqrt(discriminant);
            double q = -.5 * (b + Math.copySign(root, b));
            if (q == 0) cubicAt(p0, p1, p2, p3, -b / (2 * a), x);
            else {
                cubicAt(p0, p1, p2, p3, q / a, x);
                cubicAt(p0, p1, p2, p3, c / q, x);
            }
        }

        private void cubicAt(double p0, double p1, double p2, double p3, double t, boolean x) {
            if (!(t > 0 && t < 1)) return;
            double a = mix(p0, p1, t), b = mix(p1, p2, t), c = mix(p2, p3, t);
            axis(mix(mix(a, b, t), mix(b, c, t), t), x);
        }

        private static double mix(double a, double b, double t) { return a + (b - a) * t; }

        Rectangle2D rectangle() {
            if (!finite(minX, minY, maxX, maxY)) return new Rectangle2D.Double();
            return new Rectangle2D.Double(minX, minY, maxX - minX, maxY - minY);
        }
    }

    private static Bound nativeBound(UiGradient.Domain domain, UiGradientStops stops, double width, double height) {
        var params = domain.resolve(UiRect.of(0, 0, width, height));
        var paint = UiPaint.gradient(new UiGradient(domain, stops));
        return new Bound(paint, (x, y) -> stops.sampleArgb(params.coordinate(x, y)), true);
    }

    private static AffineTransform inverse(AffineTransform transform) {
        try {
            var inv = transform.createInverse();
            if (!finite(inv.getScaleX(), inv.getScaleY(), inv.getShearX(), inv.getShearY(),
                    inv.getTranslateX(), inv.getTranslateY())) throw new IllegalArgumentException("Invalid SVG gradient transform");
            return inv;
        } catch (NoninvertibleTransformException ex) {
            throw new IllegalArgumentException("Singular SVG gradient transform", ex);
        }
    }

    private static boolean finite(double... values) {
        for (double value : values) if (!Double.isFinite(value)) return false;
        return true;
    }

    static int scaleAlpha(int color, float opacity) {
        return (color & 0xFFFFFF) | (Math.round((color >>> 24) * opacity) << 24);
    }

    private static int sample(UiGradientStops stops, boolean reflect, double coordinate) {
        if (!Double.isFinite(coordinate)) return 0;
        if (reflect) {
            double period = coordinate - 2 * Math.floor(coordinate / 2);
            coordinate = period <= 1 ? period : 2 - period;
        }
        return stops.sampleArgb(coordinate);
    }

    /**
     * Adapts the shared stop sampler to the existing Java2D raster fallback. Sampling is
     * in viewport user coordinates at pixel centers, including the inverse Java2D transform.
     * Each raster request owns its returned pixels; no native texture or GPU state is retained.
     */
    static Paint awtPaint(Sampler sampler) {
        return new Paint() {
            @Override public int getTransparency() { return Transparency.TRANSLUCENT; }
            @Override public PaintContext createContext(ColorModel cm, Rectangle deviceBounds, Rectangle2D userBounds,
                                                       AffineTransform xform, RenderingHints hints) {
                var inv = inverse(xform);
                return new PaintContext() {
                    private final ColorModel model = ColorModel.getRGBdefault();
                    @Override public void dispose() {}
                    @Override public ColorModel getColorModel() { return model; }
                    @Override public Raster getRaster(int x, int y, int w, int h) {
                        WritableRaster raster = model.createCompatibleWritableRaster(w, h);
                        int[] data = new int[Math.multiplyExact(w, h)];
                        for (int row = 0; row < h; row++) {
                            double py = y + row + .5;
                            for (int col = 0; col < w; col++) {
                                double px = x + col + .5;
                                data[row * w + col] = sampler.argb(inv.getScaleX() * px + inv.getShearX() * py + inv.getTranslateX(),
                                        inv.getShearY() * px + inv.getScaleY() * py + inv.getTranslateY());
                            }
                        }
                        raster.setDataElements(0, 0, w, h, data);
                        return raster;
                    }
                };
            }
        };
    }
}
