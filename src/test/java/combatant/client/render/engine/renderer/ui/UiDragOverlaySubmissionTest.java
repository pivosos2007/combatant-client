package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.primitive.UiDragOverlayComponent;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiDragOverlaySubmissionTest {
    @Test
    void longDashedLineAndOutlineUseOneQuadEach() {
        UiRendererSubsystem owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            var context = owner.drawContext();
            context.submit(UiDragOverlayComponent.line(10, 20, 1800, 1100, 1.5f, true, 0xFFFFFFFF));
            context.submit(UiDragOverlayComponent.outline(20, 30, 250, 70, 8, 1.2f, 0xFFFFFFFF));
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.DRAG_OVERLAY, null, null);
            assertNotNull(batch);
            assertEquals(8, batch.mesh.getVertexCount());
            assertEquals(12, batch.mesh.getIndicesCount());
            var data = batch.mesh.vertexBufferView();
            int stride = batch.mesh.getVertexStride();
            float dx = data.getFloat(stride) - data.getFloat(0);
            float dy = data.getFloat(stride + 4) - data.getFloat(4);
            assertEquals(4.5, Math.hypot(dx, dy), 0.001);
            context.submit(UiDragOverlayComponent.line(5, 5, 5, 5, 1.5f, true, 0xFFFFFFFF));
            assertEquals(8, batch.mesh.getVertexCount());
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }
}
