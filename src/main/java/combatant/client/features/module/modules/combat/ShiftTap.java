/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import combatant.client.automation.Action;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.Actions;
import combatant.client.automation.AutomationRuntime;
import combatant.client.automation.AutomationTask;
import combatant.client.automation.actions.SprintTapAction;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.AttackEntityEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.combat.TapRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Collections;
import java.util.concurrent.ThreadLocalRandom;

@ModuleInfo(
        id = "shifttap",
        displayName = "ShiftTap",
        aliases = {"WTap", "SprintReset", "STap"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.LEGIT,
        description = "module.shifttap.description")
public final class ShiftTap extends Module {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("shiftTapMode", Mode.W_TAP, Mode.values());
    @SettingId("min_ticks") private final NumberValue<Integer> minTicks = new NumberValue<Integer>("shiftTapMinTicks", 1, 1, 6);
    @SettingId("max_ticks") private final NumberValue<Integer> maxTicks = new NumberValue<Integer>("shiftTapMaxTicks", 2, 1, 6);
    @SettingId("start_delay") private final NumberValue<Integer> startDelay = new NumberValue<Integer>("shiftTapStartDelay", 0, 0, 3);
    @SettingId("cooldown") private final NumberValue<Integer> cooldown = new NumberValue<Integer>("shiftTapCooldown", 6, 0, 40);
    @SettingId("chance") private final NumberValue<Integer> chance = new NumberValue<Integer>("shiftTapChance", 100, 0, 100);
    @SettingId("players_only") private final BooleanValue playersOnly = new BooleanValue("shiftTapPlayersOnly", false);

    private AutomationTask active;
    private long lastTapTick = Long.MIN_VALUE;

    @Override
    public void onDisable() {
        active = null;
        lastTapTick = Long.MIN_VALUE;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null || event.getPlayer() != player) return;
        if (!(event.getTarget() instanceof LivingEntity target) || !target.isAlive()) return;
        if (playersOnly.get() && !(target instanceof Player)) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        boolean tapActive = active != null && !active.isDone();
        if (!TapRules.shouldTap(player.isSprinting(), tapActive, player.tickCount, lastTapTick,
                cooldown.get(), chance.get(), random.nextDouble())) {
            return;
        }

        int ticks = TapRules.pickTicks(minTicks.get(), maxTicks.get(), random.nextDouble());
        Action tap = mode.get() == Mode.SNEAK_TAP ? SprintTapAction.sneak(ticks) : SprintTapAction.forwardRelease(ticks);
        int delay = startDelay.get();
        Action root = delay > 0 ? Actions.sequence("ShiftTap", Actions.waitTicks(delay), tap) : tap;

        active = AutomationTask.builder(this, "shifttap", root)
                .priority(ActionPriority.COMBAT)
                .yieldToManualInput(Collections.emptySet())
                .build();
        lastTapTick = player.tickCount;
        AutomationRuntime.INSTANCE.submit(active);
    }

    public enum Mode {
        W_TAP, SNEAK_TAP
    }
}
