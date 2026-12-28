/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import combatant.client.util.target.TargetingUtil;
import combatant.client.util.target.TargetManager;
import combatant.client.util.projectile.TrajectoryInfo;
import combatant.client.util.projectile.SituationalProjectileAngleCalculator;
import combatant.client.util.projectile.ProjectileTarget;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.util.player.TeleportImpulseTracker;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.CommonSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.util.projectile.PearlTrajectoryPredictor;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.aiming.RestrictedSingleUseAction;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapRequest;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Follows predicted pearl landings, or runs the original wind-charge combo on a bind. */
@ModuleInfo(
        id = "pearlcatch",
        displayName = "Pearl Cat",
        aliases = {"PearlWind", "WindCatch", "TargetPearl", "FollowPearl"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK,
        description = "module.pearlcatch.description")
public final class PearlCatch extends Module {

    private static final String ACTION_TRIGGER = "pearl_catch";
    private static final int ROTATION_PRIORITY = 55;
    /** Ticks a deferred start (e.g. fromInventory movement-lock or rotation conflict) may wait before aborting. */
    private static final int START_TIMEOUT_TICKS = 12;
    /** Ticks the downward aim (or deferred wind-charge throw) may take before giving up. */
    private static final int AIM_TIMEOUT_TICKS = 12;
    private static final BooleanGroupValue.Member FRICTION_GUIDANCE = BooleanGroupValue.Member.of("friction_guidance", false);
    private static final BooleanGroupValue.Member REQUIRE_LANDING = BooleanGroupValue.Member.of("require_landing", true);

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("follow") private final BooleanValue follow = new BooleanValue("pearlCatchFollow", true);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue filters =
            TargetFilterValue.builder(true).build("pearlCatchTargets");
    private final Set<UUID> handled = new HashSet<>();
    private Candidate candidate;
    private int followTick;
    private int cooldown;
    @SettingId("activation") private final EnumValue<Activation> activation =
            new EnumValue<>("pearlCatchActivation", Activation.AUTO, Activation.values());
    @SettingId("target_mode") private final EnumValue<TargetMode> targetMode =
            new EnumValue<>("pearlCatchTargetMode", TargetMode.ALL, TargetMode.values());
    @SettingId("trigger_distance") private final NumberValue<Float> triggerDistance =
            new NumberValue<>("pearlCatchTriggerDistance", 6.0f, 3.0f, 15.0f);
    @SettingId("cooldown_ticks") private final NumberValue<Integer> cooldownTicks =
            new NumberValue<>("pearlCatchCooldownTicks", 20, 5, 60);
    @SettingId("simulation_ticks") private final NumberValue<Integer> simulationTicks =
            new NumberValue<>("pearlCatchSimulationTicks", 100, 20, 160);

    @SettingId("teleport_options") private final BooleanGroupValue teleportOptions =
            new BooleanGroupValue("pearlCatchTeleportOptions", List.of(FRICTION_GUIDANCE, REQUIRE_LANDING));

    public boolean isFrictionGuidanceEnabled() {
        return follow.get() && teleportOptions.get(FRICTION_GUIDANCE);
    }


    @SettingId("wind_delay") private final NumberValue<Integer> windDelay = new NumberValue<Integer>("pearlCatchWindDelay", 2, 1, 10);
    @SettingId("aim_down") private final BooleanValue aimDown = new BooleanValue("pearlCatchAimDown", true);
    @SettingId("from_inventory") private final BooleanValue fromInventory = new BooleanValue("pearlCatchFromInventory", true);
    @SettingId("switch_back") private final BooleanValue switchBack = new BooleanValue("pearlCatchSwitchBack", true);
    @SettingId("notifications") private final BooleanValue notifications = new BooleanValue("pearlCatchNotifications", true);

    private Stage stage = Stage.IDLE;
    private int wait;
    private int startTicks;
    private int aimTicks;
    private boolean pendingTrigger;
    @SettingId(ACTION_TRIGGER) @BindSetting private final combatant.client.config.values.ActionBind triggerBind =
            new ActionBind(new KeyBindValue(ACTION_TRIGGER, "NONE"), BindMode.PRESS);

    public PearlCatch() {
    }

    @Override
    public void onDisable() {
        cooldown = 0;
        handled.clear();
        reset();
    }

    boolean isFollowing() {
        return isEnabled() && follow.get();
    }

    Stage stage() {
        return stage;
    }

    boolean hasPendingTrigger() {
        return pendingTrigger;
    }

    int startTicks() {
        return startTicks;
    }

    int aimTicks() {
        return aimTicks;
    }

    Candidate candidate() {
        return candidate;
    }

    boolean isHandled(UUID pearlId) {
        return pearlId != null && handled.contains(pearlId);
    }

    @Override
    public void onTick() {
        boolean pressed = triggerBind.isPressedOnce();
        if (!isEnabled()) return;

        LocalPlayer player = mc == null ? null : mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || !player.isAlive()) {
            cooldown = 0;
            handled.clear();
            reset();
            return;
        }

        if (cooldown > 0) cooldown--;
        if (follow.get()) {
            if (stage != Stage.IDLE || pendingTrigger) reset();
            if (cooldown > 0 || !isActivationReady()) {
                if (candidate != null) reset();
                return;
            }
            if (candidate != null) {
                if (!validCandidate(player)) reset();
                return;
            }
            if (!ready(player) || !has(Items.ENDER_PEARL)) return;
            var pearls = ClientWorldView.of(mc.level).liveObservedEntities(ThrownEnderpearl.class, Entity::isAlive);
            pruneHandled(pearls, handled);
            if (pearls.isEmpty() || hasOwnPearl(player, pearls)) return;
            candidate = findCandidate(mc, player, pearls, handled, filters,
                    targetMode.get() == TargetMode.CURRENT, simulationTicks.get(), triggerDistance.get());
            if (candidate != null) {
                followTick = player.tickCount;
            }
            return;
        }
        if (candidate != null) reset();
        switch (stage) {
            case IDLE -> {
                if (pressed) pendingTrigger = true;
            }
            case STARTING -> {
                if (++startTicks > START_TIMEOUT_TICKS) {
                    reset();
                }
            }
            case WAITING -> {
                // Handled in RotationUpdateEvent.PRE so item use never goes out post-movement (BadPackets R/X).
                if (wait <= 0 && ++aimTicks > AIM_TIMEOUT_TICKS) {
                    warn("notification.pearlcatch.aim_failed");
                    reset();
                }
            }
            case AIMING -> {
                if (++aimTicks > AIM_TIMEOUT_TICKS) {
                    warn("notification.pearlcatch.aim_failed");
                    reset();
                }
            }
        }
    }

    @EventHandler(priority = 20)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.PRE || !isEnabled()) return;
        LocalPlayer player = mc == null ? null : mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || !player.isAlive()) return;
        if (follow.get()) {
            if (candidate == null) return;
            if (!validCandidate(player)) {
                reset();
                return;
            }
            Candidate selected = candidate;
            RotationManager.INSTANCE.setRotationTarget(new RotationTarget(
                    selected.rotation(), selected.pearl(), List.of(), 2, 4.0f, false,
                    MovementCorrection.SILENT, new RestrictedSingleUseAction(() -> followPearl(selected))),
                    ROTATION_PRIORITY, this);
            return;
        }
        if (stage == Stage.IDLE && pendingTrigger) {
            pendingTrigger = false;
            stage = Stage.STARTING;
            startTicks = 0;
        }
        if (stage == Stage.STARTING) {
            start(player);
            return;
        }
        if (stage == Stage.WAITING) {
            if (wait > 0 && --wait > 0) return;
            if (!has(Items.WIND_CHARGE)) {
                warn("notification.pearlcatch.no_wind_charge");
                reset();
                return;
            }
            if (!aimDown.get()) {
                if (!hasUnrelatedRotationOwner() && use(Items.WIND_CHARGE)) {
                    reset();
                }
                return;
            }
            stage = Stage.AIMING;
            aimTicks = 0;
        }
        if (stage != Stage.AIMING) return;
        RotationTarget target = new RotationTarget(
                new Rotation(player.getYRot(), 90.0f),
                null,
                List.of(),
                2,
                4.0f,
                false,
                MovementCorrection.SILENT,
                new RestrictedSingleUseAction(this::throwWindCharge)
        );
        RotationManager.INSTANCE.setRotationTarget(target, ROTATION_PRIORITY, this);
    }

    private boolean ready(LocalPlayer player) {
        return ClientScreen.current() == null && !player.isUsingItem() && !player.isSpectator()
                && !player.getCooldowns().isOnCooldown(Items.ENDER_PEARL.getDefaultInstance());
    }

    private boolean validCandidate(LocalPlayer player) {
        int age = player.tickCount - followTick;
        return age >= 0 && age <= 6 && candidate.pearl().level() == mc.level
                && candidate.pearl().isAlive() && ready(player);
    }

    private void followPearl(Candidate selected) {
        if (selected != candidate || !isFollowing()) return;
        LocalPlayer player = mc == null ? null : mc.player;
        if (player == null || !validCandidate(player) || hasOwnPearl(mc) || !has(Items.ENDER_PEARL)) {
            reset();
            return;
        }
        Rotation aim = RotationManager.INSTANCE.getCurrentRotation();
        if (aim == null) aim = selected.rotation();
        var landing = PearlTrajectoryPredictor.nominal(player, aim.yaw(), aim.pitch(), simulationTicks.get()).impact();
        if (landing == null || landing.worldBorder() || landing.block() == null
                || landing.position().distanceToSqr(selected.impact()) > 4.0) {
            return;
        }
        if (use(Items.ENDER_PEARL)) {
            handled.add(selected.pearl().getUUID());
            Entity owner = selected.pearl().getOwner();
            TeleportImpulseTracker.INSTANCE.markTargetPearl(selected.impact(),
                    owner == null ? null : owner.getUUID(), player.tickCount,
                    teleportOptions.get(REQUIRE_LANDING));
            cooldown = cooldownTicks.get();
            reset();
        }
    }

    private void start(LocalPlayer player) {
        if (!has(Items.ENDER_PEARL)) {
            warn("notification.pearlcatch.no_pearl");
            reset();
            return;
        }
        if (player.getCooldowns().isOnCooldown(Items.ENDER_PEARL.getDefaultInstance())) {
            reset();
            return;
        }
        // Throwing the pearl with nothing to catch it would only waste it.
        if (!has(Items.WIND_CHARGE)) {
            warn("notification.pearlcatch.no_wind_charge");
            reset();
            return;
        }
        if (ClientScreen.current() != null || player.isUsingItem() || player.isSpectator()) return;
        if (hasUnrelatedRotationOwner()) return;
        if (!use(Items.ENDER_PEARL)) return;

        stage = Stage.WAITING;
        wait = windDelay.get();
        startTicks = 0;
        aimTicks = 0;
    }

    private void throwWindCharge() {
        if (stage != Stage.AIMING || !isEnabled()) return;
        if (!has(Items.WIND_CHARGE)) {
            warn("notification.pearlcatch.no_wind_charge");
            reset();
            return;
        }
        if (use(Items.WIND_CHARGE)) {
            reset();
        }
    }

    private boolean hasUnrelatedRotationOwner() {
        return (RotationManager.INSTANCE.getCurrentRotation() != null
                || RotationManager.INSTANCE.getActiveRotationTarget() != null)
                && !RotationManager.INSTANCE.ownsActiveRotation(this);
    }

    /** Uses the item from the offhand, the server-held main hand or a (silent) swap; true when the use was accepted. */
    private boolean use(Item item) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.gameMode == null) return false;

        if (player.getOffhandItem().is(item)) {
            boolean[] used = new boolean[1];
            return InventorySwap.INSTANCE.withHeldItem(InteractionHand.OFF_HAND,
                    () -> used[0] = useHand(player, InteractionHand.OFF_HAND)) && used[0];
        }
        int serverSlot = InventorySwap.INSTANCE.serverSelectedSlot();
        if (serverSlot >= 0 && serverSlot < 9 && player.getInventory().getItem(serverSlot).is(item)) {
            boolean[] used = new boolean[1];
            return InventorySwap.INSTANCE.withHeldItem(InteractionHand.MAIN_HAND,
                    () -> used[0] = useHand(player, InteractionHand.MAIN_HAND)) && used[0];
        }

        boolean[] used = new boolean[1];
        InventorySwapRequest request = InventorySwapRequest
                .builder(matching(item), () -> used[0] = useHand(player, InteractionHand.MAIN_HAND))
                .scope(fromInventory.get() ? InventorySearchScope.FULL : InventorySearchScope.HOTBAR)
                .visibility(follow.get() ? InventorySwapVisibility.NORMAL : InventorySwapVisibility.SILENT)
                .restore(switchBack.get())
                .actionKind(InventoryActionKind.USE_ITEM)
                .build();
        return InventorySwap.INSTANCE.execute(request) && used[0];
    }

    private boolean useHand(LocalPlayer player, InteractionHand hand) {
        InteractionResult result = InventorySwap.INSTANCE.useItem(hand);
        if (result == null || !result.consumesAction()) return false;
        player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
        return true;
    }

    private boolean has(Item item) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) return false;
        if (player.getOffhandItem().is(item) || player.getMainHandItem().is(item)) return true;
        Predicate<ItemStack> match = matching(item);
        return InventorySwap.INSTANCE.findHotbar(match).found()
                || (fromInventory.get() && InventorySwap.INSTANCE.findInventory(match).found());
    }

    private static Predicate<ItemStack> matching(Item item) {
        return stack -> stack != null && stack.is(item);
    }

    private void warn(String key) {
        if (notifications.get()) NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(PearlCatch.class, NotificationMessage.Severity.WARNING, I18n.get(key)));
    }

    private void reset() {
        candidate = null;
        stage = Stage.IDLE;
        wait = 0;
        startTicks = 0;
        aimTicks = 0;
        pendingTrigger = false;
        RotationManager.INSTANCE.release(this);
    }

    enum Stage {
        IDLE,
        STARTING,
        WAITING,
        AIMING
    }

    private static Candidate findCandidate(Minecraft mc, LocalPlayer player, List<ThrownEnderpearl> pearls, Set<UUID> handled,
                                   TargetFilterValue filters, boolean currentOnly, int horizon, float distance) {
        LivingEntity currentTarget = currentOnly ? TargetManager.getTarget(false) : null;
        if (currentOnly && currentTarget == null) return null;
        Rotation currentRotation = new Rotation(player.getYRot(), player.getXRot());
        Candidate best = null;
        float bestAngle = Float.MAX_VALUE;

        for (ThrownEnderpearl pearl : pearls) {
            if (handled.contains(pearl.getUUID())) continue;

            Entity owner = pearl.getOwner();
            if (!(owner instanceof Player ownerPlayer) || ownerPlayer == player) continue;
            if (currentOnly && ownerPlayer != currentTarget) continue;
            if (!TargetingUtil.matchesFilters(mc, ownerPlayer, filters)
                    || (filters.get(TargetFilterFlag.VISIBLE_ONLY) && !player.hasLineOfSight(ownerPlayer))) continue;

            var impact = PearlTrajectoryPredictor.observed(pearl, horizon).impact();
            if (impact == null || impact.worldBorder()) continue;

            Vec3 impactPos = impact.position();
            if (player.position().distanceToSqr(impactPos) <= distance * distance) {
                handled.add(pearl.getUUID());
                continue;
            }

            Rotation rotation = calculatePearlRotation(player, impactPos);
            if (rotation == null) continue;

            float angle = currentRotation.angleTo(rotation);
            if (angle < bestAngle) {
                bestAngle = angle;
                best = new Candidate(pearl, impactPos, rotation);
            }
        }

        return best;
    }

    private static Rotation calculatePearlRotation(LocalPlayer player, Vec3 impactPos) {
        Vec3 eye = player.getEyePosition();
        AABB targetBox = new AABB(
                impactPos.x - 0.5,
                impactPos.y - 0.5,
                impactPos.z - 0.5,
                impactPos.x + 0.5,
                impactPos.y + 0.5,
                impactPos.z + 0.5
        );
        return SituationalProjectileAngleCalculator.INSTANCE.calculateAngleFor(
                TrajectoryInfo.GENERIC,
                eye,
                ProjectileTarget.constant(impactPos, targetBox)
        );
    }

    static boolean hasOwnPearl(Minecraft mc) {
        LocalPlayer player = mc == null ? null : mc.player;
        if (player == null || mc.level == null) return false;
        return hasOwnPearl(player, ClientWorldView.of(mc.level).liveObservedEntities(ThrownEnderpearl.class, Entity::isAlive));
    }

    private static boolean hasOwnPearl(LocalPlayer player, List<ThrownEnderpearl> pearls) {
        for (ThrownEnderpearl pearl : pearls) {
            if (pearl.getOwner() == player) {
                return true;
            }
        }
        return false;
    }

    private boolean isActivationReady() {
        return activation.get() == Activation.AUTO || triggerBind.isHeld();
    }

    private static void pruneHandled(List<ThrownEnderpearl> pearls, Set<UUID> handled) {
        if (handled.isEmpty()) return;
        Set<UUID> live = new HashSet<>();
        for (ThrownEnderpearl pearl : pearls) {
            live.add(pearl.getUUID());
        }
        handled.retainAll(live);
    }

    public enum Activation implements EnumValue.IdProvider {
        AUTO("auto"),
        BUTTON("button");

        private final String id;

        Activation(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum TargetMode implements EnumValue.IdProvider {
        CURRENT("current"),
        ALL("all");

        private final String id;

        TargetMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    record Candidate(ThrownEnderpearl pearl, Vec3 impact, Rotation rotation) {
    }
}
