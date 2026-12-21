/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ChatComponent.DisplayMode;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.Util;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import combatant.client.features.command.CommandManager;
import combatant.client.features.gui.chat.BetterChatRenderer;
import combatant.client.features.gui.chat.VanillaChatMotion;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.BetterMinecraft;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.mixins.accessors.ChatScreenSuggestorAccessor;
import combatant.client.runtime.RuntimeGate;

@Mixin(ChatScreen.class)
public class ChatScreenMixin {
    @Shadow protected EditBox input;
    @Unique private long combatant$vanillaInputOpened = -1L;
    @Unique private int combatant$vanillaInputBaseY;
    @Unique private int combatant$vanillaInputOffset;

    @Inject(method = "init", at = @At("TAIL"))
    private void combatant$vanillaInputInit(CallbackInfo ci) {
        if (input == null) return;
        if (combatant$vanillaInputOpened < 0L) combatant$vanillaInputOpened = Util.getMillis();
        combatant$vanillaInputBaseY = input.getY();
        combatant$vanillaInputOffset = 0;
    }

    @WrapMethod(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V")
    private void combatant$vanillaInputExtract(GuiGraphicsExtractor context, int mouseX, int mouseY,
                                              float delta, Operation<Void> original) {
        BetterMinecraft module = Modules.get(BetterMinecraft.class);
        boolean animate = RuntimeGate.canRunHud() && !BetterChat.isActive()
                && module != null && module.isChatAnimationEnabled();
        Minecraft mc = Minecraft.getInstance();
        var player = mc == null ? null : mc.player;
        boolean emptyInput = input != null && input.getValue().isEmpty();
        int offset = animate && player != null && !player.isSleeping() && emptyInput
                ? VanillaChatMotion.inputOffset(Util.getMillis() - combatant$vanillaInputOpened) : 0;
        if (input != null && offset != combatant$vanillaInputOffset) {
            input.setY(combatant$vanillaInputBaseY + offset);
            combatant$vanillaInputOffset = offset;
        }
        original.call(context, mouseX, mouseY, delta);
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void combatant$vanillaInputRemoved(CallbackInfo ci) {
        if (combatant$vanillaInputOffset != 0 && input != null) input.setY(combatant$vanillaInputBaseY);
        combatant$vanillaInputOffset = 0;
        combatant$vanillaInputOpened = -1L;
    }

    @ModifyArgs(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private void combatant$vanillaInputBackground(Args args) {
        if (combatant$vanillaInputOffset == 0) return;
        args.set(1, (int) args.get(1) + combatant$vanillaInputOffset);
        args.set(3, (int) args.get(3) + combatant$vanillaInputOffset);
    }


    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", at = @At("HEAD"), cancellable = true)
    private void combatant$betterChat$render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        if (BetterChat.isActive()) {
            BetterChat cfg = BetterChat.get();
            if (cfg != null && cfg.hideVanilla()) {
                // Stash suggestion context; BetterChatRenderer will draw it in correct Z-order.
                BetterChatRenderer.setSuggestionContext((ChatScreen) (Object) this, context, mouseX, mouseY);
                ci.cancel();
            }
        }
    }

    @WrapOperation(
            method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ChatComponent;captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
            )
    )
    private void combatant$betterChat$disableVanillaChatClickHitbox(ChatComponent chatHud,
                                                                    ActiveTextCollector textConsumer,
                                                                    int windowHeight,
                                                                    int currentTick,
                                                                    DisplayMode displayMode,
                                                                    Operation<Void> original) {
        if (combatant$betterChat$shouldHideVanillaChat()) {
            return;
        }
        original.call(chatHud, textConsumer, windowHeight, currentTick, displayMode);
    }

    @Inject(method = "mouseScrolled(DDDD)Z", at = @At("HEAD"), cancellable = true)
    private void combatant$betterChat$disableVanillaChatScroll(double mouseX,
                                                               double mouseY,
                                                               double horizontalAmount,
                                                               double verticalAmount,
                                                               CallbackInfoReturnable<Boolean> cir) {
        if (combatant$betterChat$shouldHideVanillaChat()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"))
    private void combatant$betterChat$allowEscape(KeyEvent input, CallbackInfoReturnable<Boolean> cir) {
        if (!RuntimeGate.canRunHud()) return;
        if (!BetterChat.isActive()) return;
        if (!input.isEscape()) return;
        CommandSuggestions suggestor = ((ChatScreenSuggestorAccessor) this).getCombatant$suggestor();
        if (suggestor != null) {
            suggestor.setAllowSuggestions(false);
            suggestor.hide();
        }
    }

    @Inject(method = "handleChatInput(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void combatant$commands$sendMessage(String message, boolean addToHistory, CallbackInfo ci) {
        if (!RuntimeGate.canRunClientLogic()) return;
        if (CommandManager.handle(message)) {
            ci.cancel();
        }
    }

    @Unique
    private boolean combatant$betterChat$shouldHideVanillaChat() {
        if (!RuntimeGate.canRunHud()) return false;
        if (!BetterChat.isActive()) return false;
        BetterChat cfg = BetterChat.get();
        return cfg != null && cfg.hideVanilla();
    }
}
