/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.events.impl.SlimeStepEvent;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.util.aiming.RotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import java.util.HashSet;
import java.util.Set;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventCollision;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.ItemUseInputVectorEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.features.gui.hud.gauges.GaugeRegistry;
import combatant.client.features.gui.hud.gauges.GaugeConnect;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(
        id = "nostun",
        displayName = "NoStun",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.nostun.description")
public class NoStun extends Module {
    @EventHandler
    private void onSlimeStep(SlimeStepEvent event) {
        if (isFunctionEnabled(fnEnvBlocks()) && isEnvBlockEnabled(envSlime())) event.cancel();
    }


    private static final float DEFAULT_SLIPPERINESS = 0.6F;
    private static final float DEFAULT_VELOCITY_MULTIPLIER = 1.0F;
    private static final double VULCAN_297_WEB_BUFFER_MAX = 7.0;
    private static final double VULCAN_297_WEB_BUFFER_DECAY = 0.15;
    private static final double VULCAN_297_WEB_FULL_COST = 1.0;
    private static final double VULCAN_297_SPEED_E_BUFFER_MAX = 2.0;
    private static final double VULCAN_297_SPEED_E_BUFFER_DECAY = 0.025;
    private static final int VULCAN_297_SLOWNESS_JUMP_WINDOW_TICKS = 5;
    private static final double VULCAN_297_SLOWNESS_EXEMPT_RATIO = 1.0;
    private static final Identifier SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID = Identifier.withDefaultNamespace("effect.slowness");
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_FUNCTIONS = "functions";
    private static final String SETTING_ENV_BLOCKS = "env_blocks";
    private static final String SETTING_DEBUFFS = "debuffs";
    private static final String SETTING_EAT_SPEED = "eat_speed";
    private static final String SETTING_VULCAN_WEB_RATIO = "vulcan297_web_ratio";
    private static final String SETTING_VULCAN_SOUL_RATIO = "vulcan297_soul_sand_ratio";
    private static final String FN_USE_SPEED = "use_speed";
    private static final String FN_ENV_BLOCKS = "env_blocks";
    private static final String FN_NO_HURT_STUN = "no_hurt_stun";
    private static final String FN_DEBUFFS = "debuffs";
    private static final String ENV_WEB = "web";
    private static final String ENV_HONEY = "honey";
    private static final String ENV_SLIME = "slime";
    private static final String ENV_SOUL = "soul_sand";
    private static final String ENV_BERRY = "sweet_berry";
    private static final String DEBUFF_SLOWNESS = "slowness";
    private static final String DEBUFF_BLINDNESS = "blindness";
    private final Minecraft mc = Minecraft.getInstance();
    private final EnumValue<Mode> mode =
            enumSetting("noStunMode", SETTING_MODE, Mode.NORMAL, Mode.values());
    private final BooleanGroupValue functions =
            group("noStunFunctions", SETTING_FUNCTIONS, defaultFunctions());
    private final BooleanGroupValue envBlocks =
            visibleWhen(group("noStunEnvBlocks", SETTING_ENV_BLOCKS, defaultEnvBlocks()), () -> functions.get(FN_ENV_BLOCKS));
    private final NumberValue<Double> vulcan297WebRatio =
            visibleWhen(num("noStunVulcan297WebRatio", SETTING_VULCAN_WEB_RATIO, 0.35, 0.0, 1.0),
                    () -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_WEB) && isVulcan297());
    private final NumberValue<Double> vulcan297SoulSandRatio =
            visibleWhen(num("noStunVulcan297SoulSandRatio", SETTING_VULCAN_SOUL_RATIO, 0.35, 0.0, 1.0),
                    () -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_SOUL) && isVulcan297());
    private final BooleanGroupValue debuffs =
            visibleWhen(group("noStunDebuffs", SETTING_DEBUFFS, defaultDebuffs()), () -> functions.get(FN_DEBUFFS));
    private final NumberValue<Double> eatSpeed =
            visibleWhen(num("noStunEatSpeed", SETTING_EAT_SPEED, 0.0, 0.0, 1.0), () -> functions.get(FN_USE_SPEED));
    private static final int GRIM_WEB_MAX_BREAKS_PER_TICK = 2;
    private static final double GRIM_WEB_MAX_REACH_SQ = 4.5 * 4.5;
    private final Set<BlockPos> grimClearedWebs = new HashSet<>();
    private int grimUseItemSequence;
    private double vulcan297WebBudget;
    private int vulcan297LastWebChargeAge = -1;
    private int vulcan297LastWebDecayAge = -1;
    private double vulcan297SlownessSpeedEBuffer;
    private int vulcan297SlownessJumpTicks;
    private int vulcan297LastSlownessDecisionAge = -1;
    private double vulcan297LastSlownessRatio;

    private static double blend(double ratio, double vanilla, double normalized) {
        return Mth.lerp(Mth.clamp(ratio, 0.0, 1.0), vanilla, normalized);
    }

    public static String fnUseSpeed() {
        return FN_USE_SPEED;
    }

    public static String fnEnvBlocks() {
        return FN_ENV_BLOCKS;
    }

    public static String fnNoHurtStun() {
        return FN_NO_HURT_STUN;
    }

    public static String fnDebuffs() {
        return FN_DEBUFFS;
    }

    public static String envWeb() {
        return ENV_WEB;
    }

    public static String envHoney() {
        return ENV_HONEY;
    }

    public static String envSlime() {
        return ENV_SLIME;
    }

    public static String envSoulSand() {
        return ENV_SOUL;
    }

    public static String envBerry() {
        return ENV_BERRY;
    }

    private static List<BooleanGroupValue.Member> defaultFunctions() {
        return List.of(BooleanGroupValue.Member.of(FN_USE_SPEED, true), BooleanGroupValue.Member.of(FN_ENV_BLOCKS, true), BooleanGroupValue.Member.of(FN_NO_HURT_STUN, true), BooleanGroupValue.Member.of(FN_DEBUFFS, true));
    }

    private static List<BooleanGroupValue.Member> defaultEnvBlocks() {
        return List.of(BooleanGroupValue.Member.of(ENV_WEB, true), BooleanGroupValue.Member.of(ENV_HONEY, true), BooleanGroupValue.Member.of(ENV_SLIME, true), BooleanGroupValue.Member.of(ENV_BERRY, true), BooleanGroupValue.Member.of(ENV_SOUL, true));
    }

    private static List<BooleanGroupValue.Member> defaultDebuffs() {
        return List.of(BooleanGroupValue.Member.of(DEBUFF_SLOWNESS, true), BooleanGroupValue.Member.of(DEBUFF_BLINDNESS, true));
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (shouldBlockWebJump() && event.isJump()) {
            event.setJump(false);
        }
    }

    @EventHandler
    private void onItemUseInputVector(ItemUseInputVectorEvent event) {
        LocalPlayer player = event.getPlayer();
        if (!isEnabled() || !functions.get(FN_USE_SPEED) || player == null
                || !player.isUsingItem() || player.isPassenger()) return;

        float multiplier = 1.0F + getEatSpeed01() * 4.0F;
        Vec2 input = event.getInput();
        if (input != null && multiplier > 1.001F) {
            event.setInput(input.scale(multiplier));
        }
    }

    @EventHandler
    private void onPlayerJump(PlayerJumpEvent event) {
        if (shouldBlockWebJump()) {
            event.cancel();
            return;
        }

        if (shouldUseVulcan297SlownessLogic(mc.player)) {
            vulcan297SlownessJumpTicks = VULCAN_297_SLOWNESS_JUMP_WINDOW_TICKS;
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        grimClearedWebs.clear();
        grimUseItemSequence = 0;
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || mc.player == null || mc.level == null) {
            GaugeRegistry.removeOwner("nostun");
            resetVulcan297WebBudget();
            resetVulcan297SlownessSpeedEBuffer();
            grimClearedWebs.clear();
            return;
        }

        if (isGrim()) {
            tickGrimNoSlow(mc.player);
            tickGrimWeb(mc.player);
        } else {
            grimClearedWebs.clear();
        }

        if (!isVulcan297()) {
            GaugeRegistry.removeOwner("nostun");
            resetVulcan297WebBudget();
            resetVulcan297SlownessSpeedEBuffer();
            return;
        }

        if (!isInsideWeb(mc.player)) {
            decayVulcan297WebBudget();
            vulcan297LastWebChargeAge = -1;
        }

        if (vulcan297SlownessJumpTicks > 0) {
            vulcan297SlownessJumpTicks--;
        }
        if (!shouldUseVulcan297SlownessLogic(mc.player)) {
            resetVulcan297SlownessSpeedEBuffer();
        }
        GaugeRegistry.updateAnnotated("nostun", this);
    }

    @GaugeConnect(id = "web", labelKey = "hud.gauges.nostun.web",
            readiness = GaugeRegistry.Readiness.THRESHOLD, hideAfterMillis = 1000)
    private GaugeRegistry.Sample webGauge() {
        if (!functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_WEB)) return null;
        float available = (float) (1.0 - vulcan297WebBudget / VULCAN_297_WEB_BUFFER_MAX);
        return new GaugeRegistry.Sample(available, canUseVulcan297WebBurst(),
                vulcan297WebBudget > .001f, GaugeRegistry.Flow.FILL, "",
                GaugeRegistry.consumptionThreshold(VULCAN_297_WEB_BUFFER_MAX,
                        VULCAN_297_WEB_BUFFER_MAX, VULCAN_297_WEB_FULL_COST));
    }

    @GaugeConnect(id = "slowness", labelKey = "hud.gauges.nostun.slowness",
            readiness = GaugeRegistry.Readiness.CONTINUOUS, hideAfterMillis = 1000)
    private GaugeRegistry.Sample slownessGauge() {
        if (!shouldUseVulcan297SlownessLogic(mc.player)) return null;
        float available = (float) (1.0 - vulcan297SlownessSpeedEBuffer / VULCAN_297_SPEED_E_BUFFER_MAX);
        return new GaugeRegistry.Sample(available,
                vulcan297SlownessSpeedEBuffer < VULCAN_297_SPEED_E_BUFFER_MAX,
                vulcan297SlownessSpeedEBuffer > .001f, GaugeRegistry.Flow.FILL, "");
    }

    @EventHandler
    private void onCollision(EventCollision event) {
        if (shouldMakeWebSolidWhileGliding(event.getState(), event.getPos())) {
            event.setState(Blocks.BARRIER.defaultBlockState());
        }
    }

    @Override
    public void onDisable() {
        GaugeRegistry.removeOwner("nostun");
        resetVulcan297WebBudget();
        resetVulcan297SlownessSpeedEBuffer();
        grimClearedWebs.clear();
        grimUseItemSequence = 0;
    }

    public boolean isGrim() {
        return mode.get() == Mode.GRIM;
    }

    /** Pure decision helper for GrimAC consumable NoSlow packet emission. */
    public static boolean shouldSendGrimNoSlow(boolean enabled, Mode mode, boolean useSpeedEnabled,
                                               float eatSpeed, boolean usingItem, boolean consumable,
                                               boolean passenger) {
        return enabled && mode == Mode.GRIM && useSpeedEnabled && eatSpeed > 0.001f
                && usingItem && consumable && !passenger;
    }

    public static InteractionHand oppositeHand(InteractionHand usedHand) {
        return usedHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    private void tickGrimNoSlow(LocalPlayer player) {
        if (mc.getConnection() == null) return;
        ItemStack useItem = player.getUseItem();
        boolean consumable = !useItem.isEmpty() && useItem.has(DataComponents.FOOD);
        if (!shouldSendGrimNoSlow(isEnabled(), mode.get(), functions.get(FN_USE_SPEED),
                getEatSpeed01(), player.isUsingItem(), consumable, player.isPassenger())) {
            return;
        }
        InteractionHand off = oppositeHand(player.getUsedItemHand());
        float yaw = RotationManager.INSTANCE.getCurrentRotation() != null
                ? RotationManager.INSTANCE.resolvePacketYaw(player.getYRot())
                : player.getYRot();
        float pitch = RotationManager.INSTANCE.getCurrentRotation() != null
                ? RotationManager.INSTANCE.resolvePacketPitch()
                : Mth.clamp(player.getXRot(), -90.0f, 90.0f);
        grimUseItemSequence = Math.max(1, grimUseItemSequence + 1);
        mc.getConnection().send(new ServerboundUseItemPacket(off, grimUseItemSequence, yaw, pitch));
    }

    private void tickGrimWeb(LocalPlayer player) {
        if (mc.getConnection() == null || mc.level == null) return;
        if (!functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_WEB)) {
            grimClearedWebs.clear();
            return;
        }
        grimClearedWebs.removeIf(pos -> !mc.level.getBlockState(pos).is(Blocks.COBWEB));

        AABB box = player.getBoundingBox().inflate(0.05);
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);

        int sent = 0;
        Vec3 eyes = player.getEyePosition();
        for (int x = minX; x <= maxX && sent < GRIM_WEB_MAX_BREAKS_PER_TICK; x++) {
            for (int y = minY; y <= maxY && sent < GRIM_WEB_MAX_BREAKS_PER_TICK; y++) {
                for (int z = minZ; z <= maxZ && sent < GRIM_WEB_MAX_BREAKS_PER_TICK; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (grimClearedWebs.contains(pos)) continue;
                    if (!mc.level.getBlockState(pos).is(Blocks.COBWEB)) continue;
                    if (eyes.distanceToSqr(Vec3.atCenterOf(pos)) > GRIM_WEB_MAX_REACH_SQ) continue;
                    mc.getConnection().send(new ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, Direction.UP));
                    mc.getConnection().send(new ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.UP));
                    grimClearedWebs.add(pos);
                    sent++;
                }
            }
        }
    }

    public boolean isFunctionEnabled(String key) {
        return functions.get(key);
    }

    public boolean isEnvBlockEnabled(String key) {
        return envBlocks.get(key);
    }

    public boolean isEnvBlocksEnabled() {
        return functions.get(FN_ENV_BLOCKS);
    }

    public boolean isVulcan297() {
        return mode.get() == Mode.VULCAN_297;
    }

    public float getEatSpeed01() {
        return (float) Mth.clamp(eatSpeed.get(), 0.0, 1.0);
    }

    public boolean shouldIgnoreBlindness(Player player) {
        return isEnabled() && isLocalPlayer(player) && functions.get(FN_DEBUFFS) && debuffs.get(DEBUFF_BLINDNESS);
    }

    public double getMovementSpeedAttributeWithoutSlowness(Player player, double original) {
        if (!isEnabled() || !isLocalPlayer(player) || !functions.get(FN_DEBUFFS) || !debuffs.get(DEBUFF_SLOWNESS)) {
            return original;
        }

        AttributeInstance movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movementSpeed == null || !movementSpeed.hasModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID)) {
            return original;
        }

        double noSlowness = computeMovementSpeedWithoutSlownessModifier(movementSpeed);
        if (!isVulcan297()) {
            return noSlowness;
        }

        double ratio = getVulcan297SlownessRatio(player, movementSpeed);
        return blend(ratio, original, noSlowness);
    }

    private double computeMovementSpeedWithoutSlownessModifier(AttributeInstance movementSpeed) {
        double base = movementSpeed.getBaseValue();
        double value = base;

        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_VALUE)) {
                value += modifier.amount();
            }
        }

        double multipliedBase = value;
        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)) {
                multipliedBase += base * modifier.amount();
            }
        }

        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)) {
                multipliedBase *= 1.0 + modifier.amount();
            }
        }

        return Attributes.MOVEMENT_SPEED.value().sanitizeValue(multipliedBase);
    }

    private boolean isMovementSpeedModifier(AttributeModifier modifier, AttributeModifier.Operation operation) {
        return modifier.operation() == operation && !modifier.is(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
    }

    private double getVulcan297SlownessRatio(Player player, AttributeInstance movementSpeed) {
        int age = player.tickCount;
        if (age == vulcan297LastSlownessDecisionAge) {
            return vulcan297LastSlownessRatio;
        }

        int slownessLevel = getSlownessLevel(movementSpeed);
        double ratio;
        if (isVulcan297SpeedEPredictionExempt(player)) {
            ratio = VULCAN_297_SLOWNESS_EXEMPT_RATIO;
            decayVulcan297SlownessSpeedEBuffer();
        } else if (shouldUseVulcan297SlownessJumpRatio(player)) {
            double cost = getVulcan297SlownessJumpCost(slownessLevel);
            if (canChargeVulcan297SlownessSpeedEBuffer(cost)) {
                ratio = getVulcan297SlownessJumpRatio(slownessLevel);
                chargeVulcan297SlownessSpeedEBuffer(cost);
            } else {
                ratio = getVulcan297SlownessWalkRatio(slownessLevel);
                decayVulcan297SlownessSpeedEBuffer();
            }
        } else {
            ratio = getVulcan297SlownessWalkRatio(slownessLevel);
            decayVulcan297SlownessSpeedEBuffer();
        }

        vulcan297LastSlownessDecisionAge = age;
        vulcan297LastSlownessRatio = ratio;
        return ratio;
    }

    private int getSlownessLevel(AttributeInstance movementSpeed) {
        AttributeModifier modifier = movementSpeed.getModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
        if (modifier == null) {
            return 0;
        }

        return Math.max(1, (int) Math.round(Math.abs(modifier.amount()) / 0.15));
    }

    private double getVulcan297SlownessWalkRatio(int slownessLevel) {
        if (slownessLevel >= 6) return 0.28;
        if (slownessLevel >= 4) return 0.42;
        if (slownessLevel >= 2) return 0.70;
        return 1.0;
    }

    private double getVulcan297SlownessJumpRatio(int slownessLevel) {
        if (slownessLevel >= 6) return 0.58;
        if (slownessLevel >= 4) return 0.78;
        return 1.0;
    }

    private double getVulcan297SlownessJumpCost(int slownessLevel) {
        if (slownessLevel >= 6) return 0.70;
        if (slownessLevel >= 4) return 0.50;
        return 0.35;
    }

    private boolean shouldUseVulcan297SlownessJumpRatio(Player player) {
        return player != null
                && vulcan297SlownessJumpTicks > 0
                && !player.onGround()
                && !player.isFallFlying()
                && player.getDeltaMovement().y > -0.08;
    }

    private boolean shouldUseVulcan297SlownessLogic(Player player) {
        if (player == null || !isEnabled() || !isVulcan297() || !functions.get(FN_DEBUFFS) || !debuffs.get(DEBUFF_SLOWNESS)) {
            return false;
        }

        AttributeInstance movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return movementSpeed != null && movementSpeed.hasModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
    }

    private boolean canChargeVulcan297SlownessSpeedEBuffer(double cost) {
        return vulcan297SlownessSpeedEBuffer + cost <= VULCAN_297_SPEED_E_BUFFER_MAX;
    }

    private void chargeVulcan297SlownessSpeedEBuffer(double cost) {
        vulcan297SlownessSpeedEBuffer = Math.min(VULCAN_297_SPEED_E_BUFFER_MAX, vulcan297SlownessSpeedEBuffer + cost);
    }

    private void decayVulcan297SlownessSpeedEBuffer() {
        vulcan297SlownessSpeedEBuffer = Math.max(0.0, vulcan297SlownessSpeedEBuffer - VULCAN_297_SPEED_E_BUFFER_DECAY);
    }

    private void resetVulcan297SlownessSpeedEBuffer() {
        vulcan297SlownessSpeedEBuffer = 0.0;
        vulcan297SlownessJumpTicks = 0;
        vulcan297LastSlownessDecisionAge = -1;
        vulcan297LastSlownessRatio = 0.0;
    }

    private boolean isVulcan297SpeedEPredictionExempt(Player player) {
        if (player == null || player.level() == null) return false;
        if (player.getAbilities().instabuild || player.getAbilities().flying) return true;
        if (player.isFallFlying() || player.isAutoSpinAttack() || player.isPassenger() || player.isSleeping())
            return true;

        BlockPos feetPos = player.blockPosition();
        Block feet = player.level().getBlockState(feetPos).getBlock();
        Block below = player.level().getBlockState(feetPos.below()).getBlock();

        return isVulcan297SpeedEPredictionExemptBlock(feet)
                || isVulcan297SpeedEPredictionExemptBlock(below);
    }

    private boolean isVulcan297SpeedEPredictionExemptBlock(Block block) {
        return block == Blocks.COBWEB || block == Blocks.HONEY_BLOCK;
    }

    public Vec3 getSlowMovementOverride(BlockState state, Vec3 vanillaMultiplier) {
        if (!isEnabled() || state == null || vanillaMultiplier == null || !functions.get(FN_ENV_BLOCKS)) {
            return null;
        }

        if (state.is(Blocks.COBWEB) && envBlocks.get(ENV_WEB) && isVulcan297()) {
            if (shouldUseFullVulcan297WebBypass()) {
                return null;
            }

            decayVulcan297WebBudget();
            double horizontal = blend(vulcan297WebRatio.get(), vanillaMultiplier.x, 1.0);
            return new Vec3(horizontal, vanillaMultiplier.y, horizontal);
        }

        return null;
    }

    public boolean shouldCancelSlowMovement(BlockState state) {
        if (!isEnabled() || state == null || !functions.get(FN_ENV_BLOCKS)) {
            return false;
        }
        if (state.is(Blocks.COBWEB) && envBlocks.get(ENV_WEB)) {
            if (isGrim()) {
                return !grimClearedWebs.isEmpty();
            }
            if (!isVulcan297()) {
                return true;
            }
            if (shouldUseFullVulcan297WebBypass()) {
                chargeVulcan297WebBudget();
                return true;
            }
            return false;
        }
        return state.is(Blocks.SWEET_BERRY_BUSH) && envBlocks.get(ENV_BERRY);
    }

    public Float getSlipperinessOverride(Block block, float vanilla) {
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)) {
            return null;
        }

        if (block == Blocks.SLIME_BLOCK && envBlocks.get(ENV_SLIME)
                || block == Blocks.HONEY_BLOCK && envBlocks.get(ENV_HONEY)) {
            return isVulcan297()
                    ? (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_SLIPPERINESS)
                    : DEFAULT_SLIPPERINESS;
        }

        return null;
    }

    public Float getVelocityMultiplierOverride(Block block, float vanilla) {
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)) {
            return null;
        }

        if (block == Blocks.HONEY_BLOCK && envBlocks.get(ENV_HONEY)) {
            return isVulcan297()
                    ? (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_VELOCITY_MULTIPLIER)
                    : DEFAULT_VELOCITY_MULTIPLIER;
        }

        if (block == Blocks.SOUL_SAND && envBlocks.get(ENV_SOUL)) {
            return getSoulSandVelocityMultiplier(vanilla);
        }

        return null;
    }

    public float getSoulSandVelocityMultiplier(float vanilla) {
        if (!isEnabled() || !functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_SOUL)) {
            return vanilla;
        }
        if (isVulcan297()) {
            return (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_VELOCITY_MULTIPLIER);
        }
        return vanilla < 1.0F ? 1.0F : vanilla;
    }

    private boolean shouldBlockWebJump() {
        return isEnabled()
                && functions.get(FN_ENV_BLOCKS)
                && envBlocks.get(ENV_WEB)
                && mc.player != null
                && isInsideWeb(mc.player);
    }

    private boolean shouldMakeWebSolidWhileGliding(BlockState state, BlockPos pos) {
        if (state == null || pos == null || !state.is(Blocks.COBWEB)) return false;
        if (!isEnabled() || !isVulcan297() || !functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_WEB)) return false;
        if (mc.player == null || mc.level == null || !mc.player.isFallFlying() || mc.player.isSpectator()) return false;

        AABB movementBox = mc.player.getBoundingBox()
                .expandTowards(mc.player.getDeltaMovement())
                .inflate(0.2);
        return movementBox.intersects(new AABB(pos));
    }

    private boolean isInsideWeb(LocalPlayer player) {
        if (mc.level == null) return false;

        AABB box = player.getBoundingBox().deflate(1.0E-4);
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (mc.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBWEB)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean canUseVulcan297WebBurst() {
        return GaugeRegistry.canConsume(vulcan297WebBudget, VULCAN_297_WEB_BUFFER_MAX, VULCAN_297_WEB_FULL_COST);
    }

    private boolean shouldUseFullVulcan297WebBypass() {
        return canUseVulcan297WebBurst();
    }

    private void chargeVulcan297WebBudget() {
        LocalPlayer player = mc.player;
        int age = player != null ? player.tickCount : -1;
        if (age == vulcan297LastWebChargeAge) {
            return;
        }

        vulcan297WebBudget = Math.min(VULCAN_297_WEB_BUFFER_MAX, vulcan297WebBudget + VULCAN_297_WEB_FULL_COST);
        vulcan297LastWebChargeAge = age;
    }

    private void decayVulcan297WebBudget() {
        LocalPlayer player = mc.player;
        int age = player != null ? player.tickCount : -1;
        if (age == vulcan297LastWebDecayAge) {
            return;
        }

        vulcan297WebBudget = Math.max(0.0, vulcan297WebBudget - VULCAN_297_WEB_BUFFER_DECAY);
        vulcan297LastWebDecayAge = age;
    }

    private void resetVulcan297WebBudget() {
        vulcan297WebBudget = 0.0;
        vulcan297LastWebChargeAge = -1;
        vulcan297LastWebDecayAge = -1;
    }

    private boolean isLocalPlayer(Player player) {
        return player != null && mc != null && player == mc.player;
    }

    public enum Mode {
        NORMAL,
        VULCAN_297,
        GRIM
    }
}
