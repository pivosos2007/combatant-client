/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiSdfMeshWriter;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.uniform.MeshBuilder;

public record UiDragOverlayComponent(UiRect bounds, float x1, float y1, float x2, float y2,
                                     float radius, float thickness, boolean outline, boolean dashed,
                                     int color, double opacity) implements UiRenderComponent {
    public static UiDragOverlayComponent line(float x1, float y1, float x2, float y2,
                                               float thickness, boolean dashed, int color) {
        return new UiDragOverlayComponent(UiRect.of(Math.min(x1, x2), Math.min(y1, y2),
                Math.abs(x2 - x1), Math.abs(y2 - y1)), x1, y1, x2, y2, 0, thickness, false, dashed, color, 1);
    }

    public static UiDragOverlayComponent outline(float x, float y, float width, float height,
                                                  float radius, float thickness, int color) {
        return new UiDragOverlayComponent(UiRect.of(x, y, width, height), 0, 0, 0, 0,
                Math.clamp(radius, 0, Math.min(width, height) * 0.5f), thickness, true, false, color, 1);
    }

    @Override public RenderWarp transform() { return RenderWarp.IDENTITY; }
    @Override public UiShape clip() { return null; }

    @Override
    public void encode(UiDrawContext context) {
        if (thickness <= 0 || (color >>> 24) == 0) return;
        if (outline ? bounds.width() <= 0 || bounds.height() <= 0 : Math.hypot(x2 - x1, y2 - y1) < 0.01) return;
        context.record(UiCommandKind.SHAPE);
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.DRAG_OVERLAY, null, null);
        if (batch == null) return;
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureQuadCapacity();
        if (!outline) {
            float length = (float) Math.hypot(x2 - x1, y2 - y1);
            float dx = (x2 - x1) / length, dy = (y2 - y1) / length;
            float reach = thickness * 0.5f + 1.5f;
            float nx = -dy * reach, ny = dx * reach;
            float startX = x1 - dx * 1.5f, startY = y1 - dy * 1.5f;
            float endX = x2 + dx * 1.5f, endY = y2 + dy * 1.5f;
            mesh.quad(vertex(mesh, startX - nx, startY - ny), vertex(mesh, startX + nx, startY + ny),
                    vertex(mesh, endX + nx, endY + ny), vertex(mesh, endX - nx, endY - ny));
            return;
        }
        float pad = 1.5f;
        float left = bounds.x() - pad, top = bounds.y() - pad;
        float right = bounds.x() + bounds.width() + pad, bottom = bounds.y() + bounds.height() + pad;
        mesh.quad(vertex(mesh, left, top), vertex(mesh, left, bottom),
                vertex(mesh, right, bottom), vertex(mesh, right, top));
    }

    private int vertex(MeshBuilder mesh, float x, float y) {
        return UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, color, bounds,
                outline ? 1 : 0, radius, thickness, dashed ? 1 : 0, x1, y1, x2, y2);
    }
}
