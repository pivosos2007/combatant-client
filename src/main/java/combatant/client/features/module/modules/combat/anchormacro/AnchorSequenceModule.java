/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.anchormacro;

import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.automation.Action;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.ActionResult;
import combatant.client.automation.AutomationRuntime;
import combatant.client.automation.AutomationTask;
import combatant.client.automation.actions.InteractBlockAction;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.modules.combat.anchormacro.AnchorSlotPicker.DetonatorPreference;
import combatant.client.input.CombatantInput;
import combatant.client.input.InputScope;
import combatant.client.util.aiming.features.MovementCorrection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;
import java.util.Set;

/**
 * Shared shell of the crosshair anchor macros: trigger handling (bound key or held use key), one runtime task at a
 * time, the settings every sequence needs, and the failure notifications. Subclasses decide which anchors the looked-at
 * block turns into and in which order they are placed, charged and detonated.
 */
public abstract class AnchorSequenceModule extends Module {
    /** What starts a sequence. */
    public enum Trigger {
        /** The bound key is held. */
        KEY,
        /** The use key (right mouse button) is held. */
        USE_KEY
    }

    private static final Set<String> REPORTED = Set.of(
            "NO_ANCHOR_ITEM", "NO_GLOWSTONE", "NO_DETONATOR", "OFFHAND_FUEL",
            AnchorSteps.UNSAFE, AnchorSteps.DRIFT, AnchorSteps.UNREACHABLE);

    protected final Minecraft mc = Minecraft.getInstance();

    @SettingId private final EnumValue<Trigger> trigger = new EnumValue<>("trigger", Trigger.KEY, Trigger.values());
    @BindSetting @SettingId private final ActionBind key = new ActionBind(new KeyBindValue("key", "NONE"), BindMode.HOLD)
            .visibleWhen(() -> trigger.get() == Trigger.KEY);
    @SettingId private final NumberValue<Double> range = new NumberValue<Double>("range", 4.5D, 1.0D, 6.0D);
    @SettingId private final NumberValue<Double> wallRange = new NumberValue<Double>("wall_range", 0.0D, 0.0D, 6.0D);
    @SettingId private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("movement_correction", MovementCorrection.SILENT, MovementCorrection.values());
    @SettingId private final NumberValue<Integer> stepDelay = new NumberValue<Integer>("step_delay", 1, 0, 10);
    @SettingId private final NumberValue<Integer> charges = new NumberValue<Integer>("charges", 1, 1, 4);
    @SettingId private final EnumValue<DetonatorPreference> detonator = new EnumValue<>("detonator", DetonatorPreference.TOTEM, DetonatorPreference.values());
    @SettingId private final NumberValue<Float> maxSelfDamage = new NumberValue<Float>("max_self_damage", 8.0f, 0.0f, 36.0f);
    @SettingId private final NumberValue<Integer> selfPredictTicks = new NumberValue<Integer>("self_predict_ticks", 0, 0, 10);
    @SettingId private final BooleanValue allowTotemPop = new BooleanValue("allow_totem_pop", false);
    @SettingId private final BooleanValue repeat = new BooleanValue("repeat", false);
    @SettingId private final NumberValue<Integer> cooldown = new NumberValue<Integer>("cooldown", 5, 0, 40).visibleWhen(repeat::get);

    private AutomationTask task;
    private boolean armed = true;
    private int ticks;
    private int nextStartTick;

    /** The sequence for the looked-at block, or null when it cannot be used (the module reports why itself). */
    protected abstract Action buildSequence(LocalPlayer player, ClientLevel level, BlockHitResult look,
                                            AnchorSteps steps, int delayTicks);

    @Override
    public void onEnable() {
        task = null;
        armed = true;
        nextStartTick = 0;
    }

    @Override
    public void onDisable() {
        AutomationRuntime.INSTANCE.cancelOwner(this, "disabled");
        task = null;
        armed = true;
        nextStartTick = 0;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        ticks++;

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            if (task != null) {
                AutomationRuntime.INSTANCE.cancelOwner(this, "world_change");
                task = null;
            }
            armed = true;
            nextStartTick = 0;
            return;
        }
        if (task != null && !task.isDone()) return;

        if (!triggerHeld()) {
            armed = true;
            return;
        }
        if (player.isUsingItem()) return;
        if ((!armed && !repeat.get()) || ticks < nextStartTick) return;
        // Respawn anchors only explode outside the Nether.
        if (level.dimension() == Level.NETHER) return;
        if (!(mc.hitResult instanceof BlockHitResult look) || look.getType() != HitResult.Type.BLOCK) return;

        Action root = buildSequence(player, level, look, new AnchorSteps(stepsConfig()), stepDelay.get());
        if (root == null) return;
        armed = false;
        task = AutomationRuntime.INSTANCE.submit(AutomationTask.builder(this, name(), root)
                .priority(ActionPriority.COMBAT)
                .onFinish(this::onTaskFinished)
                .build());
    }

    private void onTaskFinished(AutomationTask finished) {
        task = null;
        nextStartTick = ticks + cooldown.get();
        ActionResult result = finished.result();
        if (result.isFailure() && REPORTED.contains(result.detail())) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AnchorSequenceModule.class, NotificationMessage.Severity.WARNING, I18n.get("notification.anchormacro.stopped." + result.detail().toLowerCase(Locale.ROOT))));
        }
    }

    private boolean triggerHeld() {
        if (trigger.get() == Trigger.USE_KEY) return mc.options.keyUse.isDown();
        if (key.isNone()) return false;
        return key.isHeld();
    }

    protected final int chargesTarget() {
        return charges.get();
    }

    private AnchorSteps.Config stepsConfig() {
        double reach = effectiveRange();
        double wall = Math.min(wallRange.get(), interactionRange());
        // Every click needs a server-received rotation that hits the clicked face (Grim RotationPlace), so the
        // clickless NO_ROTATION mode is not offered.
        PlacementRotationMode mode = PlacementRotationMode.NORMAL;
        // The swapped slot stays selected until the next step took over.
        int slotReset = stepDelay.get() + 2;
        PlacementConstraints placement = new PlacementConstraints(reach, wall, mode, movementCorrection.get(),
                false, 1, slotReset, slotReset, true, 0);
        InteractBlockAction.Settings interact = new InteractBlockAction.Settings(
                reach, wall, mode, movementCorrection.get(), slotReset, true, 20);
        return new AnchorSteps.Config(this, charges.get(), detonator.get(), maxSelfDamage.get(),
                selfPredictTicks.get(), allowTotemPop.get(), placement, interact);
    }

    /** The range setting, capped at the block interaction range the server measures every click against. */
    protected final double effectiveRange() {
        return Math.min(range.get(), interactionRange());
    }

    private double interactionRange() {
        LocalPlayer player = mc.player;
        return player != null ? player.blockInteractionRange() : Double.MAX_VALUE;
    }

    protected final void warn(String key) {
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AnchorSequenceModule.class, NotificationMessage.Severity.WARNING, I18n.get(key)));
    }
}
