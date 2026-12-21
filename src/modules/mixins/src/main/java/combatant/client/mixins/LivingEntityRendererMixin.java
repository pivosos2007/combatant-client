/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import combatant.client.runtime.error.FailureIsolation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.util.screen.ClientScreen;
import combatant.client.features.playeranimator.PlayerRigRenderContext;
import combatant.client.features.playeranimator.PlayerRigRenderState;
import combatant.client.render.helpers.PlayerPoseCapture;
import combatant.client.features.playeranimator.render.PlayerRigCpuRenderer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NameTags;
import combatant.client.features.module.modules.visuals.KillEffect;
import combatant.client.render.effects.collapse.ModelCollapseCapture;
import combatant.client.features.playermodel.PlayerModelRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Unique;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.features.module.modules.visuals.SeeInvisibles;
import combatant.client.render.ViewObstructionFadeContext;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.ViewObstructionFadeState;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState> extends EntityRenderer<T, S> {
    protected LivingEntityRendererMixin(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Shadow
    public abstract Identifier getTextureLocation(S state);

    @Inject(
            method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$hideVanillaLabels(T entity, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof Player)) {
            return;
        }

        NameTags nameTags = Modules.get(NameTags.class);
        NoRender noRender = Modules.get(NoRender.class);
        if ((nameTags != null && nameTags.isEnabled())
                || (noRender != null && noRender.offEntity(NoRender.OPTION_PLAYER_NAME_TAGS))) {
            cir.setReturnValue(false);
        }
    }

@Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$noRenderArmorStand(
            S state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            net.minecraft.client.renderer.state.level.CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        NoRender noRender = Modules.get(NoRender.class);
        if (!(state instanceof ArmorStandRenderState)
                || noRender == null
                || !noRender.offEntity(NoRender.OPTION_ARMOR_STANDS)) {
            return;
        }

        if (state.nameTag != null) {
            this.submitNameDisplay(state, poseStack, collector, cameraState);
        }
        ci.cancel();
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL")
    )
    private void combatant$updateViewObstructionFadeState(T entity, S state, float tickProgress, CallbackInfo ci) {
        if (state instanceof ModelCollapseCapture.TargetState collapseState) {
            KillEffect killEffect = Modules.get(KillEffect.class);
            collapseState.combatant$setCollapseTarget(killEffect == null ? null : killEffect.collapseTarget(entity, tickProgress));
        }
        if (!(state instanceof ViewObstructionFadeState fadeState)) {
            return;
        }

        NoRender noRender = Modules.get(NoRender.class);
        boolean obstructionFadeActive = noRender != null && noRender.shouldFadeEntity(entity);
        float obstructionFadeAlpha = obstructionFadeActive ? noRender.getEntityFadeAlpha(entity) : 1.0f;
        obstructionFadeActive = obstructionFadeActive && obstructionFadeAlpha < 0.99f;

        SeeInvisibles seeInvisibles = Modules.get(SeeInvisibles.class);
        boolean seeInvisibleActive = seeInvisibles != null && seeInvisibles.shouldRenderInvisiblePlayer(entity);
        float seeInvisibleAlpha = seeInvisibleActive ? seeInvisibles.getInvisiblePlayerAlpha01() : 1.0f;
        boolean seeInvisibleFadeActive = seeInvisibleActive && seeInvisibleAlpha < 1.0f;
        if (seeInvisibleActive) {
            state.isInvisibleToPlayer = false;
        }

        boolean active = obstructionFadeActive || seeInvisibleFadeActive;
        float alpha = obstructionFadeAlpha;
        if (seeInvisibleFadeActive) {
            alpha = Math.min(alpha, seeInvisibleAlpha);
        }
        fadeState.combatant$setViewObstructionFadeActive(active);
        fadeState.combatant$setViewObstructionFadeAlpha(active ? alpha : 1.0f);
        fadeState.combatant$setSeeInvisibleFadeActive(seeInvisibleFadeActive);
    }

    @WrapOperation(
            method = "submit",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"
            )
    )
    private void combatant$submitAnatomicalPlayer(
            SubmitNodeCollector collector,
            Model<?> model,
            Object modelState,
            PoseStack matrices,
            RenderType renderType,
            int light,
            int overlay,
            int tint,
            UvMapping sprite,
            int outlineColor,
            Operation<Void> original
    ) {
        if (combatant$captureCollapse(model, modelState, matrices, tint, sprite, renderType)) return;
        PlayerPoseCapture.capture(model, modelState, matrices);
        if (model instanceof PlayerModel playerModel) {
            var skinOverlay = combatant.client.features.playermodel.PlayerModels.skinBacked(modelState);
            if (skinOverlay != null) {
                // Altin uses its COMPLETE imported armor; only the explicitly requested
                // native head is submitted from the player's live skin. Do NOT submit the
                // entire player or silently fill missing OBJ groups with a naked avatar.
                if (combatant.client.features.playermodel.PlayerModels.submit(
                        modelState, collector, matrices, renderType, light, overlay, tint, outlineColor)) {
                    if (modelState instanceof AvatarRenderState avatarState) {
                        int smoothTint = combatant.client.features.playermodel.PlayerModels.nativeSkinTint(
                                tint, skinOverlay.hit());
                        // Keep the native skin fragments on the same gradual hit curve as
                        // imported armor; the sharp vanilla overlay causes flashing.
                        int smoothOverlay = skinOverlay.hit() > 0.0f
                                ? net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY : overlay;
                        if (!skinOverlay.asset().skinParts().isEmpty()) {
                            PlayerRigCpuRenderer.submitPlayer(collector, playerModel, avatarState,
                                    skinOverlay.rig(), matrices, renderType, light,
                                    smoothOverlay, smoothTint, sprite, outlineColor, null,
                                    skinOverlay.asset().skinFit().headScale(),
                                    skinOverlay.asset().skinFit().hideHat(), skinOverlay.asset().skinParts(),
                                    skinOverlay.asset().skinFit().headOffset());
                        }
                        // Optional clothes never trigger a second complete body submission.
                        if (!skinOverlay.asset().clothingParts().isEmpty()) {
                            for (var clothing : skinOverlay.asset().clothingSprites()) {
                                PlayerRigCpuRenderer.submitPlayer(collector, playerModel, avatarState,
                                        skinOverlay.rig(), matrices, RenderTypes.entityTranslucent(clothing),
                                        light, smoothOverlay, smoothTint, sprite, outlineColor, null,
                                        skinOverlay.asset().skinFit().headScale(),
                                        skinOverlay.asset().skinFit().hideHat(),
                                        skinOverlay.asset().clothingParts(),
                                        skinOverlay.asset().skinFit().headOffset());
                            }
                        }
                    }
                    return;
                }
            }
            if (skinOverlay == null && combatant.client.features.playermodel.PlayerModels.submit(
                    modelState, collector, matrices, renderType, light, overlay, tint, outlineColor))
                return;
        }
        if (!combatant.client.features.playermodel.PlayerModels.active(modelState)
                && model instanceof PlayerModel playerModel
                && modelState instanceof AvatarRenderState avatarState
                && avatarState instanceof PlayerRigRenderState rigState
                && PlayerRigCpuRenderer.submitPlayer(
                        collector, playerModel, avatarState, rigState.combatant$getPlayerRig(), matrices,
                        renderType, light, overlay, tint, sprite, outlineColor, null
                )) {
            return;
        }
        original.call(collector, model, modelState, matrices, renderType, light, overlay, tint,
                sprite, outlineColor);
    }

    @WrapMethod(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    private void combatant$collapseScope(S state, PoseStack matrices, SubmitNodeCollector collector,
                                         CameraRenderState cameraState, Operation<Void> original) {
        KillEffect effect = Modules.get(KillEffect.class);
        ModelCollapseCapture.Target target = state instanceof ModelCollapseCapture.TargetState capture
                ? capture.combatant$getCollapseTarget() : null;
        Vec3 camera = cameraState == null ? null : cameraState.pos;
        var mainCamera = Minecraft.getInstance().gameRenderer.mainCamera();
        if (effect == null || !effect.capturesCollapse() || target == null || camera == null || mainCamera == null
                || camera.distanceToSqr(mainCamera.position()) > 0.25 || SeeInvisiblesVisualDepth.isCapturing()) target = null;
        if (target == null && ModelCollapseCapture.current() == null) {
            original.call(state, matrices, collector, cameraState);
            return;
        }
        try (var scope = new ModelCollapseCapture.Scope(target, camera, target != null && effect.hidesCollapse(target))) {
            original.call(state, matrices, collector, cameraState);
            if (scope.failure != null) FailureIsolation.reportModule(effect, "model collapse capture", scope.failure);
            else if (scope.builder != null) effect.collapse().finish(scope.builder);
        }
    }

    @Unique
    private boolean combatant$captureCollapse(Model<?> model, Object modelState, PoseStack matrices,
                                              int tint, UvMapping sprite, RenderType renderType) {
        var scope = ModelCollapseCapture.current();
        if (scope == null || scope.target == null) return false;
        if (scope.hide) return true;
        if (scope.builder != null || scope.failure != null || IrisRuntime.isRenderingShadowPass()
                || renderType.isOutline() || sprite != null) return false;
        KillEffect effect = Modules.get(KillEffect.class);
        if (effect == null || !effect.capturesCollapse()) return false;
        var builder = effect.collapse().begin(scope.target, matrices.last().pose(), scope.camera);
        if (builder == null) return false;
        try {
            Identifier texture = getTextureLocation((S) modelState);
            if (model instanceof PlayerModel playerModel && modelState instanceof AvatarRenderState avatar) {
                var replacement = modelState instanceof PlayerModelRenderState r ? r.combatant$getReplacement() : null;
                if (replacement != null) {
                    PlayerRigCpuRenderer.captureReplacement(builder, replacement, tint);
                    var asset = replacement.asset();
                    if (asset.usesPlayerSkin()) {
                        var fit = asset.skinFit();
                        if (!asset.skinParts().isEmpty()) PlayerRigCpuRenderer.capturePlayer(builder, playerModel, avatar,
                                replacement.rig(), texture, tint, asset.skinParts(), fit.headScale(), fit.hideHat(), fit.headOffset());
                        if (!asset.clothingParts().isEmpty()) for (Identifier clothing : asset.clothingSprites()) {
                            PlayerRigCpuRenderer.capturePlayer(builder, playerModel, avatar, replacement.rig(), clothing,
                                    tint, asset.clothingParts(), fit.headScale(), fit.hideHat(), fit.headOffset());
                        }
                    }
                } else if (avatar instanceof PlayerRigRenderState rig && rig.combatant$getPlayerRig() != null) {
                    PlayerRigCpuRenderer.capturePlayer(builder, playerModel, avatar, rig.combatant$getPlayerRig(),
                            texture, tint, java.util.Set.of(), 1f, false, new float[3]);
                } else builder.vanilla(model, modelState, texture, tint);
            } else builder.vanilla(model, modelState, texture, tint);
            scope.builder = builder;
        } catch (RuntimeException failure) {
            scope.fail(failure);
        }
        return false;
    }

    @WrapOperation(method = "submit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V"))
    private void combatant$replacementLayers(net.minecraft.client.renderer.entity.layers.RenderLayer<?, ?> layer,
            PoseStack matrices, SubmitNodeCollector collector, int light,
            net.minecraft.client.renderer.entity.state.EntityRenderState state, float yaw, float pitch,
            Operation<Void> original) {
        var collapse = ModelCollapseCapture.current();
        if (collapse != null && collapse.hide) return;
        if (combatant.client.features.playermodel.PlayerModels.replacesBody(state)
                && (layer instanceof net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<?, ?, ?>
                || layer instanceof net.minecraft.client.renderer.entity.layers.CapeLayer
                || layer instanceof net.minecraft.client.renderer.entity.layers.WingsLayer<?, ?>
                || layer instanceof net.minecraft.client.renderer.entity.layers.CustomHeadLayer<?, ?>
                || layer instanceof net.minecraft.client.renderer.entity.layers.Deadmau5EarsLayer
                || layer instanceof net.minecraft.client.renderer.entity.layers.ArrowLayer
                || layer instanceof net.minecraft.client.renderer.entity.layers.BeeStingerLayer)) return;
        original.call(layer, matrices, collector, light, state, yaw, pitch);
    }

    @ModifyExpressionValue(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;rotLerp(FFF)F")
    )
    private float combatant$renderRotationYaw(float original, @Local(argsOnly = true) T entity, @Local(argsOnly = true) float tickProgress) {
        if (!(entity instanceof LocalPlayer player)) {
            return original;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player || ClientScreen.current() instanceof AbstractContainerScreen<?>) {
            return original;
        }

        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        Rotation previous = RotationManager.INSTANCE.getPreviousRotation();
        if (current == null) {
            return original;
        }

        float prevYaw = previous != null ? previous.yaw() : current.yaw();
        if (prevYaw == player.getYRot() && current.yaw() == player.getYRot()) {
            return original;
        }

        return Mth.rotLerp(tickProgress, prevYaw, current.yaw());
    }

    @ModifyExpressionValue(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getXRot(F)F")
    )
    private float combatant$renderRotationPitch(float original, @Local(argsOnly = true) T entity, @Local(argsOnly = true) float tickProgress) {
        if (!(entity instanceof LocalPlayer player)) {
            return original;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player || ClientScreen.current() instanceof AbstractContainerScreen<?>) {
            return original;
        }

        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        Rotation previous = RotationManager.INSTANCE.getPreviousRotation();
        if (current == null) {
            return original;
        }

        float prevPitch = previous != null ? previous.pitch() : current.pitch();
        if (prevPitch == player.getXRot() && current.pitch() == player.getXRot()) {
            return original;
        }

        return Mth.lerp(tickProgress, prevPitch, current.pitch());
    }


    @ModifyExpressionValue(
            method = "submit",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;")
    )
    private RenderType combatant$useTranslucentRenderTypeForViewFade(RenderType original, @Local(argsOnly = true) S state) {
        if (SeeInvisiblesVisualDepth.isCapturing()) {
            // This is an auxiliary silhouette, not the visible translucent pass.
            // Cutout respects holes in the skin while writing ordinary reversed-Z depth.
            return RenderTypes.entityCutout(getTextureLocation(state));
        }
        SeeInvisibles seeInvisibles = Modules.get(SeeInvisibles.class);
        if (seeInvisibles != null && seeInvisibles.shouldRenderInvisiblePlayer(state.entityType, state.isInvisible)) {
            // Vanilla often returns NULL for an invisible non-glowing player.
            // Returning null here suppresses submitModel and therefore the GPU
            // replacement entirely; a changed alpha setting cannot affect it.
            // Keep the collector's translucent type for native skin fragments,
            // while the imported GPU body uses stable depth-writing coverage.
            if (seeInvisibles.getInvisiblePlayerAlpha01() < 1.0f
                    || (state instanceof ViewObstructionFadeState fade
                        && fade.combatant$isViewObstructionFadeActive()))
                return RenderTypes.entityTranslucent(getTextureLocation(state), true);
            return RenderTypes.entityCutout(getTextureLocation(state));
        }
        if (original == null || original.hasBlending()) {
            return original;
        }
        if (IrisRuntime.isRenderingShadowPass()) {
            return original;
        }
        if (!(state instanceof ViewObstructionFadeState fadeState)
                || !fadeState.combatant$isViewObstructionFadeActive()
                || fadeState.combatant$getViewObstructionFadeAlpha() >= 0.99f) {
            return original;
        }
        return RenderTypes.entityTranslucent(getTextureLocation(state), true);
    }

    @ModifyConstant(
            method = "submit",
            constant = @Constant(intValue = 654311423)
    )
    private int combatant$seeInvisibles$overrideInvisiblePlayerAlpha(int vanillaTint, S state) {
        // Depth silhouettes are fully opaque: a translucent SeeInvisibles tint would
        // otherwise survive the cutout RenderType switch and discard/attenuate pixels.
        if (SeeInvisiblesVisualDepth.isCapturing()) return 0xFFFFFFFF;
        SeeInvisibles seeInvisibles = Modules.get(SeeInvisibles.class);
        if (seeInvisibles != null
                && state instanceof ViewObstructionFadeState fadeState
                && seeInvisibles.shouldRenderInvisiblePlayer(state.entityType, state.isInvisible)) {
            return seeInvisibles.getInvisiblePlayerTintArgb();
        }
        return vanillaTint;
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD")
    )
    private void combatant$pushViewObstructionFadeContext(S state, com.mojang.blaze3d.vertex.PoseStack matrixStack, net.minecraft.client.renderer.SubmitNodeCollector orderedRenderCommandQueue, net.minecraft.client.renderer.state.level.CameraRenderState cameraRenderState, CallbackInfo ci) {
        ViewObstructionFadeContext.push(state instanceof ViewObstructionFadeState fadeState ? fadeState : null);
        PlayerRigRenderContext.push(state);
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("RETURN")
    )
    private void combatant$popViewObstructionFadeContext(S state, com.mojang.blaze3d.vertex.PoseStack matrixStack, net.minecraft.client.renderer.SubmitNodeCollector orderedRenderCommandQueue, net.minecraft.client.renderer.state.level.CameraRenderState cameraRenderState, CallbackInfo ci) {
        PlayerRigRenderContext.pop();
        ViewObstructionFadeContext.pop();
    }
}
