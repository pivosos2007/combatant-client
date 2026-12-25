/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.hmi_recode.HoldMyItems;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.ViewModel;

@Environment(EnvType.CLIENT)
@Mixin(value = FirstPersonHandsAndItemsRenderer.class, priority = 1100)
public abstract class ItemInHandRendererMixin {

    @ModifyExpressionValue(
            method = "submitHandsWithItems",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;xRot:F")
    )
    private float combatant$useCameraPitch(float original,
                                         @Local(argsOnly = true) FirstPersonHandsAndItemsRenderState handRenderState) {
        // The shared avatar state includes silent rotations; first-person map tilt uses the view pitch.
        return handRenderState.viewXRot;
    }

    @Shadow
    private void submitPlayerArm(
            PoseStack matrices,
            SubmitNodeCollector queue,
            int light,
            float equipProgress,
            float swingProgress,
            InteractionHand hand,
            HumanoidArm arm,
            PlayerRenderState playerRenderState
    ) {
        throw new AssertionError();
    }

    @Unique
    private float combatant$tickDelta;

    @Unique
    private LivingEntity.SwingDescription combatant$currentSwing;

    @Unique
    private float combatant$emptyHandSwingProgress;

    @Unique
    private boolean combatant$customPoseApplied;

    @Inject(
            method = "submitArmWithItem",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$renderHmi(
            PlayerRenderState playerRenderState,
            FirstPersonHandsAndItemsRenderState handRenderState,
            float tickDelta,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack item,
            float equipProgress,
            PoseStack matrices,
            SubmitNodeCollector queue,
            int light,
            CallbackInfo ci
    ) {
        if (playerRenderState.avatarRenderState == null) return;
        combatant$tickDelta = tickDelta;
        combatant$currentSwing = playerRenderState.avatarRenderState.currentSwing;
        combatant$customPoseApplied = false;
        AbstractClientPlayer player = Minecraft.getInstance().player;
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isActiveForHandRender()) return;
        if (player == null) return;

        viewModel.syncHmiBackendForRender();
        if (viewModel.isHmiModeActive()) {
            // Maps have a dedicated vanilla two-hand/one-hand pipeline. Keep that specialized path
            // intact; ordinary held items use the HMI scene below so vanilla item/use/swing
            // transforms cannot be stacked a second time on top of the scripted HMI pose.
            if (item.has(DataComponents.MAP_ID)) return;

            // Vanilla also suppresses first-person hands while scoping. Since this branch replaces
            // submitArmWithItem for HMI, cancellation is required here as well.
            if (handRenderState.isScoping) {
                ci.cancel();
                return;
            }

            HumanoidArm arm = hand == InteractionHand.MAIN_HAND
                    ? player.getMainArm()
                    : player.getMainArm().getOpposite();

            boolean renderEmptyHand = item.isEmpty()
                    && hand == InteractionHand.MAIN_HAND
                    && !player.isInvisible();
            boolean renderHoldingHand = !item.isEmpty()
                    && viewModel.shouldRenderHmiHoldingHands()
                    && !player.isInvisible();

            matrices.pushPose();
            try {
                viewModel.applyHmiBaseOffset(matrices);

                HoldMyItems.beginHandRender(
                        player,
                        tickDelta,
                        hand,
                        swingProgress,
                        item,
                        equipProgress,
                        matrices,
                        viewModel.hmiMotionSettings(),
                        renderEmptyHand || renderHoldingHand,
                        !item.isEmpty()
                );

                if (item.isEmpty()) {
                    // Match vanilla visibility semantics for the empty main hand, but let the HMI
                    // hand scripts own its pose.
                    if (renderEmptyHand) {
                        matrices.pushPose();
                        try {
                            submitPlayerArm(matrices, queue, light, 0.0f, 0.0f, hand, arm, playerRenderState);
                        } finally {
                            matrices.popPose();
                        }
                    }
                } else {
                    if (renderHoldingHand) {
                        matrices.pushPose();
                        try {
                            submitPlayerArm(matrices, queue, light, 0.0f, 0.0f, hand, arm, playerRenderState);
                        } finally {
                            matrices.popPose();
                        }
                    }

                    matrices.pushPose();
                    try {
                        HoldMyItems.applyItemPose(item, matrices);
                        viewModel.applyMini(matrices, item);
                        var state = hand == InteractionHand.MAIN_HAND
                                ? handRenderState.mainHandRenderState
                                : handRenderState.offHandRenderState;
                        state.submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, 0);
                    } finally {
                        matrices.popPose();
                    }
                }
            } finally {
                HoldMyItems.endHandRender();
                matrices.popPose();
            }

            ci.cancel();
        }
    }

    // Both hands share the parent pose. Offsets must stay inside vanilla's per-hand push/pop.
    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void combatant$applyOffsets(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands,
                                       float tickDelta, float pitch, InteractionHand hand, float swing,
                                       ItemStack item, float equip, PoseStack matrices, SubmitNodeCollector queue,
                                       int light, CallbackInfo ci) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isBasicModeActive()) return;
        var player = Minecraft.getInstance().player;
        if (player == null && !combatant.client.features.gui.preview.VisualPreviewRuntime.isRenderingSubject()) return;
        viewModel.applyBasicHandOffsets(matrices, isInLiquid(player));
    }

    @Inject(method = "submitPlayerHand", at = @At("HEAD"), cancellable = true)
    private void combatant$selectedFirstPersonModelHand(PoseStack matrices, SubmitNodeCollector queue,
                                                        int light, HumanoidArm arm,
                                                        PlayerRenderState state, CallbackInfo ci) {
        if (combatant.client.features.playermodel.PlayerModels.submitFirstPersonHand(matrices, queue, light, arm)) {
            ci.cancel();
        }
    }

    @Inject(method = "submitPlayerArm", at = @At("HEAD"))
    private void combatant$applyHmiHandRelative(
            PoseStack matrices,
            SubmitNodeCollector queue,
            int light,
            float equipProgress,
            float swingProgress,
            InteractionHand hand,
            HumanoidArm arm,
            PlayerRenderState playerRenderState,
            CallbackInfo ci
    ) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isHmiModeActive()) return;
        HoldMyItems.applyHandRelative(matrices);
    }

    @ModifyVariable(
            method = "submitPlayerArm",
            at = @At("HEAD"),
            argsOnly = true,
            index = 5
    )
    private float combatant$captureEmptyHandSwing(float swingProgress) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isBasicModeActive()
                || viewModel.mc == null || viewModel.mc.player == null
                || !viewModel.shouldSwing(ItemStack.EMPTY)
                || viewModel.shouldBypassRotationTransform(ItemStack.EMPTY)) {
            combatant$emptyHandSwingProgress = 0.0f;
            return swingProgress;
        }
        combatant$emptyHandSwingProgress = swingProgress;
        return 0.0f;
    }

    // In 26.4.1 the pre-swing translate moved into positionArmPreSwing, which
    // applyArmSwing and submitPlayerArm both call. Inject after that translate and
    // before its Y rotation, matching the old renderPlayerArm transform order.
    @Inject(
            method = "positionArmPreSwing",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void combatant$applyEmptyHandPose(
            PoseStack matrices,
            float equipProgress,
            float swingProgress,
            float swingProgressSqrt,
            float side,
            CallbackInfo ci
    ) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isBasicModeActive()
                || viewModel.mc == null || viewModel.mc.player == null
                || !viewModel.shouldSwing(ItemStack.EMPTY)
                || viewModel.shouldBypassRotationTransform(ItemStack.EMPTY)) {
            return;
        }
        var player = viewModel.mc.player;
        HumanoidArm arm = side > 0.0f ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        InteractionHand hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        viewModel.applyHeldPose(combatant$activeSwing(player, hand), combatant$emptyHandSwingProgress,
                combatant$tickDelta, matrices, arm);
    }

    @ModifyVariable(
            method = "submitArmWithItem",
            at = @At("HEAD"),
            argsOnly = true,
            index = 8)
    private float combatant$scaleEquipProgress(float equipProgress) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isBasicModeActive()) return equipProgress;
        return viewModel.applyEquipLowering(equipProgress);
    }

    @Unique
    private boolean isInLiquid(AbstractClientPlayer player) {
        return player != null && (player.isInWater() || player.isInLava());
    }

    @Inject(
            method = "submitArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
            )
    )
    private void combatant$scaleMiniItems(
            PlayerRenderState playerRenderState,
            FirstPersonHandsAndItemsRenderState handRenderState,
            float tickDelta,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack ms,
            SubmitNodeCollector queue,
            int light,
            CallbackInfo ci
    ) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isActiveForHandRender()) return;

        viewModel.syncHmiBackendForRender();
        if (viewModel.isHmiModeActive()) {
            HoldMyItems.applyItemPose(stack, ms);
            // MiniItems is a ViewModel composition layer, not a Basic-only animation.
            // Apply it after HMI so resource-pack poses keep their original pivot/translation.
            viewModel.applyMini(ms, stack);
            return;
        }

        var avatar = playerRenderState.avatarRenderState;
        // Crossbows run swingArm even at rest. Ordinary held items skip it between swings.
        if (ViewModel.isHandAtRest(avatar, hand, handRenderState.useItemRemainingTicks)
                && !combatant$customPoseApplied
                && !stack.is(Items.CROSSBOW) && !viewModel.shouldBypassRotationTransform(stack)) {
            HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? avatar.mainArm : avatar.mainArm.getOpposite();
            viewModel.applySwingAnimation(0.0f, ms, arm, stack);
        }
        viewModel.applyMini(ms, stack);
    }

    @Unique
    private LivingEntity.SwingDescription combatant$activeSwing(AbstractClientPlayer player, InteractionHand hand) {
        LivingEntity.SwingDescription swing = combatant$currentSwing != null
                ? combatant$currentSwing
                : player.getCurrentSwing();
        return swing != null && swing.hand() == hand ? swing : null;
    }

    // The ordinary held-item branch reads currentSwing after the equip transform, even at rest.
    // Handle it here instead of switching back to vanilla whenever swingArm is skipped.
    @ModifyExpressionValue(method = "submitArmWithItem", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;currentSwing:Lnet/minecraft/world/entity/LivingEntity$SwingDescription;"))
    private LivingEntity.SwingDescription combatant$heldPose(
            LivingEntity.SwingDescription swing,
            @Local(argsOnly = true) InteractionHand hand,
            @Local(argsOnly = true) ItemStack stack,
            @Local(argsOnly = true) PoseStack matrices,
            @Local(argsOnly = true, index = 3) float tickDelta,
            @Local(argsOnly = true, index = 6) float progress) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || viewModel.mc == null || viewModel.mc.player == null
                || !viewModel.shouldSwing(stack)
                || viewModel.shouldBypassRotationTransform(stack)) return swing;

        boolean active = swing != null && swing.hand() == hand;
        if ((active ? swing.animation() : stack.getAttackAnimation()).type() != SwingAnimationType.WHACK) {
            return swing;
        }
        HumanoidArm main = viewModel.mc.player.getMainArm();
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? main : main.getOpposite();
        viewModel.applyHeldPose(active ? swing : null, progress, tickDelta, matrices, arm);
        combatant$customPoseApplied = true;
        return null;
    }

    @Inject(
            method = "swingArmWithItem",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$customSwing(
            float swingProgress,
            PoseStack ms,
            int direction,
            HumanoidArm arm,
            CallbackInfo ci
    ) {
        ViewModel viewModel = Modules.get(ViewModel.class);
        if (viewModel == null || !viewModel.isActiveForHandRender()) return;

        if (viewModel.isHmiModeActive()) {
            ci.cancel();
            return;
        }

        if (!viewModel.isBasicModeActive() || viewModel.mc == null || viewModel.mc.player == null) return;

        var player = viewModel.mc.player;
        ItemStack stack = arm == player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem();
        if (!viewModel.shouldSwing(stack))
            return;

        if (viewModel.shouldBypassRotationTransform(stack))
            return;

        // Cancel vanilla swing entirely
        ci.cancel();

        InteractionHand hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        viewModel.applyHeldPose(combatant$activeSwing(player, hand), swingProgress, combatant$tickDelta, ms, arm);
        combatant$customPoseApplied = true;
    }
}



