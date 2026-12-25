/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.render.ShaderEspRenderContext;
import combatant.client.render.engine.text.SignTextCulling;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Drops the back-facing sign text side before text layout and submission. */
@Mixin(AbstractSignRenderer.class)
public abstract class SignTextCullingMixin {
    @WrapOperation(
            method = "extractRenderState(Lnet/minecraft/world/level/block/entity/SignBlockEntity;" +
                    "Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;" +
                    "FLnet/minecraft/world/phys/Vec3;" +
                    "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/SignBlockEntity;" +
                            "getText(Lnet/minecraft/world/level/block/entity/SignTextSlot;)" +
                            "Lnet/minecraft/world/level/block/entity/SignText;"
            )
    )
    private SignText combatant$cullHiddenSignText(SignBlockEntity sign, SignTextSlot slot,
                                                  Operation<SignText> original) {
        SignText text = original.call(sign, slot);
        if (text == null || sign == null || slot == null || ShaderEspRenderContext.isActive()) return text;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.mainCamera() == null) return text;
        Vec3 cameraPos = mc.gameRenderer.mainCamera().position();
        if (cameraPos == null) return text;
        boolean front = slot == SignTextSlot.FRONT;
        return SignTextCulling.shouldCull(sign.getBlockState(), sign.getBlockPos(), front, cameraPos)
                ? null : text;
    }
}
