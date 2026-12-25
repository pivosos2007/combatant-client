/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.automation.AutomationRuntime;
import combatant.client.features.gui.mainmenu.CombatantProxyManagerScreen;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.gui.chat.BetterChatRenderer;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.impl.DynamicIsland;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.AimAssist;
import combatant.client.features.module.modules.visuals.Freecam;
import combatant.client.features.module.modules.visuals.FreeLook;
import combatant.client.features.module.modules.visuals.Zoom;
import combatant.client.runtime.RuntimeGate;
import combatant.client.input.InputKeys;
import combatant.client.input.event.MouseInputEvent;
import combatant.client.input.event.ScrollInputEvent;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.mixininterface.IMouseHandlerAccess;
import combatant.client.util.player.inventory.InventorySwap;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import combatant.client.features.gui.inventory.VanillaContainerSlide;
@Mixin(MouseHandler.class)
public class MouseHandlerMixin implements IMouseHandlerAccess {
    @org.spongepowered.asm.mixin.Shadow
    private double xpos;
    @org.spongepowered.asm.mixin.Shadow
    private double ypos;

    @Override
    public double combatant$xpos() {
        return xpos;
    }

    @Override
    public double combatant$ypos() {
        return ypos;
    }

    @WrapMethod(method = "onScroll")
    private void combatant$clientViewScroll(long window, double xOffset, double yOffset, Operation<Void> original) {
        InventorySwap.INSTANCE.beginClientView();
        try {
            original.call(window, xOffset, yOffset);
        } finally {
            InventorySwap.INSTANCE.endClientView();
        }
    }


    @Unique
    private double lastX;
    @Unique
    private double lastY;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_X = 8f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_Y = 8f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_W = 24f;
    @Unique
    private static final float COMBATANT_PROXY_BUTTON_H = 24f;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        ScrollInputEvent event = MinecraftInputAdapter.scroll(lastX, lastY, horizontal, vertical);
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (RuntimeGate.canRunClientLogic()
                && ModuleManager.isEnabled("clickgui")
                && ClientScreen.current() == null) {
            ClickGuiRenderer.onMouseScroll(lastX, lastY, vertical);
            ci.cancel();
            return;
        }
        if (RuntimeGate.canRunHud()
                && ClientScreen.current(net.minecraft.client.Minecraft.getInstance()) instanceof net.minecraft.client.gui.screens.ChatScreen) {
            if (BetterChatRenderer.onScroll(vertical)) {
                ci.cancel();
            }
        }
        if (RuntimeGate.canRunClientLogic() && ClientScreen.current() == null) {
            Zoom zoom = Modules.get(Zoom.class);
            if (zoom != null && zoom.onScroll(vertical)) {
                ci.cancel();
                return;
            }
            Freecam freecam = Modules.get(Freecam.class);
            if (freecam != null && freecam.onScroll(vertical)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void betterChat$mouseButton(long window, MouseButtonInfo input, int action, CallbackInfo ci) {
        MouseInputEvent event = MinecraftInputAdapter.mouse(action, input, lastX, lastY);
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }

        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (RuntimeGate.canRunHud() && mc != null) {
            boolean pressed = event.action().isDown();
            int button = event.key().physicalKey();
            if (pressed && button == InputKeys.MOUSE_LEFT && ClientScreen.current() instanceof JoinMultiplayerScreen screen) {
                double scale = Math.max(1.0, mc.getWindow().getGuiScale());
                float mx = (float) (combatant.client.input.MousePosition.xpos(mc) / scale);
                float my = (float) (combatant.client.input.MousePosition.ypos(mc) / scale);
                if (combatant$proxyButtonHit(mx, my)) {
                    ClientScreen.show(mc, new CombatantProxyManagerScreen(screen));
                    ci.cancel();
                    return;
                }
            }
            if (ClientScreen.current() instanceof net.minecraft.client.gui.screens.ChatScreen) {
                double mx = combatant.client.input.MousePosition.xpos(mc);
                double my = combatant.client.input.MousePosition.ypos(mc);
                if (BetterChatRenderer.onMouseButton(mx, my, button, pressed)) {
                    ci.cancel();
                    return;
                }
            }
            if ((ClientScreen.current() instanceof net.minecraft.client.gui.screens.ChatScreen
                    || DynamicIsland.shouldRenderInScreenOverlay(ClientScreen.current()))
                    && StaticHudElementRegistry.handleMouseButton(button, pressed)) {
                ci.cancel();
            }
        }
        if (ci.isCancelled()) return;
        if (RuntimeGate.canRunClientLogic()
                && ModuleManager.isEnabled("clickgui")
                && ClientScreen.current() == null) {
            ClickGuiRenderer.onMouseButton(lastX, lastY, event.key().physicalKey(), event.action().isDown());

            ci.cancel();
        }
    }

    @Unique
    private static boolean combatant$proxyButtonHit(float mx, float my) {
        return mx >= COMBATANT_PROXY_BUTTON_X
                && mx <= COMBATANT_PROXY_BUTTON_X + COMBATANT_PROXY_BUTTON_W
                && my >= COMBATANT_PROXY_BUTTON_Y
                && my <= COMBATANT_PROXY_BUTTON_Y + COMBATANT_PROXY_BUTTON_H;
    }

    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void clickGuiCursorMove(long window, double x, double y, double deltaX, double deltaY, CallbackInfo ci) {

        Minecraft mc = Minecraft.getInstance();

        // Always track last mouse position
        lastX = x;
        lastY = y;
        MinecraftInputAdapter.mouseMoved(x, y);

        if (RuntimeGate.canRunClientLogic()
                && ModuleManager.isEnabled("clickgui")
                && ClientScreen.current() == null) {
            ClickGuiRenderer.onMouseMove(x, y);
            ci.cancel();
            return;
        }

        if (RuntimeGate.canRunHud()
                && ClientScreen.current() instanceof net.minecraft.client.gui.screens.ChatScreen) {
            BetterChatRenderer.onMouseMove(x, y);
        }
    }

    @WrapOperation(
            method = "turnPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"
            )
    )
    private void freecam$look(LocalPlayer player, double dx, double dy, Operation<Void> original) {
        if (!RuntimeGate.canRunClientLogic()) {
            original.call(player, dx, dy);
            return;
        }

        Freecam fc = Modules.get(Freecam.class);
        FreeLook freeLook = Modules.get(FreeLook.class);

        if (fc != null && fc.isEnabled() && fc.isCameraInput()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.options == null) {
                original.call(player, dx, dy);
                return;
            }

            double sens = mc.options.sensitivity().get();
            double f = sens * 0.6 + 0.2;
            double scale = f * f * f * 8.0;

            float yawDelta = (float) (dx * scale * 0.15F);
            float pitchDelta = (float) (dy * scale * 0.15F);

            fc.camYaw += yawDelta;
            fc.camPitch += pitchDelta;
            fc.camPitch = Math.clamp(fc.camPitch, -90.0F, 90.0F);
            return;
        }

        if (freeLook != null && freeLook.captureMouseInput()) {
            freeLook.turnCamera(dx, dy);
            return;
        }

        // Notify direct-camera aim assistance only for physical mouse motion.
        // Its own player.turn() calls bypass MouseHandler and cannot feed back.
        AimAssist aimAssist = Modules.get(AimAssist.class);
        if (aimAssist != null && aimAssist.isEnabled()) {
            aimAssist.onManualMouseTurn(dx, dy);
        }
        AutomationRuntime.INSTANCE.onManualMouseTurn(dx, dy);
        original.call(player, dx, dy);
    }

    @ModifyExpressionValue(
            method = "turnPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",
                    ordinal = 0
            )
    )
    private Object combatant$zoomSensitivity(Object original) {
        Zoom zoom = Modules.get(Zoom.class);
        if (!RuntimeGate.canRunClientLogic() || zoom == null || !zoom.isEnabled() || !zoom.shouldApplyZoom())
            return original;

        if (!(original instanceof Double originalValue)) return original;

        float divisor = zoom.getZoomDivisor();
        if (divisor <= 1.0f) return original;

        float percent = zoom.getSensitivityPercent() / 100.0f;
        double factor = Mth.lerp(percent, 1.0f, divisor);
        if (factor <= 0.0001) return original;
        return originalValue / factor;
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
    private boolean combatant$containerClick(Screen screen, MouseButtonEvent event, boolean doubleClick,
                                             Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event), doubleClick);
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"))
    private boolean combatant$containerRelease(Screen screen, MouseButtonEvent event, Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event));
    }

    @WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
    private boolean combatant$containerScroll(Screen screen, double x, double y, double dx, double dy,
                                              Operation<Boolean> original) {
        return original.call(screen, x, VanillaContainerMotion.localY(screen, y), dx, dy);
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseMoved(DD)V"))
    private void combatant$containerMouseMoved(Screen screen, double x, double y, Operation<Void> original) {
        original.call(screen, x, VanillaContainerMotion.localY(screen, y));
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"))
    private boolean combatant$containerDrag(Screen screen, MouseButtonEvent event, double dx, double dy,
                                            Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event), dx, dy);
    }
}
