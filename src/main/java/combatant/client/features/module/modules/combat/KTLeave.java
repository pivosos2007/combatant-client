/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;
import java.util.List;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.player.Offhand;
import combatant.client.features.relations.CategoryRules;
import combatant.client.features.relations.CategoryType;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.target.TargetingUtil;
import combatant.client.util.pvp.client.CooldownsState;
import combatant.client.util.pvp.opponents.TotemPopCounter;

@ModuleInfo(
        id = "ktleave",
        displayName = "KTLeave",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.PROTECT,
        description = "module.ktleave.description")
public final class KTLeave extends Module {
    private static final String ACTION_LEAVE = "leave";
    private static final BooleanGroupValue.Member CONDITION_LOW_HEALTH = BooleanGroupValue.Member.of("low_health", true);
    private static final BooleanGroupValue.Member CONDITION_NO_TOTEMS = BooleanGroupValue.Member.of("no_totems", false);
    private static final BooleanGroupValue.Member CONDITION_NEARBY_CRYSTAL = BooleanGroupValue.Member.of("nearby_crystal", false);
    private static final BooleanGroupValue.Member CONDITION_STAFF = BooleanGroupValue.Member.of("staff", false);
    private static final BooleanGroupValue.Member CONDITION_NEARBY_PLAYER = BooleanGroupValue.Member.of("nearby_player", false);
    private static final BooleanGroupValue.Member CONDITION_TOTEM_POPS = BooleanGroupValue.Member.of("totem_pops", false);

    @SettingId("conditions") private final BooleanGroupValue conditions = new BooleanGroupValue("ktLeaveConditions", defaultConditions());
    @CommonSetting({"player.health_threshold", "pause_health", "health_threshold"}) @SettingId("hp_threshold") private final NumberValue<Integer> hpThreshold = new NumberValue<Integer>("ktLeaveHpThreshold", 6, 1, 20).visibleWhen(() -> conditions.get(CONDITION_LOW_HEALTH));
    @SettingId("include_absorption") private final BooleanValue includeAbsorption = new BooleanValue("ktLeaveIncludeAbsorption", true).visibleWhen(() -> conditions.get(CONDITION_LOW_HEALTH));
    @SettingId("pop_threshold") private final NumberValue<Integer> popThreshold = new NumberValue<Integer>("ktLeavePopThreshold", 3, 1, 10).visibleWhen(() -> conditions.get(CONDITION_TOTEM_POPS));
    @SettingId("nearby_player_range") private final NumberValue<Float> nearbyPlayerRange = new NumberValue<Float>("ktLeaveNearbyPlayerRange", 10.0F, 1.0F, 100.0F).visibleWhen(() -> conditions.get(CONDITION_NEARBY_PLAYER));
    @SettingId("crystal_range") private final NumberValue<Float> crystalRange = new NumberValue<Float>("ktLeaveCrystalRange", 6.0F, 1.0F, 16.0F).visibleWhen(() -> conditions.get(CONDITION_NEARBY_CRYSTAL));
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("ktLeaveMode", Mode.LEGIT, Mode.values());
    @SettingId("totem_mode") private final EnumValue<TotemMode> totemMode = new EnumValue<>("ktLeaveTotemMode", TotemMode.OFFHAND, TotemMode.values());
    @SettingId("leave_delay_ms") private final NumberValue<Integer> leaveDelayMs = new NumberValue<Integer>("ktLeaveDelayMs", 250, 0, 5000);
    @SettingId("packet_fallback_ms") private final NumberValue<Integer> packetFallbackMs = new NumberValue<Integer>("ktLeavePacketFallbackMs", 1500, 0, 5000).visibleWhen(() -> mode.get() == Mode.PACKET_KICK);
    @SettingId("join_cooldown_ms") private final NumberValue<Integer> joinCooldownMs =
            new NumberValue<Integer>("ktLeaveJoinCooldownMs", 1500, 0, 60000);

    private final Minecraft mc = Minecraft.getInstance();
    private ClientLevel lastWorld;
    private boolean pendingTrigger;
    private boolean leaveScheduled;
    private boolean packetKickSent;
    private boolean manualLeaveScheduled;
    private long joinCooldownUntilMs;
    private long leaveAtMs;
    private long manualLeaveAtMs;
    private long packetFallbackAtMs;
    private boolean armedInPvp;

    @SettingId(ACTION_LEAVE) @BindSetting private final combatant.client.config.values.ActionBind leaveBind =
            new ActionBind(new KeyBindValue(ACTION_LEAVE, "NONE"), BindMode.PRESS);

    public KTLeave() {
    }

    @Override
    public void onDisable() {
        resetState();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null || mc.getConnection() == null) {
            resetState();
            return;
        }

        long now = Util.getMillis();
        if (mc.level != lastWorld) {
            resetState();
            lastWorld = mc.level;
            joinCooldownUntilMs = now + joinCooldownMs.get();
            // The pop counter keeps entries for minutes; without this, rejoining would leave again at once.
            TotemPopCounter.reset(mc.player.getUUID());
            return;
        }

        if (leaveBind.isPressedOnce()) {
            manualLeaveScheduled = true;
            manualLeaveAtMs = now + leaveDelayMs.get();
        }

        if (packetKickSent) {
            if (packetFallbackMs.get() > 0 && now >= packetFallbackAtMs) {
                disconnectNormally();
            }
            return;
        }

        if (manualLeaveScheduled) {
            if (now >= manualLeaveAtMs) {
                executeConfiguredLeave(now);
            }
            return;
        }

        if (now < joinCooldownUntilMs) {
            return;
        }

        TriggerState trigger = evaluateTriggers(mc.player);
        if (!trigger.any()) {
            clearTriggerState();
            return;
        }

        if (trigger.lowHealthOnly() && shouldHoldForTotem(mc.player)) {
            clearTriggerState();
            return;
        }

        if (CooldownsState.MANAGER.isInPvp()) {
            pendingTrigger = true;
            armedInPvp = true;
            leaveScheduled = false;
            return;
        }
        if (!armedInPvp && trigger.lowHealthOnly()) {
            return;
        }

        pendingTrigger = true;
        executeLeave(now);
    }

    private TriggerState evaluateTriggers(LocalPlayer player) {
        boolean lowHealth = conditions.get(CONDITION_LOW_HEALTH) && currentHealth(player) <= hpThreshold.get();
        boolean noTotems = conditions.get(CONDITION_NO_TOTEMS) && !hasAnyTotem(player);
        boolean nearbyCrystal = conditions.get(CONDITION_NEARBY_CRYSTAL) && hasNearbyCrystal(player);
        boolean staff = conditions.get(CONDITION_STAFF) && hasStaffNearby(player);
        boolean nearbyPlayer = conditions.get(CONDITION_NEARBY_PLAYER) && hasNearbyTargetPlayer();
        boolean totemPops = conditions.get(CONDITION_TOTEM_POPS)
                && TotemPopCounter.getCount(player.getUUID()) >= popThreshold.get();
        return new TriggerState(lowHealth, noTotems, nearbyCrystal, staff, nearbyPlayer, totemPops);
    }

    private boolean hasAnyTotem(LocalPlayer player) {
        return isTotemHeld(player) || hasTotemInInventory(player);
    }

    private boolean hasNearbyCrystal(LocalPlayer player) {
        if (mc.level == null || player == null) return false;
        double range = crystalRange.get();
        return !mc.level.getEntitiesOfClass(
                EndCrystal.class,
                player.getBoundingBox().inflate(range),
                crystal -> crystal != null && !crystal.isRemoved()
        ).isEmpty();
    }

    private boolean hasStaffNearby(LocalPlayer player) {
        if (mc.level == null || player == null) return false;
        for (Player other : mc.level.players()) {
            if (other == null || other == player || !other.isAlive() || other.isRemoved()) continue;
            if (CategoryRules.determine(other.getGameProfile().name()) == CategoryType.STAFF) return true;
        }
        return false;
    }

    private boolean hasNearbyTargetPlayer() {
        return TargetingUtil.findBestTarget(
                mc,
                new TargetingUtil.TargetingSettings(
                        nearbyPlayerRange.get(),
                        180.0F,
                        true,
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        TargetingUtil.TargetPriority.DISTANCE
                )
        ) != null;
    }

    private void executeLeave(long now) {
        if (!pendingTrigger || mc.getConnection() == null) {
            return;
        }

        if (!leaveScheduled) {
            leaveScheduled = true;
            leaveAtMs = now + leaveDelayMs.get();
            return;
        }
        if (now < leaveAtMs) {
            return;
        }

        executeConfiguredLeave(now);
    }

    private void executeConfiguredLeave(long now) {
        if (mode.get() == Mode.PACKET_KICK && !mc.hasSingleplayerServer()) {
            sendKickPackets(now);
            return;
        }
        disconnectNormally();
    }

    private boolean shouldHoldForTotem(LocalPlayer player) {
        TotemMode guardMode = totemMode.get();
        if (guardMode == TotemMode.OFF) {
            return false;
        }
        if (player == null) {
            return false;
        }

        if (isTotemHeld(player)) {
            return guardMode == TotemMode.OFFHAND
                    || guardMode == TotemMode.HELD
                    || guardMode == TotemMode.INVENTORY;
        }

        return switch (guardMode) {
            case OFFHAND -> canOffhandHandleNow(player);
            case INVENTORY -> hasTotemInInventory(player);
            case HELD, OFF -> false;
        };
    }

    private boolean canOffhandHandleNow(LocalPlayer player) {
        Offhand offhand = Modules.get(Offhand.class);
        if (offhand == null || !offhand.isEnabled()) {
            return false;
        }
        if (offhand.isTotemSwapPending()) {
            return true;
        }
        return offhand.shouldHoldTotemNow(player) && offhand.canProvideTotemNow(player);
    }

    private boolean isTotemHeld(LocalPlayer player) {
        return player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                || player.getMainHandItem().is(Items.TOTEM_OF_UNDYING);
    }

    private boolean hasTotemInInventory(LocalPlayer player) {
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                return true;
            }
        }
        return false;
    }

    private void clearTriggerState() {
        pendingTrigger = false;
        armedInPvp = false;
        leaveScheduled = false;
    }

    private int currentHealth(LocalPlayer player) {
        float hp = player.getHealth();
        if (includeAbsorption.get()) {
            hp += player.getAbsorptionAmount();
        }
        return Math.round(hp);
    }

    private void sendKickPackets(long now) {
        Connection connection = mc.getConnection().getConnection();
        if (connection == null || !connection.isConnected()) {
            return;
        }

        int seed = (int) System.nanoTime();
        BlinkManager.INSTANCE.sendSilently(new ServerboundPongPacket(seed ^ 0x5A5A5A5A));
        BlinkManager.INSTANCE.sendSilently(new ServerboundPongPacket(Integer.MIN_VALUE + (seed & 0xFFFF)));
        BlinkManager.INSTANCE.sendSilently(new ServerboundPongPacket(Integer.MAX_VALUE - (seed & 0xFFFF)));

        packetKickSent = true;
        packetFallbackAtMs = now + packetFallbackMs.get();
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(KTLeave.class, NotificationMessage.Severity.INFO, "KTLeave packet kick sent"));
    }

    private void disconnectNormally() {
        if (mc.getConnection() == null) {
            return;
        }
        mc.getConnection().getConnection().disconnect(Component.empty());
    }

    private void resetState() {
        pendingTrigger = false;
        armedInPvp = false;
        leaveScheduled = false;
        packetKickSent = false;
        manualLeaveScheduled = false;
        leaveAtMs = 0L;
        manualLeaveAtMs = 0L;
        packetFallbackAtMs = 0L;
    }

    private static List<BooleanGroupValue.Member> defaultConditions() {
        return List.of(
                CONDITION_LOW_HEALTH,
                CONDITION_NO_TOTEMS,
                CONDITION_NEARBY_CRYSTAL,
                CONDITION_STAFF,
                CONDITION_NEARBY_PLAYER,
                CONDITION_TOTEM_POPS);
    }

    private record TriggerState(
            boolean lowHealth,
            boolean noTotems,
            boolean nearbyCrystal,
            boolean staff,
            boolean nearbyPlayer,
            boolean totemPops
    ) {
        private boolean any() {
            return lowHealth || noTotems || nearbyCrystal || staff || nearbyPlayer || totemPops;
        }

        private boolean lowHealthOnly() {
            return lowHealth && !noTotems && !nearbyCrystal && !staff && !nearbyPlayer && !totemPops;
        }
    }

    public enum Mode implements EnumValue.IdProvider {
        LEGIT("legit"),
        PACKET_KICK("packet_kick");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum TotemMode implements EnumValue.IdProvider, EnumValue.AliasProvider {
        OFF("off"),
        OFFHAND("offhand", "auto_totem"),
        HELD("held"),
        INVENTORY("inventory");

        private final String id;
        private final java.util.List<String> aliases;

        TotemMode(String id, String... aliases) {
            this.id = id;
            this.aliases = java.util.List.of(aliases);
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public java.util.List<String> aliases() {
            return aliases;
        }
    }
}
