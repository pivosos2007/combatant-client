/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import combatant.client.features.command.CommandManager;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.nondraggable.impl.BetterButtons;
import combatant.client.features.gui.hud.nondraggable.impl.BetterTooltips;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.player.PortalScreens;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.NarratorBlocker;
import combatant.client.util.proxy.ProxyBackend;
import combatant.client.util.proxy.ProxyEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import combatant.client.features.gui.inventory.VanillaContainerSlide;
import net.minecraft.util.Util;
@Mixin(Screen.class)
public abstract class ScreenMixin {

    @Inject(method = "defaultHandleGameClickEvent", at = @At("HEAD"), cancellable = true)
    private static void combatant$runClientChatCommand(ClickEvent event,
                                                       Minecraft client,
                                                       Screen screen,
                                                       CallbackInfo ci) {
        if (!RuntimeGate.canRunClientLogic()) return;
        if (!(event instanceof ClickEvent.RunCommand run)) return;
        String command = run.command();
        if (command == null || !command.startsWith("@")) return;
        if (CommandManager.handle(command)) {
            ci.cancel();
        }
    }

    @Inject(method = "shouldRunNarration", at = @At("HEAD"), cancellable = true)
    private void combatant$disableNarratorUi(CallbackInfoReturnable<Boolean> cir) {
        if (!RuntimeGate.canRunClientLogic() || !NarratorBlocker.isBlocked()) return;
        cir.setReturnValue(false);
    }

    @Inject(method = "extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void combatant$noRender$cancelDarkening(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        NoRender module = Modules.get(NoRender.class);
        Minecraft mc = Minecraft.getInstance();
        if (module != null && mc != null && mc.level != null && module.screenDarkeningDisabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTransparentBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void combatant$noRender$cancelInGameBackground(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        NoRender module = Modules.get(NoRender.class);
        Minecraft mc = Minecraft.getInstance();
        if (module != null && mc != null && mc.level != null && module.screenDarkeningDisabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"))
    private void combatant$beginButtonQueue(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        BetterTooltips.beginTooltipFrame();
        BetterTooltips.setDrawContext(ctx);
        BetterButtons.beginFrame(ctx);
    }

    @WrapMethod(method = "extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    private void combatant$wrapScreenPhase(GuiGraphicsExtractor ctx, Operation<Void> original) {
        if (!RuntimeGate.canRunHud()) {
            original.call(ctx);
            return;
        }
        CombatantRenderSystem.ensureFrameContext();
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.SCREEN)) {
            original.call(ctx);
        }
    }

@Unique
    private static final float COMBATANT_PROXY_BUTTON_X = 8f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_Y = 8f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_W = 24f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_H = 24f;
    @Unique
    private float combatant$proxyHover;
    @Unique
    private float combatant$proxyPress;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("RETURN"))
    private void combatant$renderProxyEntry(GuiGraphicsExtractor context, CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        if (!(self instanceof JoinMultiplayerScreen) || !RuntimeGate.canRunHud()) return;
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        boolean hovered = combatant$inside(mouseX, mouseY, COMBATANT_PROXY_BUTTON_X, COMBATANT_PROXY_BUTTON_Y,
                COMBATANT_PROXY_BUTTON_W, COMBATANT_PROXY_BUTTON_H);
        combatant$proxyHover = combatant$animate(combatant$proxyHover, hovered ? 1f : 0f, dt, 11f);
        combatant$proxyPress = combatant$animate(combatant$proxyPress, 0f, dt, 8f);

        ViewportContext.beginScaled(context);
        CombatantRenderSystem.ui().drawContext().beginLayer();
        try {
            combatant$drawProxyButton();
        } finally {
            CombatantRenderSystem.ui().drawContext().endLayer();
            ViewportContext.end(context);
        }
    }

    @Unique
    private void combatant$drawProxyButton() {
        float hover = Easing.OUT_CUBIC.applyClampedIeee(combatant$proxyHover);
        float press = Easing.OUT_CUBIC.applyClampedIeee(combatant$proxyPress);
        Themes.Theme theme = Theme.theme();
        boolean enabled = ProxyBackend.isEnabled();
        ProxyEntry active = ProxyBackend.activeProxy();
        boolean configured = active.isConfigured();

        float size = COMBATANT_PROXY_BUTTON_W * (1.0f + hover * 0.035f - press * 0.025f);
        float x = COMBATANT_PROXY_BUTTON_X + (COMBATANT_PROXY_BUTTON_W - size) * 0.5f;
        float y = COMBATANT_PROXY_BUTTON_Y + (COMBATANT_PROXY_BUTTON_H - size) * 0.5f - hover * 0.35f;
        float radius = 5.0f;
        float centerX = x + size * 0.5f;
        float centerY = y + size * 0.5f;
        int accent = enabled && configured ? theme.accent() : 0x8A94A3;
        int baseTop = enabled && configured ? 0x222A20 : 0x1B2028;
        int baseBottom = enabled && configured ? 0x121812 : 0x10141B;
        int fillTop = HudRenderUtil.mixColor(combatant$withAlpha(baseTop, 226), combatant$withAlpha(accent, 96), (enabled && configured ? 0.18f : 0.06f) + hover * 0.12f);
        int fillBottom = HudRenderUtil.mixColor(combatant$withAlpha(baseBottom, 236), combatant$withAlpha(accent, 70), (enabled && configured ? 0.12f : 0.04f) + hover * 0.08f);
        int stroke = HudRenderUtil.mixColor(combatant$withAlpha(0x46505D, 180), combatant$withAlpha(accent, 218), (enabled && configured ? 0.38f : 0.10f) + hover * 0.35f);
        int iconColor = enabled && configured
                ? HudRenderUtil.mixColor(combatant$withAlpha(0xFFFFFF, 245), combatant$withAlpha(theme.accent(), 255), 0.18f)
                : combatant$withAlpha(0xC5CCD6, 235);

        CombatantRenderSystem.ui().drawContext().submit(UiGlowComponent.roundedRectSoftShadow(x, y + 0.8f, size, size, radius,
                7.5f, 0.026f + hover * 0.012f, combatant$withAlpha(0x060810, 96)));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(x, y, size, size, radius, 1f,
                fillTop, fillTop, fillBottom, fillBottom));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectStrokeGradient(x + 0.5f, y + 0.5f, size - 1.0f, size - 1.0f,
                radius - 0.5f, 1f, 0.55f, HudRenderUtil.mixColor(stroke, 0xFFFFFFFF, 0.08f), stroke, 90f));
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("shield-user", centerX - 5.6f, centerY - 5.6f, 11.2f, 11.2f, SvgRenderOptions.overrideColor(iconColor)));
    }

    @Unique
    private static float combatant$animate(float current, float target, float dt, float speed) {
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, speed);
        return ScalarInterpolation.snapWithinIeee(next, target, 0.001f);
    }

    @Unique
    private static boolean combatant$inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Unique
    private static int combatant$withAlpha(int rgb, int alpha) {
        return (rgb & 0x00FFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
    }
    @Inject(method = "isAllowedInPortal", at = @At("HEAD"), cancellable = true)
    private void combatant$portalScreens$allowInPortal(CallbackInfoReturnable<Boolean> cir) {
        if (!RuntimeGate.canRunClientLogic()) return;
        PortalScreens module = Modules.get(PortalScreens.class);
        if (module != null && module.isEnabled()) {
            cir.setReturnValue(true);
        }
    }

    @WrapOperation(method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void combatant$containerBackground(Screen screen, GuiGraphicsExtractor graphics, Operation<Void> original) {
        int offset = 0;
        if (screen instanceof VanillaContainerMotion.Host host) {
            var motion = host.combatant$containerMotion();
            if (!motion.isSettled()) offset = motion.beginFrame(Util.getMillis(), VanillaContainerSlide.canAnimate(screen));
        }
        if (offset == 0) {
            original.call(screen, graphics);
            return;
        }
        combatant$translateContainer(graphics, offset, () -> original.call(screen, graphics));
    }

    @WrapOperation(method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
    private void combatant$containerContents(Screen screen, GuiGraphicsExtractor graphics, Operation<Void> original) {
        int offset = VanillaContainerMotion.displayedOffset(screen);
        if (offset == 0) {
            original.call(screen, graphics);
            return;
        }
        combatant$translateContainer(graphics, offset, () -> original.call(screen, graphics));
    }

    @WrapMethod(method = "extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    private void combatant$stationaryScreenBackground(GuiGraphicsExtractor graphics, Operation<Void> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        if (offset == 0) {
            original.call(graphics);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(0f, -offset);
            VanillaContainerMotion.withExtractionOffset(0, () -> original.call(graphics));
        } finally {
            pose.popMatrix();
        }
    }

    @Unique
    private static void combatant$translateContainer(GuiGraphicsExtractor graphics, int offset, Runnable task) {
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(0f, offset);
            VanillaContainerMotion.withExtractionOffset(offset, task);
        } finally {
            pose.popMatrix();
        }
    }
}
