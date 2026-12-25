/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Color;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

final class SvgGradientsTest {
    private static final Rectangle2D VIEW = new Rectangle2D.Double(10, 20, 200, 80);
    private static final Rectangle2D BOX = new Rectangle2D.Double(30, 40, 100, 50);

    private static org.w3c.dom.Element xml(String elements) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(("<svg>" + elements + "</svg>").getBytes(StandardCharsets.UTF_8)))
                .getDocumentElement();
    }

    private static final String STOPS = """
            <stop offset="0" stop-color="#ff0000"/>
            <stop offset="100%" stop-color="#0000ff"/>
            """;

    @Test
    void affineObjectBoxUsesInverseCovectorNotTransformedLineProjection() throws Exception {
        var root = xml("<defs><linearGradient id='A' gradientTransform='translate(.1 .2), skewX(30)'>" +
                STOPS + "</linearGradient></defs>");
        var definition = SvgGradients.parse(root).get("A");
        assertNotNull(definition);
        var tx = new AffineTransform(2, .4, .7, 1.1, 13, -7);
        var map = new AffineTransform(tx);
        map.translate(BOX.getX(), BOX.getY());
        map.scale(BOX.getWidth(), BOX.getHeight());
        map.concatenate(SvgStyleUtil.parseTransform("translate(.1 .2) skewX(30)"));
        var bound = definition.bind(VIEW, BOX, tx, 600, 300, 1f);
        assertNotNull(bound.nativePaint());
        var gradient = bound.nativePaint().gradient();
        assertInstanceOf(UiGradient.AffineLinear.class, gradient.domain());
        var domain = gradient.domain().resolve(UiRect.of(700, 900, 600, 300));
        for (double u : new double[]{0, .25, .5, .75, 1}) {
            for (double v : new double[]{-.5, 0, .5, 1.5}) {
                Point2D point = map.transform(new Point2D.Double(u, v), null);
                assertEquals(u, domain.coordinate(point.getX(), point.getY()), 2e-6);
                assertEquals(gradient.stops().sampleArgb(domain.coordinate(point.getX(), point.getY())),
                        bound.sampler().argb(point.getX(), point.getY()));
            }
        }
    }

    @Test
    void userSpaceHrefPreservesStopOrderAndUsesViewportRatherThanShapeBox() throws Exception {
        var root = xml("""
                <defs>
                  <linearGradient id="Base" gradientUnits="userSpaceOnUse" x1="10%" x2="60%">
                    <stop offset="20%" stop-color="#ff0000"/>
                    <stop offset=".5" stop-color="#00ff00" style="stop-color:#00ffff;stop-opacity:50%"/>
                    <stop offset=".4" stop-color="#0000ff"/>
                    <stop offset=".8" stop-color="#ffffff"/>
                  </linearGradient>
                  <linearGradient id="Child" href="#Base" spreadMethod="repeat"/>
                  <linearGradient id="cycle" href="#cycle"/>
                  <linearGradient id="missing" href="#base"/>
                </defs>
                """);
        var defs = SvgGradients.parse(root);
        assertFalse(defs.containsKey("cycle"));
        assertFalse(defs.containsKey("missing"));
        var def = defs.get("Child");
        assertNotNull(def);
        var stops = def.stops();
        assertEquals(0f, stops.position(0));
        assertEquals(1f, stops.position(stops.count() - 1));
        assertEquals(.5f, stops.position(2));
        assertEquals(.5f, stops.position(3));
        assertEquals(0x8000ffff, stops.color(2));
        var b = def.bind(VIEW, BOX, new AffineTransform(), 200, 80, 1f);
        var domain = b.nativePaint().gradient().domain().resolve(UiRect.of(0, 0, 200, 80));
        assertEquals(0, domain.coordinate(30, 123), 1e-6);
        assertEquals(1, domain.coordinate(130, -40), 1e-6);
        assertEquals(b.sampler().argb(55, 20), b.sampler().argb(155, 20));
    }

    @Test
    void radialAdmitsAxisAlignedEllipseAndUsesCpuForShearFocalAndReflection() throws Exception {
        var root = xml("<radialGradient id='circle'>" + STOPS + "</radialGradient>" +
                "<radialGradient id='focal' fx='.25' fy='.5' spreadMethod='reflect'>" + STOPS + "</radialGradient>");
        var defs = SvgGradients.parse(root);
        var axis = defs.get("circle").bind(VIEW, BOX, new AffineTransform(), 200, 80, 1f);
        assertInstanceOf(UiGradient.Radial.class, axis.nativePaint().gradient().domain());
        assertEquals(0xffff0000, axis.sampler().argb(80, 65));
        assertEquals(0xff0000ff, axis.sampler().argb(130, 65));
        var shear = AffineTransform.getShearInstance(.5, 0);
        var fallback = defs.get("circle").bind(VIEW, BOX, shear, 200, 80, 1f);
        assertNull(fallback.nativePaint());
        var center = shear.transform(new Point2D.Double(80, 65), null);
        assertEquals(0xffff0000, fallback.sampler().argb(center.getX(), center.getY()));
        var focal = defs.get("focal").bind(VIEW, BOX, new AffineTransform(), 200, 80, 1f);
        assertNull(focal.nativePaint());
        assertEquals(0xffff0000, focal.sampler().argb(55, 65));
        assertEquals(0xff0000ff, focal.sampler().argb(130, 65));
        assertEquals(0xffff0000, focal.sampler().argb(205, 65));
    }

    @Test
    void currentColorOnColorRetainsAncestorColorAtGradientAndStop() throws Exception {
        var root = xml("""
                <g color="#3090ab">
                  <linearGradient id="chain" style="color:currentColor">
                    <stop stop-color="currentColor"/>
                    <stop offset="1" color="currentColor" stop-color="currentColor"/>
                  </linearGradient>
                </g>
                """);
        var stops = SvgGradients.parse(root).get("chain").stops();
        assertEquals(0xff3090ab, stops.color(0));
        assertEquals(0xff3090ab, stops.color(1));
    }

    @Test
    void gradientStopsInheritDocumentColorForCurrentColor() throws Exception {
        var root = xml("""
                <g color="#ff0000">
                  <linearGradient id="inherited">
                    <stop offset="0" stop-color="currentColor"/>
                    <stop offset="1" stop-color="#0000ff"/>
                  </linearGradient>
                  <linearGradient id="own" color="#00ff00">
                    <stop offset="0" stop-color="currentColor"/>
                    <stop offset="1" stop-color="#0000ff"/>
                  </linearGradient>
                  <g style="color:rgb(0, 255, 255)">
                    <defs>
                      <radialGradient id="descendant">
                        <stop offset="0" style="stop-color:currentColor"/>
                        <stop offset="1" stop-color="#0000ff"/>
                      </radialGradient>
                    </defs>
                  </g>
                </g>
                """);
        var defs = SvgGradients.parse(root);
        assertEquals(0xffff0000, defs.get("inherited").stops().color(0));
        assertEquals(0xff00ff00, defs.get("own").stops().color(0),
                "explicit gradient color overrides the document color");
        assertEquals(0xff00ffff, defs.get("descendant").stops().color(0));
    }

    @Test
    void objectBoundsUseBezierExtremaAndUnexpandedGeometry() {
        var cubic = new Path2D.Double();
        cubic.moveTo(0, 0); cubic.curveTo(0, 100, 100, 100, 100, 0);
        var b = SvgGradients.objectBounds(cubic);
        assertEquals(100, b.getWidth(), 1e-9);
        assertEquals(75, b.getHeight(), 1e-9);
        var quadratic = new Path2D.Double();
        quadratic.moveTo(0, 0); quadratic.quadTo(50, -100, 100, 0);
        b = SvgGradients.objectBounds(quadratic);
        assertEquals(-50, b.getY(), 1e-9);
        assertEquals(50, b.getHeight(), 1e-9);
    }

    @Test
    void paintReferenceInheritanceAndFallbackRetainCaseAndSolidReplacement() throws Exception {
        var s = SvgStyle.root();
        SvgStyleUtil.applyElementStyle(s, (org.w3c.dom.Element) xml("<g fill=\"url('#ColorID') #123456\"/>")
                .getElementsByTagName("g").item(0));
        assertEquals("ColorID", s.fillGradient);
        assertEquals(0xff123456, s.fill.intValue());
        var child = s.copy();
        SvgStyleUtil.applyElementStyle(child, (org.w3c.dom.Element) xml("<rect style='fill:#ffffff'/>")
                .getElementsByTagName("rect").item(0));
        assertNull(child.fillGradient);
        assertEquals(0xffffffff, child.fill.intValue());
        assertEquals("ColorID", s.fillGradient);
    }

    @Test
    void rasterAdapterSamplesSharedStopsAtPixelCenters() throws Exception {
        var def = SvgGradients.parse(xml("<linearGradient id='a'>" + STOPS + "</linearGradient>")).get("a");
        var box = new Rectangle2D.Double(0, 0, 12, 4);
        var b = def.bind(box, box, new AffineTransform(), 12, 4, 1f);
        var image = new BufferedImage(12, 4, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setPaint(SvgGradients.awtPaint(b.sampler()));
            graphics.fill(box);
        } finally { graphics.dispose(); }
        for (int x = 0; x < 12; x++) assertEquals(new Color(b.sampler().argb(x + .5, 1.5), true).getRGB(), image.getRGB(x, 1));
    }
}
