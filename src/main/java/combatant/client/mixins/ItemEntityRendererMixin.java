/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.LootView;
import combatant.client.features.module.modules.visuals.lootview.LootViewCapture;
import combatant.client.features.module.modules.visuals.WorldTweaks;
import combatant.client.mixininterface.IItemEntityRenderState;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.world.item.Item;

@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin extends EntityRenderer<ItemEntity, ItemEntityRenderState> {
    @Shadow
    @Final
    private RandomSource random;

    protected ItemEntityRendererMixin(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL")
    )
    private void combatant$captureOnGround(ItemEntity itemEntity, ItemEntityRenderState state, float tickDelta, CallbackInfo ci) {
        IItemEntityRenderState data = (IItemEntityRenderState) state;
        data.combatant$setOnGround(itemEntity.onGround());
        LootView lootView = Modules.get(LootView.class);
        if (lootView == null || !lootView.isEnabled() || itemEntity.getItem().isEmpty()) {
            data.combatant$setLootViewSource(null);
            return;
        }
        LootViewCapture.Source previous = data.combatant$getLootViewSource();
        Item item = itemEntity.getItem().getItem();
        if (previous == null || previous.id() != itemEntity.getId() || !previous.uuid().equals(itemEntity.getUUID())
                || previous.item() != item) {
            data.combatant$setLootViewSource(new LootViewCapture.Source(itemEntity.getId(), itemEntity.getUUID(), item));
        }
    }

    @WrapMethod(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    private void combatant$lootViewCapture(ItemEntityRenderState state, PoseStack matrices,
                                           SubmitNodeCollector queue, CameraRenderState cameraState,
                                           Operation<Void> original) {
        LootView lootView = Modules.get(LootView.class);
        LootViewCapture.Source source = ((IItemEntityRenderState) state).combatant$getLootViewSource();
        if (lootView == null || !lootView.isEnabled() || source == null
                || !lootView.shouldCapture(state.x, state.y, state.z)) {
            original.call(state, matrices, queue, cameraState);
            return;
        }
        try (LootViewCapture.Session session = LootViewCapture.begin()) {
            original.call(state, matrices, queue, cameraState);
            try {
                if (session.failure() != null) throw session.failure();
                lootView.capture(source, session.sprites());
            } catch (RuntimeException failure) {
                FailureIsolation.reportModule(lootView, "loot view capture", failure);
            }
        }
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$renderItemPhysics(
            ItemEntityRenderState state,
            PoseStack matrices,
            SubmitNodeCollector queue,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        WorldTweaks module = Modules.get(WorldTweaks.class);
        if (module == null || !module.isItemPhysicsEnabled() || state.item.isEmpty()) {
            return;
        }

        matrices.pushPose();
        AABB box = state.item.getModelBoundingBox();
        float baseY = -((float) box.minY) + 0.0625F;
        matrices.translate(0.0F, baseY, 0.0F);

        if (((IItemEntityRenderState) state).combatant$isOnGround()) {
            if (module.isItemPhysicsRandomYaw()) {
                // Deterministic per-item heading so items on the ground do not all face the same way.
                matrices.rotateDegrees(Axis.YP, state.bobOffset * 360.0F / (float) (Math.PI * 2.0));
            }
            matrices.rotateDegrees(Axis.XP, 90.0F);
        } else {
            float rotation = ItemEntity.getSpin(state.ageInTicks, state.bobOffset);
            matrices.rotateDegrees(Axis.XP, rotation * module.getItemPhysicsTumbleSpeed());
        }

        ItemEntityRenderer.submitMultipleFromCount(matrices, queue, state.lightCoords, state, this.random, box);
        matrices.popPose();
        super.submit(state, matrices, queue, cameraState);
        ci.cancel();
    }
}
