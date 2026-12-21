/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.sky;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.FilterMode;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.ReimaginedVisual;
import combatant.client.features.module.modules.visuals.WorldTweaks;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.hdr.SceneColor;
import combatant.client.render.engine.pipeline.world.EnvironmentPipelines;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.uniform.impl.SkyboxShaderUniforms;
import combatant.client.render.iris.IrisRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** Replaces the vanilla Overworld sky inside the existing LevelRenderer framegraph. */
public enum CustomSkyboxRenderer {
    ;

    public static boolean canRender(CameraRenderState camera, GpuBufferSlice fog,
                                    SkyRenderState sky, ReimaginedVisual visual) {
        if (camera == null || camera.viewRotationMatrix == null || camera.projectionMatrix == null
                || sky == null || fog == null || visual == null) {
            return false;
        }
        boolean matricesPresent = camera.viewRotationMatrix != null && camera.projectionMatrix != null;
        Matrix4f view = CombatantWorldMatrices.isValid()
                ? CombatantWorldMatrices.positionMatrix() : camera.viewRotationMatrix;
        Matrix4f projection = CombatantWorldMatrices.isValid()
                ? CombatantWorldMatrices.renderProjectionMatrix() : camera.projectionMatrix;
        boolean viewValid = view != null && Math.abs(view.determinant()) >= 1.0e-7f;
        boolean projectionValid = projection != null && Math.abs(projection.determinant()) >= 1.0e-7f;
        return SkyRenderPolicy.canRenderCustomSky(camera.fogType,
                camera.entityRenderState != null && camera.entityRenderState.doesMobEffectBlockSky,
                sky.skybox, IrisRuntime.isModLoaded(), visual.isShaderSkyboxEnabled(),
                matricesPresent, viewValid, projectionValid);
    }

    public static boolean render(CameraRenderState camera, GpuBufferSlice fog,
                                 SkyRenderState sky, RenderTarget framebuffer) {
        ReimaginedVisual visual = Modules.get(ReimaginedVisual.class);
        if (framebuffer == null || !canRender(camera, fog, sky, visual)) {
            return false;
        }

        // The world and the sky must use the exact same camera orientation and
        // projection, including zoom, aspect-ratio overrides, and view effects.
        // Hand-reconstructed yaw/pitch/FOV reverses axes and can drift from the
        // actual camera orientation under view-bobbing and modified FOV.
        Matrix4f view = CombatantWorldMatrices.isValid()
                ? CombatantWorldMatrices.positionMatrix() : null;
        Matrix4f projection = CombatantWorldMatrices.isValid()
                ? CombatantWorldMatrices.renderProjectionMatrix() : null;
        if (view == null) view = new Matrix4f(camera.viewRotationMatrix);
        if (projection == null) projection = new Matrix4f(camera.projectionMatrix);

        Matrix4f previousProjection = MeshRenderer.projection();
        boolean previousRendering3D = RenderState.rendering3D;
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            RenderState.rendering3D = false;
            RenderSystem.setShaderFog(fog);
            modelView.identity();
            MeshRenderer.setProjection(new Matrix4f());
            Vec3 position = CombatantWorldMatrices.cameraPosition();
            float x = position == null ? 0f : (float) (position.x % 8192.0);
            float y = position == null ? 80f : (float) position.y;
            float z = position == null ? 0f : (float) (position.z % 8192.0);
            Minecraft mc = Minecraft.getInstance();
            float time = (float) (DreamSkyClock.seconds() % 20000.0);
            float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            float rain = mc.level == null ? 0f : mc.level.getRainLevel(partial);
            float thunder = mc.level == null ? 0f : mc.level.getThunderLevel(partial);
            WorldTweaks worldTweaks = Modules.get(WorldTweaks.class);
            float fogStrength = .15f;
            if (visual.isDreamWorldTweaksPaletteSelected() && worldTweaks != null) {
                if (worldTweaks.isFogModifyEnabled()) fogStrength = .72f;
                else if (worldTweaks.disableOverworldFog()) fogStrength = 0f;
            }
            ReimaginedVisual.SkyboxMode mode = visual.skyboxMode();
            boolean blackHole = mode == ReimaginedVisual.SkyboxMode.BLACK_HOLE;
            boolean suppressWaterMedium = combatant.client.render.fog.FogControlPolicy.suppressWaterSkyMedium(
                    camera.fogType, worldTweaks != null && worldTweaks.isFogControlEnabled(),
                    worldTweaks != null && worldTweaks.disableWaterFog());
            float mediumAttenuation = SkyRenderPolicy.waterSkyAttenuation(camera.fogType,
                    camera.fogData != null ? camera.fogData.skyEnd : Float.NaN, suppressWaterMedium);
            float mediumRed;
            float mediumGreen;
            float mediumBlue;
            if (camera.fogData != null && camera.fogData.color != null) {
                mediumRed = SceneColor.srgbToLinear(camera.fogData.color.x);
                mediumGreen = SceneColor.srgbToLinear(camera.fogData.color.y);
                mediumBlue = SceneColor.srgbToLinear(camera.fogData.color.z);
            } else {
                mediumRed = SceneColor.srgbToLinear(sky.skyColor.x());
                mediumGreen = SceneColor.srgbToLinear(sky.skyColor.y());
                mediumBlue = SceneColor.srgbToLinear(sky.skyColor.z());
            }
            SkyboxShaderUniforms.update(
                    new Matrix4f(projection).invert(), new Matrix4f(view).invert(),
                    sky.skyColor.x(), sky.skyColor.y(), sky.skyColor.z(),
                    DreamSkyLighting.nightFactor(sky),
                    Math.max(1, framebuffer.width), Math.max(1, framebuffer.height),
                    sky.sunAngle, sky.moonAngle, sky.starAngle,
                    time, rain, fogStrength,
                    x, y, z,
                    visual.dreamCloudHeight(), visual.dreamCloudThickness(),
                    visual.dreamCloudCoverage(), visual.dreamCloudScale(),
                    DreamSkyLayout.starX(), DreamSkyLayout.starY(),
                    DreamSkyLayout.cloudX(), DreamSkyLayout.cloudZ(),
                    visual.areDreamFarCloudsEnabled(), visual.areDreamCirrusEnabled(),
                    visual.dreamCloudDensity(), visual.dreamSkyPalette(), thunder,
                    visual.isDreamAuroraEnabled() ? visual.dreamAuroraIntensity() : 0f,
                    visual.dreamAuroraSpeed(), mode.ordinal(), visual.ambienceSkyBrightness(),
                    visual.ambienceSkyTintMode(), visual.ambienceSkyPrimary(), visual.ambienceSkySecondary(),
                    mediumAttenuation, mediumRed, mediumGreen, mediumBlue);
            boolean hdrWorld = framebuffer.getColorTextureView().texture().getFormat()
                    == combatant.client.render.engine.hdr.SceneColor.FORMAT;
            combatant.client.util.logging.SkyTaaDiagnostics.skyRender(camera.fogType,
                    suppressWaterMedium, hdrWorld, mode.ordinal(),
                    worldTweaks != null && worldTweaks.isFogModifyEnabled(),
                    worldTweaks != null && worldTweaks.disableWaterFog());
            if (blackHole) {
                var transfer = mc.getTextureManager().getTexture(TextureStorage.BLACK_HOLE_TRANSFER);
                FullScreenRenderer.begin("Combatant Black Hole Sky")
                        .attachment(framebuffer)
                        .pipeline(hdrWorld ? EnvironmentPipelines.BLACK_HOLE_HDR : EnvironmentPipelines.BLACK_HOLE_SDR)
                        .uniform("SkyboxShader", SkyboxShaderUniforms.get())
                        .sampler("u_BlackHoleTransfer", transfer.getTextureView(),
                                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                        .end();
            } else {
                RenderTarget skyTarget = hdrWorld ? framebuffer : CombatantRenderSystem.resources().frameTransientHdr(
                        "dreamcore-sky-hdr", Math.max(1, framebuffer.width), Math.max(1, framebuffer.height),
                        false, "dreamcore-sky");
                FullScreenRenderer.begin("Combatant Dreamcore HDR Sky")
                        .attachment(skyTarget)
                        .pipeline(EnvironmentPipelines.WORLD_REIMAGINED_SKYBOX_HDR)
                        .uniform("Fog", fog)
                        .uniform("SkyboxShader", SkyboxShaderUniforms.get())
                        .end();
                if (!hdrWorld) {
                    FullScreenRenderer.begin("Combatant Dreamcore Sky Presentation")
                            .attachment(framebuffer)
                            .pipeline(EnvironmentPipelines.WORLD_REIMAGINED_SKY_PRESENT)
                            .sampler("u_SkyHDR", skyTarget.getColorTextureView(),
                                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR))
                            .end();
                }
            }
            return true;
        } finally {
            modelView.popMatrix();
            MeshRenderer.setProjection(previousProjection);
            RenderState.rendering3D = previousRendering3D;
        }
    }
}
