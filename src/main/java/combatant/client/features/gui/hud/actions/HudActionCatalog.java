/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud.actions;

import combatant.client.features.module.Module;
import combatant.client.features.module.hud.HudActionData;
import combatant.client.features.module.modules.player.Offhand;
import combatant.client.features.module.modules.player.offhand.OffhandConsumer;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Registers built-in HUD action definitions and owns their presentation metadata. */
@ClientService
public final class HudActionCatalog implements ClientServiceProvider {
    public HudActionCatalog() {
    }

    @Override
    public void start(OwnerScope owner) {
        for (HudActionRegistry.Definition definition : definitions()) {
            HudActionRegistry.register(owner, definition);
        }
    }

    static List<HudActionRegistry.Definition> definitions() {
        return List.of(
                new HudActionRegistry.Definition("elytrahelper", "swap_elytra", "Elytra",
                        "Swap equipped chest item", "arrow-left-right", module -> {
                            if (!(module instanceof HudActionData.ElytraSwapSource source)) return null;
                            HudActionData.ElytraSwapStatus status = source.elytraSwapStatus();
                            return new HudActionRegistry.State(new ItemStack(Items.ELYTRA),
                                    status.swappable(), status.equipped() && status.swappable(), false, 0.0f);
                        }),
                new HudActionRegistry.Definition("elytrahelper", "use_firework", "Firework",
                        "Use rocket while gliding", "rocket", module -> {
                            if (!(module instanceof HudActionData.FireworkSource source)) return null;
                            HudActionData.FireworkStatus status = source.fireworkStatus();
                            return new HudActionRegistry.State(new ItemStack(Items.FIREWORK_ROCKET),
                                    status.available(), status.active(), status.aware(), status.cooldown());
                        }),
                new HudActionRegistry.Definition("windjump", "windjump", "Wind Jump",
                        "Jump using a wind charge", "wind", module -> {
                            if (!(module instanceof HudActionData.WindChargeSource source)) return null;
                            HudActionData.ChargeStatus status = source.windJumpStatus();
                            return new HudActionRegistry.State(new ItemStack(Items.WIND_CHARGE),
                                    status.available(), status.active(), status.aware(), status.cooldown());
                        }),
                new HudActionRegistry.Definition("windjump", "windthrow", "Wind Throw",
                        "Directional wind charge throw", "wind", module -> {
                            if (!(module instanceof HudActionData.WindChargeSource source)) return null;
                            HudActionData.ChargeStatus status = source.windThrowStatus();
                            return new HudActionRegistry.State(new ItemStack(Items.WIND_CHARGE),
                                    status.available(), status.active(), status.aware(), status.cooldown());
                        }),
                new HudActionRegistry.Definition("clickpearl", "clickpearl", "Pearl",
                        "Throw an ender pearl", "circle-dot", module -> {
                            if (!(module instanceof HudActionData.PearlSource source)) return null;
                            HudActionData.PearlStatus status = source.pearlStatus();
                            return new HudActionRegistry.State(new ItemStack(Items.ENDER_PEARL),
                                    status.eligible(), false, false, status.cooldown());
                        }),
                new HudActionRegistry.Definition("offhand", "consume", "Consume",
                        "Eat suitable food or an apple when offered", "apple", HudActionCatalog::offhandConsumeState));
    }

    private static HudActionRegistry.State offhandConsumeState(Module module) {
        if (!(module instanceof Offhand offhand)) return null;
        OffhandConsumer.OfferState offer = offhand.consumeOfferState();
        LocalPlayer player = Minecraft.getInstance().player;
        boolean ready = player != null && offhand.isEnabled() && offer.suggestedReady();
        boolean inProgress = player != null && (offer.forcingUse() || offer.offhandActive()
                || offer.useQueued() || offer.restoring()
                || offer.semiArmed() && player.tickCount <= offer.semiDeadlineTick());
        ItemStack display = inProgress && !offer.consumingStack().isEmpty()
                ? offer.consumingStack() : offer.suggestedStack();
        boolean linger = player != null && player.tickCount < offer.displayUntilTick();
        if (display.isEmpty() && linger) display = offer.consumingStack();
        float cooldown = player == null ? 0.0f
                : Math.max(0.0f, Math.min(1.0f,
                    (offer.lockedUntilTick() - player.tickCount)
                            / (float) Math.max(1, offer.consumeCooldownTicks())));
        float progress = inProgress && player != null && player.isUsingItem()
                ? Math.min(1.0f, player.getTicksUsingItem() / 32.0f) : 0.0f;
        return new HudActionRegistry.State(display, ready || inProgress || linger,
                inProgress, ready && offer.semiControl() && !inProgress, cooldown, inProgress, progress);
    }
}
