/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.movement;
import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.PlayerCollisionRestitutionEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.events.impl.PlayerMoveEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.config.values.ActionBind;
import combatant.client.features.gui.hud.gauges.GaugeConnect;
import combatant.client.features.gui.hud.gauges.GaugeRegistry;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleListInfoProvider;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.util.player.MovementUtil;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@ModuleInfo(id = "longjump", displayName = "LongJump", aliases = {"LJ"},
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.longjump.description")
public final class LongJump extends Module {
    private static final int SLIME_COOLDOWN = 8;
    private static final int BOAT_COOLDOWN = 25;
    private static final int WATER_COOLDOWN = 12;
    private static final int SHULKER_COOLDOWN = 25;
    private static final double BOAT_RADIUS = 2.5;

    private static final BooleanGroupValue.Member BOOST_SLIME = BooleanGroupValue.Member.of("slime", true);
    private static final BooleanGroupValue.Member BOOST_SHULKER = BooleanGroupValue.Member.of("shulker", true);
    private static final BooleanGroupValue.Member BOOST_BOAT = BooleanGroupValue.Member.of("boat", true);
    private static final BooleanGroupValue.Member BOOST_WATER = BooleanGroupValue.Member.of("water", false);

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("boosts") private final BooleanGroupValue boosts = new BooleanGroupValue("longjumpBoosts", defaultBoosts());
    @SettingId("activation") private final EnumValue<Activation> activation = new EnumValue<>("activation", Activation.AUTO, Activation.values());
    @BindSetting @SettingId("launch_key") private final ActionBind launchKey = new ActionBind(new KeyBindValue("longJumpLaunchKey", "NONE"), BindMode.PRESS);
    { launchKey.visibleWhen(() -> activation.get() == Activation.BIND); }
    private final Vulcan297LongJumpController controller = new Vulcan297LongJumpController();
    private final LongJumpLaunchState pendingLaunch = new LongJumpLaunchState();
    private final AtomicBoolean correctionPending = new AtomicBoolean();

    private int lastSlimeTick = Integer.MIN_VALUE;
    private int lastBoatTick = Integer.MIN_VALUE;
    private int lastWaterTick = Integer.MIN_VALUE;
    private int lastShulkerTick = Integer.MIN_VALUE;
    private boolean jumpDown;
    private LocalPlayer previousPlayer;
    private ClientLevel previousLevel;

    private static List<BooleanGroupValue.Member> defaultBoosts() {
        return List.of(BOOST_SLIME, BOOST_SHULKER, BOOST_BOAT, BOOST_WATER);
    }

    @ModuleListInfoProvider
    private String modeLabel() {
        return activation.get() == Activation.AUTO ? "Auto" : "Bind";
    }

    @Override
    public void onEnable() { reset(); }

    @Override
    public void onDisable() {
        GaugeRegistry.removeOwner("longjump");
        reset();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            GaugeRegistry.removeOwner("longjump");
            reset();
            return;
        }
        if (player != previousPlayer || mc.level != previousLevel) {
            reset();
            previousPlayer = player;
            previousLevel = mc.level;
        }
        pendingLaunch.reset();
        if (correctionPending.getAndSet(false)) {
            controller.onServerCorrection(player.tickCount);
        }
        controller.onTick(player.tickCount, player.onGround());

        // Read the physical jump key, including while a container screen owns Minecraft's key binding.
        boolean jump = MinecraftInputAdapter.isPressed(mc.options.keyJump);
        boolean jumpEdge = jump && !jumpDown;
        jumpDown = jump;
        boolean trigger = activation.get() == Activation.AUTO ? jumpEdge : launchKey.isPressedAllowScreen();

        // All manual-launch paths consume the same press edge. Never notify on a held key.
        if (trigger && canControl(player)) attemptLaunch(player);
        GaugeRegistry.updateAnnotated("longjump", this);
    }

    public boolean isManagingVulcan297(LocalPlayer player) {
        return isEnabled() && player != null && player == mc.player && canControl(player)
                && controller.isManaging(player.tickCount);
    }

    private boolean canControl(LocalPlayer player) {
        return !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying
                && !player.isSpectator() && !player.isInLava();
    }

    /** The ready messages must use exactly the predicates used by the launch paths. */
    @GaugeConnect(id = "boat_ready", labelKey = "hud.gauges.longjump_boat",
            kind = GaugeRegistry.Kind.MESSAGE, hideAfterMillis = 0)
    private GaugeRegistry.Sample boatReadyGauge() {
        LocalPlayer p = mc.player;
        boolean available = p != null && isEnabled() && boosts.get(BOOST_BOAT)
                && hasLaunchInput() && boatFailure(p) == null;
        return new GaugeRegistry.Sample(1f, available, available, null, I18n.get("hud.gauges.ready"));
    }

    @GaugeConnect(id = "shulker_ready", labelKey = "hud.gauges.longjump_shulker",
            kind = GaugeRegistry.Kind.MESSAGE, hideAfterMillis = 0)
    private GaugeRegistry.Sample shulkerReadyGauge() {
        LocalPlayer p = mc.player;
        boolean available = p != null && isEnabled() && boosts.get(BOOST_SHULKER)
                && hasLaunchInput() && shulkerFailure(p) == null;
        return new GaugeRegistry.Sample(1f, available, available, null, I18n.get("hud.gauges.ready"));
    }

    private boolean hasLaunchInput() {
        return activation.get() == Activation.AUTO || !launchKey.isNone();
    }

    /** A jump is not an attempt to use every installed boost. Only inspect relevant context. */
    private void attemptLaunch(LocalPlayer player) {
        if (ClientScreen.current() instanceof ShulkerBoxScreen) {
            if (!boosts.get(BOOST_SHULKER)) return;
            String failure = shulkerFailure(player);
            if (failure == null) launchShulker(player);
            else launchFailed(failure);
            return;
        }
        if (ClientScreen.current() != null) return;

        // Do not generate "ground"/"no boat" warnings for every ordinary jump.
        if (boosts.get(BOOST_BOAT) && hasNearbyBoat(player)) {
            String failure = boatFailure(player);
            if (failure == null) launchBoat(player);
            else launchFailed(failure);
            return;
        }
        if (boosts.get(BOOST_WATER) && player.isInWater()) {
            String failure = waterFailure(player);
            if (failure == null) launchWater(player);
            else launchFailed(failure);
        }
        // Slime is collision-driven. No unrelated notifications on its normal jump key.
    }

    private void launchFailed(String reason) {
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(LongJump.class, NotificationMessage.Severity.WARNING, I18n.get("notification.longjump.failed." + reason)));
    }

    private boolean hasNearbyBoat(LocalPlayer player) {
        return !nearbyBoats(player).isEmpty();
    }

    /**
     * Recognizes nearby boat entities without requiring a passenger or ground-state flag.
     * The check uses entity proximity rather than a simulated support surface.
     */
    private java.util.List<AbstractBoat> nearbyBoats(LocalPlayer player) {
        return player.level().getEntitiesOfClass(AbstractBoat.class,
                player.getBoundingBox().inflate(BOAT_RADIUS));
    }

    private String boatFailure(LocalPlayer player) {
        if (!canControl(player)) return "unavailable";
        if (ClientScreen.current() != null) return "close_screen";
        if (!hasNearbyBoat(player)) return "no_boat";
        if (!ready(player.tickCount, lastBoatTick, BOAT_COOLDOWN)) return "cooldown";
        if (!controller.canBeginBoatLaunch(player.tickCount)) return "flight_lock";
        return null;
    }

    private String shulkerFailure(LocalPlayer player) {
        if (!canControl(player)) return "unavailable";
        if (!(ClientScreen.current() instanceof ShulkerBoxScreen)) return "open_shulker";
        if (!ready(player.tickCount, lastShulkerTick, SHULKER_COOLDOWN)) return "cooldown";
        if (!controller.canBeginBoatLaunch(player.tickCount)) return "flight_lock";
        return null;
    }

    private String waterFailure(LocalPlayer player) {
        if (!canControl(player)) return "unavailable";
        if (ClientScreen.current() != null) return "close_screen";
        if (!player.isInWater() || player.isUnderWater()) return "water_surface";
        if (!ready(player.tickCount, lastWaterTick, WATER_COOLDOWN)) return "cooldown";
        return null;
    }

    @EventHandler
    private void onCollisionRestitution(PlayerCollisionRestitutionEvent event) {
        if (!boosts.get(BOOST_SLIME) || !event.getBlockState().is(Blocks.SLIME_BLOCK)
                || !event.isVerticalCollisionBelow() || event.getAttemptedMovement().y >= -0.08) return;
        LocalPlayer player = event.getPlayer();
        if (player != mc.player || !canControl(player) || player.isShiftKeyDown()
                || player.isInWater()) return;
        int tick = player.tickCount;
        if (!ready(tick, lastSlimeTick, SLIME_COOLDOWN)) return;
        Vec3 motion = event.getVelocity();
        if (motion == null || !Double.isFinite(motion.y) || motion.y <= 0
                || !controller.beginSlimeBounce(tick)) return;
        double y = LongJumpLaunchRules.vulcanSlimeBounceVelocity(motion.y);
        lastSlimeTick = tick;
        if (y > motion.y) event.setVelocity(new Vec3(motion.x, y, motion.z));
    }

    @EventHandler
    private void onPositionCorrection(PacketEvent.Receive event) {
        if (event.isOriginal() && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            correctionPending.set(true);
        }
    }

    @EventHandler
    private void onPlayerJump(PlayerJumpEvent event) {
        if (!isEnabled() || event.isCancelled() || !pendingLaunch.pending()) return;
        event.setMotion((float) pendingLaunch.overrideJumpMotion(event.getMotion()));
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (!isEnabled() || event.getType() != MoverType.SELF || !pendingLaunch.pending()) return;
        LocalPlayer player = mc.player;
        if (player == null) return;
        Vec3 horizontal = pendingLaunch.horizontal();
        Vec3 movement = event.getMovement();
        if (horizontal != null && movement != null) {
            player.setDeltaMovement(horizontal.x, player.getDeltaMovement().y, horizontal.z);
            event.setMovement(new Vec3(horizontal.x, movement.y, horizontal.z));
        }
        pendingLaunch.consume();
    }

    private void launchShulker(LocalPlayer player) {
        if (shulkerFailure(player) != null) return;
        Vec3 motion = player.getDeltaMovement();
        if (!controller.beginShulkerLaunch(player.tickCount)) {
            launchFailed("flight_lock");
            return;
        }
        double y = LongJumpLaunchRules.shulkerImpulse(motion.y);
        player.setDeltaMovement(motion.x, y, motion.z);
        pendingLaunch.begin(y, new Vec3(motion.x, 0.0, motion.z));
        lastShulkerTick = player.tickCount;
    }

    private void launchBoat(LocalPlayer player) {
        if (boatFailure(player) != null) return;
        if (!controller.beginBoatLaunch(player.tickCount)) {
            launchFailed("flight_lock");
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        double[] direction = MovementUtil.forward(1.0);
        double len = Math.hypot(direction[0], direction[1]);
        double x, z;
        if (len > 1.0E-5) {
            x = direction[0] / len;
            z = direction[1] / len;
        } else {
            double yaw = Math.toRadians(player.getYRot());
            x = -Math.sin(yaw);
            z = Math.cos(yaw);
        }
        double speed = Math.min(Math.max(Math.hypot(motion.x, motion.z), 0.42), 0.56);
        double y = LongJumpLaunchRules.boatImpulse(motion.y);
        Vec3 horizontal = new Vec3(x * speed, 0.0, z * speed);
        player.setDeltaMovement(horizontal.x, y, horizontal.z);
        pendingLaunch.begin(y, horizontal);
        lastBoatTick = player.tickCount;
    }

    private void launchWater(LocalPlayer player) {
        if (waterFailure(player) != null) return;
        Vec3 motion = player.getDeltaMovement();
        double y = LongJumpLaunchRules.waterImpulse(motion.y);
        player.setDeltaMovement(motion.x, y, motion.z);
        pendingLaunch.begin(y, new Vec3(motion.x, 0.0, motion.z));
        lastWaterTick = player.tickCount;
    }

    private static boolean ready(int tick, int last, int cooldown) {
        return last == Integer.MIN_VALUE || tick >= last && tick - last >= cooldown;
    }

    private void reset() {
        lastSlimeTick = Integer.MIN_VALUE;
        lastBoatTick = Integer.MIN_VALUE;
        lastWaterTick = Integer.MIN_VALUE;
        lastShulkerTick = Integer.MIN_VALUE;
        previousPlayer = null;
        previousLevel = null;
        controller.reset();
        pendingLaunch.reset();
        correctionPending.set(false);
        jumpDown = false;
    }

    public enum Activation { AUTO, BIND }
}
