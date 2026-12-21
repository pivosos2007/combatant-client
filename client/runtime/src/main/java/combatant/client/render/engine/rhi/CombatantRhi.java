/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import combatant.client.render.engine.rhi.blit.TextureBlitter;
import combatant.client.render.engine.rhi.fullscreen.FullscreenBackend;
import combatant.client.render.engine.rhi.msaa.MsaaControl;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.state.PipelineStateBackend;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.upload.DynamicMeshBackend;
import combatant.client.render.engine.rhi.upload.PersistentMeshBackend;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Coordinates the active rendering backend and its frame lifecycle.
 * Callers submit draw commands in order and close the backend when its resources are no longer needed.
 */
public interface CombatantRhi extends AutoCloseable {
    DynamicMeshBackend dynamicMeshes();

    PersistentMeshBackend persistentMeshes();

    FullscreenBackend fullscreen();

    TextureBlitter textureBlitter();

    MsaaControl msaa();

    PipelineStateBackend pipelineState();

    default AdvancedShaderBackend advancedShaders() {
        return AdvancedShaderBackend.UNSUPPORTED;
    }

    RhiStats stats();

    default RhiCapabilities capabilities() {
        return RhiCapabilities.current();
    }

    RenderPipelineRegistry pipelines();

    RenderResourceManager resources();

    /** Uploads a runtime table before render-pass execution; the returned range lives for this frame. */
    default ReadOnlyTableArena.Slice uploadReadOnlyTable(ReadOnlyTableArena.Preference preference, ByteBuffer words) {
        return resources().readOnlyTables().upload(advancedShaders(), preference, words);
    }

    /** Begins accounting for a new logical frame. */
    void beginFrame(long frameId);

    /** Closes the current frame's submission phase before presentation. */
    void endRenderSubmission();

    /** Notifies the backend that the frame has been presented. */
    void framePresented();

    default void drawMesh(RhiDrawCommand command) {
        if (command != null) drawMeshes(List.of(command));
    }

    /**
     * Executes an ordered draw stream. Backends may keep one render pass open across adjacent
     * commands when their attachments are compatible. Native direct commands are explicit
     * pass boundaries and use already resolved transforms/uniforms, not implicit matrix state.
     * Command order is never changed. Submit outside any active render pass.
     */
    void drawMeshes(List<? extends RhiGraphicsCommand> commands);

    void drawFullscreen(FullscreenDrawCommand command);

    /** Terminal render-thread boundary: wait for prior work before releasing backend resources. */
    void prepareForClose();

    @Override
    void close();
}
