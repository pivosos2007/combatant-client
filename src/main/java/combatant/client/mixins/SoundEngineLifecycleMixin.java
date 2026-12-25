/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.mixins;

import combatant.client.mixins.accessors.SoundEngineExecutorAccessor;
import combatant.client.util.sound.SoundSystem;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** Supplies the real Minecraft audio executor; never creates another OpenAL context. */
@Mixin(SoundEngine.class)
public abstract class SoundEngineLifecycleMixin {

    @Shadow @Final private SoundEngineExecutor executor;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Unique private boolean combatant$destroying;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void combatant$attachAudioExecutor(CallbackInfo ci) {
        SoundSystem.get().attachExecutor(executor,
                () -> ((SoundEngineExecutorAccessor) (Object) executor).combatant$getRunningThread());
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void combatant$beginDestroy(CallbackInfo ci) {
        combatant$destroying = true;
    }

    @Inject(method = "destroy", at = @At("RETURN"))
    private void combatant$endDestroy(CallbackInfo ci) {
        combatant$destroying = false;
    }

    @Inject(method = "loadLibrary", at = @At("HEAD"))
    private void combatant$beginLoad(CallbackInfo ci) {
        combatant$destroying = false;
    }

    @Inject(method = "stopAll", at = @At("HEAD"))
    private void combatant$beforeExecutorStop(CallbackInfo ci) {
        SoundSystem.get().onExecutorStopping();
    }

    @Inject(method = "stopAll", at = @At("TAIL"))
    private void combatant$afterExecutorStart(CallbackInfo ci) {
        if (!combatant$destroying) SoundSystem.get().onExecutorStarted();
    }

    @Inject(method = "play", at = @At("RETURN"))
    private void combatant$initialAcoustics(SoundInstance sound,
                                            CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        ChannelAccess.ChannelHandle handle = instanceToChannel.get(sound);
        if (handle != null) SoundSystem.get().onVanillaSoundStarted(sound, handle);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void combatant$updateAcoustics(boolean paused, CallbackInfo ci) {
        SoundSystem.get().updateVanillaAcoustics(instanceToChannel);
    }
}
