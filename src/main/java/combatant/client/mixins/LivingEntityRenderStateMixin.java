/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import combatant.client.render.ViewObstructionFadeState;
import combatant.client.render.effects.collapse.ModelCollapseCapture;
import combatant.client.features.playeranimator.PlayerRigInstance;
import combatant.client.features.playeranimator.PlayerRigRenderState;

@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements ViewObstructionFadeState, PlayerRigRenderState,
        combatant.client.features.playermodel.PlayerModelRenderState, ModelCollapseCapture.TargetState {
    @Unique private ModelCollapseCapture.Target combatant$collapseTarget;

    @Override
    public ModelCollapseCapture.Target combatant$getCollapseTarget() { return combatant$collapseTarget; }

    @Override
    public void combatant$setCollapseTarget(ModelCollapseCapture.Target target) { combatant$collapseTarget = target; }
    @Unique
    private combatant.client.features.playermodel.PlayerModels.Snapshot combatant$replacement;
    @Unique private boolean combatant$replacementSubmitted;

    @Override
    public combatant.client.features.playermodel.PlayerModels.Snapshot combatant$getReplacement() {
        return combatant$replacement;
    }

    @Override
    public void combatant$setReplacement(combatant.client.features.playermodel.PlayerModels.Snapshot replacement) {
        combatant$replacement = replacement;
        combatant$replacementSubmitted = false;
    }

    @Override
    public boolean combatant$isReplacementSubmitted() { return combatant$replacementSubmitted; }

    @Override
    public void combatant$setReplacementSubmitted(boolean submitted) {
        combatant$replacementSubmitted = submitted;
    }
    @Unique
    private boolean combatant$viewObstructionFadeActive;

    @Unique
    private float combatant$viewObstructionFadeAlpha = 1.0f;

    @Unique
    private boolean combatant$seeInvisibleFadeActive;

    @Unique
    private PlayerRigInstance combatant$playerRig;

    @Override
    public boolean combatant$isViewObstructionFadeActive() {
        return combatant$viewObstructionFadeActive;
    }

    @Override
    public float combatant$getViewObstructionFadeAlpha() {
        return combatant$viewObstructionFadeAlpha;
    }

    @Override
    public void combatant$setViewObstructionFadeActive(boolean active) {
        this.combatant$viewObstructionFadeActive = active;
    }

    @Override
    public void combatant$setViewObstructionFadeAlpha(float alpha) {
        this.combatant$viewObstructionFadeAlpha = alpha;
    }

    @Override
    public boolean combatant$isSeeInvisibleFadeActive() {
        return combatant$seeInvisibleFadeActive;
    }

    @Override
    public void combatant$setSeeInvisibleFadeActive(boolean active) {
        this.combatant$seeInvisibleFadeActive = active;
    }

    @Override
    public PlayerRigInstance combatant$getPlayerRig() {
        return combatant$playerRig;
    }

    @Override
    public void combatant$setPlayerRig(PlayerRigInstance rig) {
        this.combatant$playerRig = rig;
    }
}
