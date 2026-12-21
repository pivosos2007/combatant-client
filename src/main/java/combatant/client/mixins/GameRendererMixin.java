/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;
import combatant.client.features.module.modules.visuals.NoRender;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.addon.AddonRenderPipelineManager;
import combatant.client.api.v0.render.CombatantRenderStage;
import combatant.client.config.MainConfig;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.theme.ThemeShockwaveRenderer;
import combatant.client.features.gui.hud.nondraggable.impl.BetterButtons;
import combatant.client.features.gui.hud.nondraggable.impl.BetterTooltips;
import combatant.client.features.gui.preview.VisualPreviewRuntime;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.*;
import combatant.client.features.module.modules.visuals.MotionBlur;
import combatant.client.mixins.accessors.GameRendererAccessor;
import combatant.client.mixins.accessors.LocalPlayerAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.asset.model.render.ImportedAssetCompatibilityRenderer;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.debug.UiClipDebugScene;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.engine.depth.WorldSceneDepth;
import combatant.client.render.engine.msaa.MsaaWorldTarget;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.impl.TemporalAntiAliasingPass;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.UiBlurResources;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.temporal.TemporalJitterSequence;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.world.VanillaBeforeTranslucentPass;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.helpers.PlayerPoseCapture;
import combatant.client.render.iris.IrisCombatantFrameHooks;
import combatant.client.render.iris.IrisCompatibilityGuards;
import combatant.client.render.iris.IrisFinalizedSceneRenderer;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.render.iris.IrisSecondHandScene;
import combatant.client.render.sky.SkyRenderPolicy;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements IrisFinalizedSceneRenderer {
    @Unique
    private SubmitNodeStorage combatant$pendingChamsHandSnapshot;
    @Unique
    private boolean combatant$nativeIrisHandPrepared;

    @WrapMethod(method = "tick")
    private void combatant$clientViewTick(Operation<Void> original) {
        InventorySwap.INSTANCE.beginClientView();
        try {
            original.call();
        } finally {
            InventorySwap.INSTANCE.endClientView();
        }
    }

    @WrapMethod(method = "extract")
    private void combatant$clientViewExtract(DeltaTracker deltaTracker, boolean advanceGameTime, Operation<Void> original) {
        InventorySwap.INSTANCE.beginClientView();
        try {
            original.call(deltaTracker, advanceGameTime);
        } finally {
            InventorySwap.INSTANCE.endClientView();
        }
    }

    @WrapMethod(method = "render")
    private void combatant$clientViewRender(Operation<Void> original) {
        InventorySwap.INSTANCE.beginClientView();
        try {
            original.call();
        } finally {
            InventorySwap.INSTANCE.endClientView();
        }
    }

    @Inject(
            method = "render3dHud",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void combatant$renderIrisHandInSecondScene(CallbackInfo ci) {
        if (!IrisRuntime.isModLoaded()) return;
        IrisSecondHandScene.finalizeWorld();
        IrisCombatantFrameHooks.renderAfterIrisFinalization();
    }

    @Inject(method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
            at = @At("HEAD"))
    private void combatant$beginGpuHands(CameraRenderState cameraRenderState,
                                          PlayerRenderState playerRenderState,
                                          GpuTextureView depthTextureView, CallbackInfo ci) {
        combatant.client.features.playermodel.PlayerModelGpuRenderer.beginHands();
        if (!ClickGuiRenderer.suppressesBackgroundRendering() && !VisualPreviewRuntime.isActive()) {
            Chams chams = Modules.get(Chams.class);
            if (chams != null) chams.captureClearGlassScene();
        }
    }

    @Inject(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/joml/Matrix4fStack;popMatrix()Lorg/joml/Matrix4fStack;",
                    shift = At.Shift.BEFORE,
                    remap = false
            )
    )
    private void combatant$renderHandInFinalScene(CameraRenderState cameraRenderState,
                                                   PlayerRenderState playerRenderState,
                                                   GpuTextureView depthTextureView,
                                                   CallbackInfo ci,
                                                   @Local(ordinal = 0) PoseStack handPoseStack) {
        SubmitNodeStorage chamsSnapshot = combatant$pendingChamsHandSnapshot;
        combatant$pendingChamsHandSnapshot = null;
        // Vanilla render3dHud installs hudProjection before entering renderItemInHand.
        // The world projection includes Zoom / FOV effects and is NOT the hand projection.
        // Likewise depthTextureView can belong to the separate hud3DTarget when post FX
        // require consistent depth; never substitute the main framebuffer's depth here.
        if (minecraft != null && minecraft.gameRenderer != null && cameraRenderState != null) {
            var color = minecraft.gameRenderer.mainRenderTarget().getColorTextureView();
            if (color != null && depthTextureView != null) {
                Matrix4f handProjection = hudProjection.getMatrix(new Matrix4f());
                combatant.client.features.playermodel.PlayerModelGpuRenderer.renderHands(
                        color, depthTextureView, RenderSystem.getModelViewMatrixCopy(), handProjection);
                ImportedAssetCompatibilityRenderer.renderHand(
                        color, depthTextureView, handPoseStack.last().pose(), handProjection);
            }
        }

        Chams chams = Modules.get(Chams.class);
        if (!IrisRuntime.isShaderpackRendererActive()) {
            if (chams != null && chamsSnapshot != null) {
                chams.renderPreparedHandScene(chamsSnapshot);
            }
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.gameMode == null
                || cameraRenderState == null
                || cameraRenderState.isPanoramicMode
                || cameraRenderState.entityRenderState == null
                || cameraRenderState.entityRenderState.isSleeping
                || !client.options.getCameraType().isFirstPerson()
                || client.gameMode.getPlayerMode() == GameType.SPECTATOR) return;

        if (chams == null || !chams.isActive()) return;
        chams.renderIrisHandMask((GameRenderer) (Object) this, cameraRenderState,
                handPoseStack.last().pose(), cameraRenderState.cameraEntityPartialTicks);
    }

    @Unique
    private static final boolean COMBATANT_DEBUG_PRIMITIVE = false;
    @Unique
    private static final boolean COMBATANT_DEBUG_CLIP_SPACE = false;
    @Unique
    private static final long COMBATANT_DEBUG_INTERVAL_MS = 2000L;
    @Unique
    private static long COMBATANT_DEBUG_LAST_MS;
    @Unique
    private final PoseStack combatant$matrices = new PoseStack();
    @Unique
    private final PoseStack combatant$postMatrices = new PoseStack();
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private Camera mainCamera;
    @Shadow
    @Final
    private Projection hudProjection;
    @Shadow
    @Final
    private GameRenderState gameRenderState;
    @Shadow
    @Final
    private SubmitNodeStorage handAndScreenSubmitNodeStorage;
    @Unique
    private Renderer3D combatant$renderer;
    @Unique
    private Renderer3D combatant$depthRenderer;
    @Unique
    private Renderer3D combatant$postRenderer;
    @Unique
    private Renderer3D combatant$postDepthRenderer;

    @Unique
    private static void combatant$drawDebugCube(Renderer3D rdr,
                                                double x1, double y1, double z1,
                                                double x2, double y2, double z2) {
        rdr.line(x1, y1, z1, x2, y1, z1, 255, 0, 0, 255);
        rdr.line(x1, y2, z1, x2, y2, z1, 255, 0, 0, 255);
        rdr.line(x1, y1, z2, x2, y1, z2, 255, 0, 0, 255);
        rdr.line(x1, y2, z2, x2, y2, z2, 255, 0, 0, 255);

        rdr.line(x1, y1, z1, x1, y2, z1, 0, 255, 0, 255);
        rdr.line(x2, y1, z1, x2, y2, z1, 0, 255, 0, 255);
        rdr.line(x1, y1, z2, x1, y2, z2, 0, 255, 0, 255);
        rdr.line(x2, y1, z2, x2, y2, z2, 0, 255, 0, 255);

        rdr.line(x1, y1, z1, x1, y1, z2, 0, 0, 255, 255);
        rdr.line(x2, y1, z1, x2, y1, z2, 0, 0, 255, 255);
        rdr.line(x1, y2, z1, x1, y2, z2, 0, 0, 255, 255);
        rdr.line(x2, y2, z1, x2, y2, z2, 0, 0, 255, 255);
    }

    @Unique
    private static boolean isWorldTranslucent(FogType type) {
        return type == FogType.WATER
                || type == FogType.LAVA
                || type == FogType.POWDER_SNOW;
    }

    @Shadow
    protected abstract void bobView(CameraRenderState cameraRenderState, PoseStack matrices);

    @Shadow
    protected abstract void bobHurt(CameraRenderState cameraRenderState, PoseStack matrices);

    @Unique
    private static boolean combatant$needsResolvedMainDepth() {
        // World MSAA's main color gets resolved before post/late 3D rendering.
        // The matching depth must be resolved too, or all later world-depth tests
        // see the previous frame (or a cleared depth image) on the main target.
        if (MainConfig.get().getMsaa3dSamples() > 1) return true;
        if (MotionBlur.isActiveStatic() || MainConfig.get().isTaaRuntimeActive()) return true;
        ReimaginedVisual module = Modules.get(ReimaginedVisual.class);
        if (module == null) return false;
        if (module.needsResolvedMainDepthCapture()) return true;
        return MainConfig.get().getMsaa3dSamples() > 1 && module.isActive();
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void combatant$skipTickWithoutPlayer(CallbackInfo ci) {
        if (minecraft != null && minecraft.level != null && minecraft.player == null) {
            ci.cancel();
        }
    }

    @Inject(method = "extract(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void combatant$beginDeferred2DExtract(DeltaTracker tickCounter, boolean tick, CallbackInfo ci) {
        UiDeferredScheduler.beginExtractFrame();
    }

    @Inject(method = "extract(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("TAIL"))
    private void combatant$endDeferred2DExtract(DeltaTracker tickCounter, boolean tick, CallbackInfo ci) {
        // Vanilla passes shouldRenderLevel to Gui.extractRenderState to admit HUD extraction.
        if (UiDeferredScheduler.needsHudFallback(gameRenderState.shouldRenderLevel)) {
            combatant.client.render.engine.hud.HudRenderContributions.extractFallbackIfHudSkipped(minecraft, tickCounter);
        }
        UiDeferredScheduler.endExtractFrame();
    }

    @Redirect(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"
            )
    )
    private void combatant$viewModel$replaceHandBobbing(GameRenderer instance,
                                                        CameraRenderState cameraRenderState,
                                                        PoseStack matrices,
                                                        CameraRenderState originalCameraRenderState,
                                                        PlayerRenderState playerRenderState,
                                                        GpuTextureView depthTextureView) {
        float tickDelta = cameraRenderState.cameraEntityPartialTicks;
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel != null && viewModel.smoothRunLoweringEnabled()) {
            if (minecraft != null && minecraft.getCameraEntity() instanceof AbstractClientPlayer player) {
                float movement = player.avatarState().getInterpolatedBob(tickDelta);
                float yOffset = -Mth.clamp(movement, 0.0f, 1.0f) * viewModel.getSmoothRunLoweringAmount();
                if (Math.abs(yOffset) > 0.0001f) {
                    matrices.translate(0.0f, yOffset, 0.0f);
                }
            }
            return;
        }

        ((GameRendererAccessor) instance).invokeBobView(cameraRenderState, matrices);
    }

    @Inject(method = "extractCamera", at = @At("TAIL"))
    private void combatant$modifyAspect(DeltaTracker tickCounter, float tickDelta, CallbackInfo ci) {

        AspectRatio ar = Modules.get(AspectRatio.class);
        if (ar == null || !ar.isEnabled()) {
            return;
        }

        float mul = ar.getMultiplier();
        if (mul == 1.0f) {
            return;
        }

        Matrix4f m = gameRenderState.levelRenderState.cameraRenderState.projectionMatrix;
        if (m == null) return;

        // horizontal aspect stretch
        m.m00(m.m00() * mul);
    }

    @Inject(method = "extractCamera", at = @At("TAIL"))
    private void combatant$restoreSubmergedSky(DeltaTracker tracker, float tickDelta, CallbackInfo ci) {
        CameraRenderState camera = gameRenderState.levelRenderState.cameraRenderState;
        if (!camera.entityRenderState.doesMobEffectBlockSky
                || !(mainCamera.entity() instanceof LivingEntity living) || IrisRuntime.isModLoaded()) return;
        ReimaginedVisual visual = Modules.get(ReimaginedVisual.class);
        if (visual == null || !visual.isShaderSkyboxEnabled()
                || living.level().dimensionType().skybox() != DimensionType.Skybox.OVERWORLD) return;

        // Sodium 0.9.4 treats any submerged camera as blind during Camera.extractRenderState.
        // GameRenderer assigns the actual fog type only after that extraction.
        SkyRenderPolicy.restoreWaterSky(camera, living.hasEffect(MobEffects.BLINDNESS),
                living.hasEffect(MobEffects.DARKNESS));
    }

    @Inject(method = "extractCamera", at = @At("TAIL"))
    private void combatant$captureProjectionFor2DOverlays(DeltaTracker tickCounter, float tickDelta, CallbackInfo ci) {
        if (gameRenderState == null || gameRenderState.levelRenderState == null) return;
        CameraRenderState cameraRenderState = gameRenderState.levelRenderState.cameraRenderState;
        if (cameraRenderState == null || cameraRenderState.viewRotationMatrix == null || cameraRenderState.projectionMatrix == null) return;

        PoseStack effectMatrices = new PoseStack();
        Matrix4f renderProjection = combatant$buildWorldProjection(mainCamera.getFov(), effectMatrices, tickDelta);
        AspectRatio.applyToProjection(renderProjection);
        Matrix4f screenProjection = new Matrix4f(cameraRenderState.projectionMatrix);
        CombatantWorldMatrices.capture(
                cameraRenderState.viewRotationMatrix,
                renderProjection,
                screenProjection,
                cameraRenderState.pos != null ? cameraRenderState.pos : mainCamera.position()
        );
    }

    @Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void combatant$overrideWorldFramebuffer(CallbackInfoReturnable<com.mojang.blaze3d.pipeline.RenderTarget> cir) {
        com.mojang.blaze3d.pipeline.RenderTarget msaa = MsaaWorldTarget.getFramebufferOverride();
        if (msaa != null) {
            cir.setReturnValue(msaa);
        } else if (combatant.client.render.engine.hdr.HdrScene.active()) {
            cir.setReturnValue(combatant.client.render.engine.hdr.HdrScene.target());
        }
    }

    @Unique
    private void combatant$renderWorldEngine(DeltaTracker tickCounter) {
        {
            float tickDelta = tickCounter.getGameTimeDeltaPartialTick(true);
            float fov = mainCamera.getFov();
            Matrix4f capturedPosition = CombatantWorldMatrices.positionMatrix();
            Matrix4f capturedProjection = CombatantWorldMatrices.renderProjectionMatrix();
            boolean useCapturedMatrices = capturedPosition != null && capturedProjection != null;
            Matrix4f position = useCapturedMatrices
                    ? capturedPosition
                    : new Matrix4f().rotation(mainCamera.rotation().conjugate(new org.joml.Quaternionf()));
            RenderState.rendering3D = true;
            Vec3 capturedCameraPos = CombatantWorldMatrices.cameraPosition();
            RenderState.cameraPos = capturedCameraPos != null ? capturedCameraPos : mainCamera.position();
            RenderState.cameraRotation.set(mainCamera.rotation());
            RenderState.cameraYaw = mainCamera.yRot();
            RenderState.cameraPitch = mainCamera.xRot();
            RenderState.cameraLook = Vec3.directionFromRotation(RenderState.cameraPitch, RenderState.cameraYaw).normalize();
            RenderState.cameraSubmersion = mainCamera.getFluidInCamera();
            RenderState.worldTranslucent = isWorldTranslucent(RenderState.cameraSubmersion);
            RenderState.frustum = mainCamera != null
                    ? mainCamera.getCapturedFrustum()
                    : null;

            if (COMBATANT_DEBUG_CLIP_SPACE) {
                var mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
                mv.pushMatrix();
                mv.identity();

                MeshRenderer.setProjection(new Matrix4f().identity());
                RenderState.rendering3D = false;

                if (combatant$renderer == null) {
                    combatant$renderer = new Renderer3D(
                            WorldRenderPipelines.WORLD_COLORED_LINES,
                            WorldRenderPipelines.WORLD_COLORED
                    );
                }

                combatant$renderer.begin();

                // Clip-space square + diagonals (NDC)
                combatant$renderer.line(-0.8, -0.8, 0.0, 0.8, -0.8, 0.0, 255, 0, 0, 255);
                combatant$renderer.line(0.8, -0.8, 0.0, 0.8, 0.8, 0.0, 0, 255, 0, 255);
                combatant$renderer.line(0.8, 0.8, 0.0, -0.8, 0.8, 0.0, 0, 0, 255, 255);
                combatant$renderer.line(-0.8, 0.8, 0.0, -0.8, -0.8, 0.0, 255, 255, 0, 255);
                combatant$renderer.line(-0.8, -0.8, 0.0, 0.8, 0.8, 0.0, 255, 0, 255, 255);
                combatant$renderer.line(0.8, -0.8, 0.0, -0.8, 0.8, 0.0, 0, 255, 255, 255);

                combatant$renderer.render(new PoseStack());

                mv.popMatrix();
                RenderState.rendering3D = false;
                return;
            }

            if (combatant$renderer == null) {
                combatant$renderer = new Renderer3D(
                        WorldRenderPipelines.WORLD_COLORED_LINES,
                        WorldRenderPipelines.WORLD_COLORED
                );
            }

            if (combatant$depthRenderer == null) {
                combatant$depthRenderer = new Renderer3D(
                        WorldRenderPipelines.WORLD_COLORED_LINES_DEPTH,
                        WorldRenderPipelines.WORLD_COLORED_DEPTH
                );
            }

            var mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
            mv.pushMatrix();
            if (IrisCombatantFrameHooks.isRenderingAfterIrisFinalization()) {
                mv.identity();
            }
            mv.mul(position);
            combatant$matrices.pushPose();
            Matrix4f projection = useCapturedMatrices
                    ? capturedProjection
                    : combatant$buildWorldProjection(fov, combatant$matrices, tickDelta);
            MeshRenderer.setProjection(projection);
            CombatantRenderSystem.beginFrame(
                    tickDelta,
                    tickCounter.getGameTimeDeltaTicks(),
                    tickCounter.getRealtimeDeltaTicks(),
                    projection,
                    new Matrix4f(mv)
            );
            RenderTarget worldTarget = minecraft != null && minecraft.gameRenderer != null
                    ? minecraft.gameRenderer.mainRenderTarget()
                    : null;
            try (RenderPhaseScope combatant$beforeTranslucentPhase = CombatantRenderSystem.phase(RenderPhase.WORLD_BEFORE_TRANSLUCENT)) {
                RenderState.worldProjection.set(projection);
                RenderState.frustum = new Frustum(position, projection);
                RenderState.frustum.prepare(RenderState.cameraPos.x, RenderState.cameraPos.y, RenderState.cameraPos.z);

                if (!useCapturedMatrices) {
                    Matrix4f inverseBob = new Matrix4f(combatant$matrices.last().pose()).invert();
                    mv.mul(inverseBob);
                }

                ImportedAssetCompatibilityRenderer.renderWorldEntities(worldTarget);
                // PlayerModel is flushed at LevelRenderer's opaque/translucency boundary,
                // before world depth is copied for water. Rendering it here was too late
                // and would duplicate the same model with an unrelated world transform.
                SeeInvisiblesVisualDepth.begin(worldTarget);

                combatant$renderer.begin();
                combatant$depthRenderer.begin();

                if (COMBATANT_DEBUG_PRIMITIVE) {
                    Vec3 camPos = mainCamera.position();
                    float yaw = mainCamera.yRot() * ((float) Math.PI / 180.0f);
                    float pitch = mainCamera.xRot() * ((float) Math.PI / 180.0f);
                    Vec3 forward = new Vec3(
                            -Mth.sin(yaw) * Mth.cos(pitch),
                            -Mth.sin(pitch),
                            Mth.cos(yaw) * Mth.cos(pitch)
                    );

                    Vec3 center = camPos.add(forward.scale(3.0));
                    double r = 0.5;
                    double x1 = center.x - r, x2 = center.x + r;
                    double y1 = center.y - r, y2 = center.y + r;
                    double z1 = center.z - r, z2 = center.z + r;
                    double ox1 = -1.0, oy1 = -1.0, oz1 = -1.0;
                    double ox2 = 1.0, oy2 = 1.0, oz2 = 1.0;

                    // Wire cube (no depth) and depth variant
                    Renderer3D[] targets = new Renderer3D[]{combatant$renderer, combatant$depthRenderer};
                    for (Renderer3D rdr : targets) {
                        combatant$drawDebugCube(rdr, x1, y1, z1, x2, y2, z2);
                        combatant$drawDebugCube(rdr, ox1, oy1, oz1, ox2, oy2, oz2);
                    }

                    long now = System.currentTimeMillis();
                    if (now - COMBATANT_DEBUG_LAST_MS >= COMBATANT_DEBUG_INTERVAL_MS) {
                        COMBATANT_DEBUG_LAST_MS = now;
                        Matrix4f mvMat = com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrixCopy();
                        DebugLog.renderThread(
                                "[Combatant] Debug diag: cam=" + camPos
                                        + " proj=[" + projection.m00() + "," + projection.m11() + "," + projection.m22() + "," + projection.m33() + "]"
                                        + " mv=[" + mvMat.m30() + "," + mvMat.m31() + "," + mvMat.m32() + "]"
                        );
                    }
                }

                if (VanillaBeforeTranslucentPass.rendered()) {
                    // This contains only PRE_DEPTH, ENTITY_ONLY and depth-disabled
                    // commands: the rest already participated in vanilla OIT.
                    VanillaBeforeTranslucentPass.flushDeferredBefore(combatant$matrices, worldTarget);
                } else {
                    WorldRenderContributions.renderTerrain(combatant$renderer, combatant$depthRenderer, tickDelta);
                    AddonRenderPipelineManager.render3D(CombatantRenderStage.WORLD_BEFORE_TRANSLUCENT,
                            combatant$renderer, combatant$depthRenderer, combatant$matrices, tickDelta);
                }

                combatant$renderer.render(combatant$matrices);
                combatant$depthRenderer.render(combatant$matrices);
            }

            // Start a new batch for END_MAIN so overlays render above grass.
            combatant$renderer.begin();
            combatant$depthRenderer.begin();

            try (RenderPhaseScope combatant$afterTranslucentPhase = CombatantRenderSystem.phase(RenderPhase.WORLD_AFTER_TRANSLUCENT)) {
                if (VanillaBeforeTranslucentPass.rendered()) {
                    VanillaBeforeTranslucentPass.flushDeferredEnd(combatant$matrices, worldTarget);
                } else {
                    WorldRenderContributions.render(combatant$renderer, combatant$depthRenderer, tickDelta);
                    AddonRenderPipelineManager.render3D(CombatantRenderStage.WORLD_END_MAIN,
                            combatant$renderer, combatant$depthRenderer, combatant$matrices, tickDelta);
                }

                // Keep world billboards in the same END_MAIN world stage, but record them
                // after ordinary translucent effects/particles. Billboard primitives use
                // DepthMode.NONE, so the final ordering is deterministic without moving
                // them into a HUD/post-process layer.
                WorldRenderContributions.renderBillboards(
                        combatant$renderer, combatant$depthRenderer, tickDelta);

                combatant$renderer.render(combatant$matrices);
                combatant$depthRenderer.render(combatant$matrices);
            }
            SeeInvisiblesVisualDepth.end();
            combatant$matrices.popPose();
            mv.popMatrix();
            RenderState.rendering3D = false;
        }
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void combatant$beginWorldMsaa(CallbackInfo ci) {
        PreTranslucentDepth.reset();
        WorldSceneDepth.reset();
        SeeInvisiblesVisualDepth.reset();
        VanillaBeforeTranslucentPass.reset();
        combatant.client.render.engine.world.EarlyShockwavePass.reset();
        CombatantWorldMatrices.reset();
        boolean worldSuppressed = ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive();
        PlayerPoseCapture.beginWorldFrame(worldSuppressed ? null : minecraft.level);
        if (worldSuppressed) {
            // The preview renders to the main scene color. Do not keep the last
            // world's MSAA override alive when world rendering is suppressed.
            MsaaWorldTarget.shutdown(minecraft);
            return;
        }
        if (IrisRuntime.isModLoaded()) {
            IrisCombatantFrameHooks.beginRenderLevel(minecraft.getDeltaTracker());
        }
        int samples = MainConfig.get().getMsaa3dSamples();
        // Subsequent 3D/world overlays and depth-based post effects must see
        // the depth that was rendered into MSAA, even without a capture module.
        MsaaWorldTarget.begin(minecraft, samples, true);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void combatant$endIrisFrameHooks(CallbackInfo ci) {
        PlayerPoseCapture.endWorldFrame();
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) return;
        if (IrisRuntime.isModLoaded()) {
            IrisCombatantFrameHooks.endRenderLevel(minecraft.getDeltaTracker());
        }
    }

    @Redirect(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V"
            )
    )
    private void combatant$skipWorldForVisualPreview(LevelRenderer renderer,
                                                      GraphicsResourceAllocator resources,
                                                      boolean renderBlockOutline,
                                                      CameraRenderState camera,
                                                      GpuBufferSlice fog,
                                                      Vector4f clearColor,
                                                      boolean renderSky,
                                                      boolean renderTerrain) {
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) return;
        renderer.render(resources, renderBlockOutline, camera, fog, clearColor, renderSky, renderTerrain);
        // This is the completed world, before the hand stage can clear its depth.
        // Preserve the framegraph snapshot; only supply a missing main-world capture.
        if (!IrisRuntime.isShaderpackRendererActive() && combatant$needsResolvedMainDepth()) {
            WorldSceneDepth.captureResolvedMain(minecraft.gameRenderer.mainRenderTarget());
        }
        // A PRE_DEPTH snapshot taken here would be AFTER translucent rendering.
        // If the early opaque capture failed, do not replace it with final-world depth.
        if (!IrisRuntime.isShaderpackRendererActive() && !PreTranslucentDepth.hasCapturedThisFrame()) {
            DebugLog.warnOnChange("pretranslucent-depth.no-opaque-snapshot", "vanilla-world",
                    "[PreTranslucentDepth] no opaque depth snapshot: vanilla capture hook missing or failed");
        }
    }

    @WrapOperation(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            )
    )
    private GpuBufferSlice combatant$captureFullWorldMatrices(ProjectionMatrixBuffer instance,
                                                               Matrix4f renderProjectionMatrix,
                                                               Operation<GpuBufferSlice> original) {
        if (renderProjectionMatrix != null
                && gameRenderState != null
                && gameRenderState.levelRenderState != null
                && gameRenderState.levelRenderState.cameraRenderState != null
                && gameRenderState.levelRenderState.cameraRenderState.viewRotationMatrix != null
                && gameRenderState.levelRenderState.cameraRenderState.projectionMatrix != null) {
            CameraRenderState cameraRenderState = gameRenderState.levelRenderState.cameraRenderState;
            Vec3 cameraPosition = cameraRenderState.pos != null ? cameraRenderState.pos : mainCamera.position();

            // Open/refresh the Combatant frame first so the jitter sample is keyed to the canonical
            // frame id. The second beginFrame call below only refreshes CameraContext; it never
            // advances frameId while the frame is already open.
            DeltaTracker tickCounter = minecraft.getDeltaTracker();
            float tickProgress = tickCounter != null
                    ? tickCounter.getGameTimeDeltaPartialTick(true) : RenderState.tickProgress;
            float frameDeltaTicks = tickCounter != null
                    ? tickCounter.getGameTimeDeltaTicks() : RenderState.frameDeltaTicks;
            float fixedDeltaTicks = tickCounter != null
                    ? tickCounter.getRealtimeDeltaTicks() : RenderState.fixedDeltaTicks;
            var frame = CombatantRenderSystem.beginFrame(
                    tickProgress,
                    frameDeltaTicks,
                    fixedDeltaTicks,
                    renderProjectionMatrix,
                    new Matrix4f(cameraRenderState.viewRotationMatrix)
            );

            Matrix4f unjitteredProjection = new Matrix4f(renderProjectionMatrix);
            org.joml.Vector2f jitter = new org.joml.Vector2f();
            Matrix4f effectiveProjection = unjitteredProjection;
            if (TemporalAntiAliasingPass.shouldJitter()) {
                int width = minecraft != null && minecraft.gameRenderer.mainRenderTarget() != null
                        ? Math.max(1, minecraft.gameRenderer.mainRenderTarget().width) : 1;
                int height = minecraft != null && minecraft.gameRenderer.mainRenderTarget() != null
                        ? Math.max(1, minecraft.gameRenderer.mainRenderTarget().height) : 1;
                jitter = TemporalJitterSequence.sample(frame.frameId());
                effectiveProjection = TemporalJitterSequence.apply(unjitteredProjection, jitter, width, height);
            }

            CombatantWorldMatrices.capture(
                    cameraRenderState.viewRotationMatrix,
                    effectiveProjection,
                    unjitteredProjection,
                    cameraRenderState.projectionMatrix,
                    jitter,
                    cameraPosition
            );
            CombatantRenderSystem.refreshPrimarySceneView();
            return original.call(instance, effectiveProjection);
        }
        return original.call(instance, renderProjectionMatrix);
    }

    @Inject(
            method = "render3dHud",
            at = @At(
                    value = "INVOKE_STRING",
                    target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
                    args = "ldc=hand",
                    shift = At.Shift.AFTER
            )
    )
    private void combatant$postProcess(CallbackInfo ci) {
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) return;
        if (IrisRuntime.isShaderpackRendererActive()
                && IrisCompatibilityGuards.deferIrisFinalizationForSecondHandScene()) {
            return;
        }
        combatant$renderPreHandPostProcess(minecraft.getDeltaTracker());
    }

    @Unique
    private void combatant$renderPreHandPostProcess(DeltaTracker tickCounter) {
        {
            if (minecraft != null) {
                // World depth was captured before entering the hand stage. Resolving
                // color/depth here must not overwrite that snapshot.
                MsaaWorldTarget.resolveToMain(minecraft);
            }
            try (RenderPhaseScope combatant$postPreHandPhase = CombatantRenderSystem.phase(RenderPhase.WORLD_POST_PRE_HAND)) {
                float postTickDelta = tickCounter.getGameTimeDeltaPartialTick(true);
                if (combatant$prepareWorldPostMaskState()) {
                    WorldRenderContributions.prepareWorldEffects(postTickDelta);
                }
                PostProcessManager.renderAll(PostProcessPass.Phase.PRE_HAND,
                        postTickDelta);
                combatant$renderCombatantWorldAfterPreHandPostProcess(tickCounter);
            }
        }
    }

    @Unique
    private boolean combatant$prepareWorldPostMaskState() {
        Matrix4f capturedPosition = CombatantWorldMatrices.positionMatrix();
        Matrix4f capturedProjection = CombatantWorldMatrices.renderProjectionMatrix();
        if (capturedProjection == null || mainCamera == null) return false;

        Vec3 capturedCameraPos = CombatantWorldMatrices.cameraPosition();
        Vec3 cameraPos = capturedCameraPos != null ? capturedCameraPos : mainCamera.position();
        RenderState.cameraPos = cameraPos;
        RenderState.cameraRotation.set(mainCamera.rotation());
        RenderState.cameraYaw = mainCamera.yRot();
        RenderState.cameraPitch = mainCamera.xRot();
        RenderState.worldProjection.set(capturedProjection);

        Matrix4f position = capturedPosition != null
                ? capturedPosition
                : new Matrix4f().rotation(mainCamera.rotation().conjugate(new org.joml.Quaternionf()));
        RenderState.frustum = new Frustum(position, capturedProjection);
        RenderState.frustum.prepare(cameraPos.x, cameraPos.y, cameraPos.z);
        return true;
    }

    @Unique
    private void combatant$renderCombatantWorldAfterPreHandPostProcess(DeltaTracker tickCounter) {
        if (minecraft == null) {
            combatant$renderWorldEngine(tickCounter);
            combatant$renderPostProcessWorld(tickCounter);
            return;
        }

        {
            int samples = MainConfig.get().getMsaa3dSamples();
            if (WorldRenderContributions.requiresEntityOnlyDepthCapture() || combatant.client.render.engine.depth.SeeInvisiblesVisualDepth.needsSingleSampleTarget()) {
                samples = 1;
            }
            MsaaWorldTarget.begin(minecraft, samples, false, true);
            try {
                combatant$renderWorldEngine(tickCounter);
                combatant$renderPostProcessWorld(tickCounter);
            } finally {
                MsaaWorldTarget.resolveToMain(minecraft);
            }
        }
    }

    @Override
    public void combatant$renderAfterIrisFinalization(DeltaTracker tickCounter) {
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) return;
        combatant$renderPreHandPostProcess(tickCounter);
    }

    @Inject(
            method = "render3dHud",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void combatant$postProcessAfterHand(CallbackInfo ci) {
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) return;
        DeltaTracker tickCounter = minecraft.getDeltaTracker();
        if (minecraft != null) {
            MsaaWorldTarget.resolveToMain(minecraft);
        }
        try (RenderPhaseScope combatant$postHandPhase = CombatantRenderSystem.phase(RenderPhase.WORLD_POST_HAND)) {
            PostProcessManager.renderAll(PostProcessPass.Phase.POST_HAND,
                    tickCounter.getGameTimeDeltaPartialTick(true));
        }
    }

    @Unique
    private void combatant$renderPostProcessWorld(DeltaTracker tickCounter) {
        {
            float tickDelta = tickCounter.getGameTimeDeltaPartialTick(true);
            float fov = mainCamera.getFov();
            Matrix4f capturedPosition = CombatantWorldMatrices.positionMatrix();
            Matrix4f capturedProjection = CombatantWorldMatrices.renderProjectionMatrix();
            boolean useCapturedMatrices = capturedPosition != null && capturedProjection != null;
            Matrix4f position = useCapturedMatrices
                    ? capturedPosition
                    : new Matrix4f().rotation(mainCamera.rotation().conjugate(new org.joml.Quaternionf()));

            RenderState.rendering3D = true;
            Vec3 capturedCameraPos = CombatantWorldMatrices.cameraPosition();
            RenderState.cameraPos = capturedCameraPos != null ? capturedCameraPos : mainCamera.position();
            RenderState.cameraRotation.set(mainCamera.rotation());
            RenderState.cameraYaw = mainCamera.yRot();
            RenderState.cameraPitch = mainCamera.xRot();

            if (combatant$postRenderer == null) {
                combatant$postRenderer = new Renderer3D(
                        WorldRenderPipelines.WORLD_COLORED_LINES,
                        WorldRenderPipelines.WORLD_COLORED
                );
            }

            if (combatant$postDepthRenderer == null) {
                combatant$postDepthRenderer = new Renderer3D(
                        WorldRenderPipelines.WORLD_COLORED_LINES_DEPTH,
                        WorldRenderPipelines.WORLD_COLORED_DEPTH
                );
            }

            var mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
            mv.pushMatrix();
            if (IrisCombatantFrameHooks.isRenderingAfterIrisFinalization()) {
                mv.identity();
            }
            mv.mul(position);
            combatant$postMatrices.pushPose();
            Matrix4f projection = useCapturedMatrices
                    ? capturedProjection
                    : combatant$buildWorldProjection(fov, combatant$postMatrices, tickDelta);
            MeshRenderer.setProjection(projection);
            CombatantRenderSystem.beginFrame(
                    tickDelta,
                    tickCounter.getGameTimeDeltaTicks(),
                    tickCounter.getRealtimeDeltaTicks(),
                    projection,
                    new Matrix4f(mv)
            );
            try (RenderPhaseScope combatant$postWorldPhase = CombatantRenderSystem.phase(RenderPhase.WORLD_POST_PRE_HAND)) {
                RenderState.worldProjection.set(projection);
                RenderState.frustum = new Frustum(position, projection);
                RenderState.frustum.prepare(RenderState.cameraPos.x, RenderState.cameraPos.y, RenderState.cameraPos.z);

                if (!useCapturedMatrices) {
                    Matrix4f inverseBob = new Matrix4f(combatant$postMatrices.last().pose()).invert();
                    mv.mul(inverseBob);
                }

                combatant$postRenderer.begin();
                combatant$postDepthRenderer.begin();

                WorldRenderContributions.renderOverlays(combatant$postRenderer, combatant$postDepthRenderer, tickDelta);
                AddonRenderPipelineManager.render3D(CombatantRenderStage.WORLD_POST_PROCESS,
                        combatant$postRenderer, combatant$postDepthRenderer, combatant$postMatrices, tickDelta);

                combatant$postRenderer.render(combatant$postMatrices);
                combatant$postDepthRenderer.render(combatant$postMatrices);
            }
            combatant$postMatrices.popPose();
            mv.popMatrix();
            RenderState.rendering3D = false;
        }
    }

    @Unique
    private Matrix4f combatant$buildWorldProjection(float fov, PoseStack viewEffectMatrices, float tickDelta) {
        CameraRenderState cameraRenderState = new CameraRenderState();
        mainCamera.extractRenderState(cameraRenderState, minecraft.getDeltaTracker());
        Matrix4f projection = new Matrix4f(cameraRenderState.projectionMatrix);
        combatant$applyViewEffectMatrices(viewEffectMatrices, tickDelta);
        projection.mul(viewEffectMatrices.last().pose());
        combatant$applyNauseaProjection(projection, tickDelta);
        return projection;
    }

    @Unique
    private void combatant$applyViewEffectMatrices(PoseStack matrices, float cameraTickProgress) {
        NoRender noRender = Modules.get(NoRender.class);
        CameraRenderState cameraRenderState = new CameraRenderState();
        mainCamera.extractRenderState(cameraRenderState, minecraft.getDeltaTracker());
        if (noRender == null || !noRender.off(NoRender.OPTION_CAMERA_SHAKE)) {
            bobHurt(cameraRenderState, matrices);
        }

        Freecam freecam = Modules.get(Freecam.class);
        boolean freecamEnabled = freecam != null && freecam.isCameraActive();
        if (minecraft.options.bobView().get()
                && !freecamEnabled
                && (noRender == null || !noRender.off(NoRender.OPTION_VIEW_BOB))) {
            bobView(cameraRenderState, matrices);
        }
    }

    @Unique
    private void combatant$applyNauseaProjection(Matrix4f projection, float tickDelta) {
        LocalPlayer player = minecraft.player;
        if (player == null) return;

        float distortionScale = minecraft.options.screenEffectScale().get().floatValue();
        if (distortionScale <= 0.0f) return;

        float nauseaIntensity = 0.0f;
        if (player instanceof LocalPlayerAccessor accessor) {
            nauseaIntensity = Mth.lerp(
                    tickDelta,
                    accessor.combatant$getLastNauseaIntensity(),
                    accessor.combatant$getNauseaIntensity()
            );
        }

        float nauseaEffect = player.getEffectBlendFactor(MobEffects.NAUSEA, tickDelta);
        float strength = Math.max(nauseaIntensity, nauseaEffect) * (distortionScale * distortionScale);
        if (strength <= 0.0f) return;

        float scale = 5.0f / (strength * strength + 5.0f) - strength * 0.04f;
        scale *= scale;
        Vector3f axis = new Vector3f(0.0f, Mth.SQRT_OF_TWO / 2.0f, Mth.SQRT_OF_TWO / 2.0f);
        float angle = player.getSpinningEffectAngle(tickDelta) * Mth.DEG_TO_RAD;
        projection.rotate(angle, axis);
        projection.scale(1.0f / scale, 1.0f, 1.0f);
        projection.rotate(-angle, axis);
    }

    @Inject(method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V", at = @At("HEAD"), cancellable = true)
    private void freecam$hand(CameraRenderState cameraRenderState, PlayerRenderState playerRenderState, GpuTextureView depthTextureView, CallbackInfo ci) {
        combatant$pendingChamsHandSnapshot = null;
        combatant$nativeIrisHandPrepared = false;
        if (ClickGuiRenderer.suppressesBackgroundRendering() || VisualPreviewRuntime.isActive()) {
            ci.cancel();
            return;
        }
        Freecam fc = Modules.get(Freecam.class);
        if (fc != null && fc.isCameraActive() && !fc.renderHand()) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
            )
    )
    private FeatureRenderDispatcher.PreparedFrame combatant$prepareHandFrame(
            FeatureRenderDispatcher dispatcher,
            SubmitNodeStorage storage,
            Operation<FeatureRenderDispatcher.PreparedFrame> original,
            CameraRenderState cameraRenderState,
            PlayerRenderState playerRenderState,
            GpuTextureView depthTextureView,
            @Local(ordinal = 0) PoseStack handPoseStack) {
        combatant$nativeIrisHandPrepared = IrisCompatibilityGuards.suppressIrisHandRendering()
                && IrisRuntime.submitNativeHandScene(
                        cameraRenderState.cameraEntityPartialTicks, handPoseStack, storage);

        Chams module = Modules.get(Chams.class);
        combatant$pendingChamsHandSnapshot = module != null
                ? module.snapshotPreparedHandScene(storage)
                : null;
        return original.call(dispatcher, storage);
    }

    @WrapOperation(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V"
            )
    )
    private void combatant$renderPreparedHandFrame(RenderPass renderPass,
                                                   FeatureRenderDispatcher.PreparedFrame frame,
                                                   Operation<Void> original) {
        boolean nativeIrisHand = combatant$nativeIrisHandPrepared;
        combatant$nativeIrisHandPrepared = false;
        if (nativeIrisHand) {
            IrisRuntime.runWithNativeShaderBypass(() -> original.call(renderPass, frame));
        } else {
            original.call(renderPass, frame);
        }
    }

    @Inject(method = "render()V", at = @At("TAIL"))
    private void combatant$flushQueuedButtons(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && ClientScreen.current() != null) {
            if (BetterButtons.hasPending()) {
                BetterButtons.flush();
            }
            BetterTooltips.renderTooltipWithContext(BetterButtons.getLastContext());
        }

        UiDeferredScheduler.drain(UiLayer.SCREEN_ABSOLUTE_TOP);
        if (mc != null && mc.gameRenderer != null) {
            ThemeShockwaveRenderer.render(mc.gameRenderer.mainRenderTarget());
        }
    }

    @Inject(
            method = "render()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void combatant$captureWorldForHudGlass(CallbackInfo ci) {
        if (!combatant.client.runtime.RuntimeGate.canRunRender()) {
            return;
        }
        UiDeferredScheduler.prepareDeferredUiItems();
        UiBlurResources.captureWorldSource();
        if (AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.SCREEN_BEFORE_VANILLA_GUI)) {
            float tickDelta = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            CombatantRenderSystem.ui().drawContext().beginLayer();
            AddonRenderPipelineManager.render2D(CombatantRenderStage.SCREEN_BEFORE_VANILLA_GUI,
                    null, CombatantRenderSystem.ui().drawContext(), TextRenderer.get(), null, tickDelta);
            CombatantRenderSystem.ui().drawContext().endLayer();
        }
        UiDeferredScheduler.drain(UiLayer.BEFORE_VANILLA_GUI);
        combatant$drainHudLayersBelowScreenGui();
    }

    /**
     * Gui.extractRenderState() extracts vanilla HUD first and the current Screen after it.
     * Normal gameplay keeps Combatant HUD spliced into that HUD order through HudDeferredGuiElement
     * markers. When a real Screen is open, however, the screen must remain the top GUI owner:
     * HUD/world overlaysare drained before GuiRenderer.render(),
     * preserving their internal order while keeping container/inventory GUI above them.
     * Explicit SCREEN_TOP/AFTER_VANILLA_GUI overlays (Dynamic Island, ClickGui top layer, etc.) are
     * not drained here.
     */
    @Unique
    private static void combatant$drainHudLayersBelowScreenGui() {
        if (ClientScreen.current() == null) {
            return;
        }
        combatant$drainAllHudLayers();
    }

    @Unique
    private static void combatant$drainAllHudLayers() {
        UiDeferredScheduler.drain(UiLayer.HUD_FIRST);
        UiDeferredScheduler.drain(UiLayer.HUD_BEFORE_MISC_OVERLAYS);
        UiDeferredScheduler.drain(UiLayer.HUD_AFTER_MISC_OVERLAYS);
        UiDeferredScheduler.drain(UiLayer.HUD_AFTER_BOSS_BAR);
        UiDeferredScheduler.drain(UiLayer.HUD_BEFORE_DEMO_TIMER);
        UiDeferredScheduler.drain(UiLayer.HUD_BEFORE_CHAT);
        UiDeferredScheduler.drain(UiLayer.HUD_AFTER_SUBTITLES);
        UiDeferredScheduler.drain(UiLayer.HUD_LAST);
    }

    @Inject(
            method = "render()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V",
                    shift = At.Shift.AFTER
            )
    )
    private void combatant$debug2dImmediateAfterGui(CallbackInfo ci) {
        if (UiDeferredScheduler.needsHudFallback(gameRenderState.shouldRenderLevel)) {
            combatant$drainAllHudLayers();
        }
        UiDeferredScheduler.drain(UiLayer.AFTER_VANILLA_GUI);
        if (AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.SCREEN_AFTER_VANILLA_GUI)) {
            float tickDelta = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            CombatantRenderSystem.ui().drawContext().beginLayer();
            AddonRenderPipelineManager.render2D(CombatantRenderStage.SCREEN_AFTER_VANILLA_GUI,
                    null, CombatantRenderSystem.ui().drawContext(), TextRenderer.get(), null, tickDelta);
            CombatantRenderSystem.ui().drawContext().endLayer();
        }
        UiClipDebugScene.renderAfterGui();
    }

@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void combatant$disableHurtCamera(CameraRenderState cameraRenderState, PoseStack matrices, CallbackInfo ci) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.off(NoRender.OPTION_CAMERA_SHAKE)) {
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void combatant$disableViewBobbing(CameraRenderState cameraRenderState, PoseStack matrices, CallbackInfo ci) {
        Freecam freecam = Modules.get(Freecam.class);
        if (freecam != null && freecam.isCameraActive()) {
            ci.cancel();
            return;
        }

        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.off(NoRender.OPTION_VIEW_BOB)) {
            ci.cancel();
        }
    }
}
