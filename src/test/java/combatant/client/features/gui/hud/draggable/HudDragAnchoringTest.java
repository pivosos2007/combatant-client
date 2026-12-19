package combatant.client.features.gui.hud.draggable;

import combatant.client.features.gui.hud.HudAnchorX;
import combatant.client.features.gui.hud.HudAnchorY;
import combatant.client.features.gui.hud.WidgetAnchorSide;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HudDragAnchoringTest {
    private static final class Widget extends DraggableHudElement {
        Widget(String id, float x, float y, float width, float height) {
            super(id, id, true);
            this.width = width;
            this.height = height;
            moveTo(x, y);
            setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, x, y);
        }
        @Override public void applyDefaultPosition(int width, int height) { }
        @Override public boolean usesEngineRenderer() { return true; }
    }

    @SuppressWarnings("unchecked")
    private static List<DraggableHudElement> widgets() throws Exception {
        Field field = DraggableHudElementRegistry.class.getDeclaredField("WIDGETS");
        field.setAccessible(true);
        return (List<DraggableHudElement>) field.get(null);
    }

    private static void call(String name, Class<?>[] types, Object... args) throws Exception {
        Method method = DraggableHudElementRegistry.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(null, args);
    }

    @AfterEach
    void reset() throws Exception {
        DraggableHudElementRegistry.clearRuntimeReferences();
    }

    @Test
    void previewUsesPostAlignmentBoundsAndDoesNotMoveTheWidget() throws Exception {
        Widget parent = new Widget("parent", 100, 100, 40, 20);
        Widget child = new Widget("child", 106, 128, 30, 10);
        widgets().addAll(List.of(parent, child));
        var preview = DraggableHudElementRegistry.resolveDrop(child, 400, 300, false);
        assertEquals(100, preview.x());
        assertEquals(126, preview.y());
        assertSame(parent, preview.parent().parent());
        assertEquals(WidgetAnchorSide.BOTTOM, preview.parent().side());
        assertEquals(0, preview.parent().offsetX());
        assertEquals(106, child.getX());
        assertEquals(128, child.getY());
        child.setParentAnchor(parent.getId(), preview.parent().side(), preview.parent().offsetX(), preview.parent().offsetY());
        call("applyWidgetAnchor", new Class<?>[]{DraggableHudElement.class, DraggableHudElement.class, int.class, int.class}, child, parent, 400, 300);
        assertEquals(preview.x(), child.getX());
        assertEquals(preview.y(), child.getY());
    }

    @Test
    void rightAlignmentGuideFollowsTheRightEdge() throws Exception {
        Widget target = new Widget("target", 300, 50, 50, 20);
        Widget child = new Widget("child", 317, 170, 30, 10);
        widgets().addAll(List.of(target, child));
        var preview = DraggableHudElementRegistry.resolveDrop(child, 400, 300, false);
        assertEquals(320, preview.x());
        assertEquals(350, preview.guideX());
        assertNull(preview.parent());
        var detached = DraggableHudElementRegistry.resolveDrop(child, 400, 300, true);
        assertEquals(317, detached.x());
        assertTrue(Float.isNaN(detached.guideX()));
        assertNull(detached.parent());
    }

    @Test
    void cancellationRestoresScreenAndParentAnchorsAfterDetachingChildren() throws Exception {
        Widget root = new Widget("root", 280, 20, 40, 20);
        Widget child = new Widget("child", 280, 46, 30, 10);
        root.setAnchors(HudAnchorX.RIGHT, HudAnchorY.TOP, 80, 20);
        child.setParentAnchor(root.getId(), WidgetAnchorSide.BOTTOM, 0, 0);
        widgets().addAll(List.of(root, child));
        var rootLayout = root.snapshotLayout();
        var childLayout = child.snapshotLayout();
        call("beginDrag", new Class<?>[]{DraggableHudElement.class}, root);
        call("detachChildren", new Class<?>[]{DraggableHudElement.class}, root);
        root.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, 90, 130);
        root.moveTo(90, 130);
        child.moveTo(90, 156);
        DraggableHudElementRegistry.cancelEditorDrag();
        assertEquals(rootLayout, root.snapshotLayout());
        assertEquals(childLayout, child.snapshotLayout());
        assertEquals(280, root.getX());
        assertEquals(20, root.getY());
        assertEquals(280, child.getX());
        assertEquals(46, child.getY());
    }

    @Test
    void descendantsCannotBecomeAlignmentOrParentTargets() throws Exception {
        Widget root = new Widget("root", 100, 100, 40, 20);
        Widget child = new Widget("child", 104, 126, 30, 10);
        child.setParentAnchor(root.getId(), WidgetAnchorSide.BOTTOM, 4, 0);
        widgets().addAll(List.of(root, child));
        var preview = DraggableHudElementRegistry.resolveDrop(root, 400, 300, false);
        assertEquals(100, preview.x());
        assertEquals(100, preview.y());
        assertTrue(Float.isNaN(preview.guideX()));
        assertNull(preview.parent());
    }

    @Test
    void parentPreviewRejectsAGroupThatWouldLeaveTheScreen() throws Exception {
        Widget parent = new Widget("parent", 100, 150, 40, 20);
        Widget root = new Widget("root", 104, 124, 30, 20);
        Widget child = new Widget("child", 104, 0, 30, 118);
        child.setParentAnchor(root.getId(), WidgetAnchorSide.TOP, 0, 0);
        widgets().addAll(List.of(parent, root, child));
        var preview = DraggableHudElementRegistry.resolveDrop(root, 400, 300, false);
        assertNotNull(preview.parent());
        parent.moveTo(100, 145);
        preview = DraggableHudElementRegistry.resolveDrop(root, 400, 300, false);
        assertNull(preview.parent());
    }

    @Test
    void interpolationIsIndependentOfFrameRate() {
        float oneStep = HudDragOverlay.approach(0, 100, 0.1f, 0.04f);
        float twoSteps = HudDragOverlay.approach(HudDragOverlay.approach(0, 100, 0.1f, 0.02f), 100, 0.1f, 0.02f);
        assertEquals(oneStep, twoSteps, 0.0001f);
    }

    @Test
    void dragOverlayFinishAndTransformWithoutBeginDoNotThrowNpe() throws Exception {
        HudDragOverlay overlay = new HudDragOverlay();
        Widget widget = new Widget("orphan", 25, 40, 60, 20);

        overlay.finish(25, 40);
        assertSame(combatant.client.render.engine.renderer.RenderWarp.IDENTITY, overlay.widgetTransform(widget));

        // Even if lastUpdate is non-zero when inactive and root is null, advance/widgetTransform stays safe.
        Field lastUpdateField = HudDragOverlay.class.getDeclaredField("lastUpdate");
        lastUpdateField.setAccessible(true);
        lastUpdateField.setLong(overlay, System.nanoTime() - 10_000_000L);
        assertSame(combatant.client.render.engine.renderer.RenderWarp.IDENTITY, overlay.widgetTransform(widget));
        assertNull(overlay.root());
    }
}
