/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.events.impl.SlimeStepEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventCollision;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.ItemUseInputVectorEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.features.module.hud.gauges.GaugeRegistry;
import combatant.client.features.module.hud.gauges.GaugeConnect;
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
        if (allowsClientMovementOverride(mode.get())
                && isFunctionEnabled(fnEnvBlocks()) && isEnvBlockEnabled(envSlime())) event.cancel();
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
    private static final BooleanGroupValue.Member FN_USE_SPEED = BooleanGroupValue.Member.of("use_speed", true);
    private static final BooleanGroupValue.Member FN_ENV_BLOCKS = BooleanGroupValue.Member.of("env_blocks", true);
    private static final BooleanGroupValue.Member FN_NO_HURT_STUN = BooleanGroupValue.Member.of("no_hurt_stun", true);
    private static final BooleanGroupValue.Member FN_DEBUFFS = BooleanGroupValue.Member.of("debuffs", true);
    private static final BooleanGroupValue.Member ENV_WEB = BooleanGroupValue.Member.of("web", true);
    private static final BooleanGroupValue.Member ENV_HONEY = BooleanGroupValue.Member.of("honey", true);
    private static final BooleanGroupValue.Member ENV_SLIME = BooleanGroupValue.Member.of("slime", true);
    private static final BooleanGroupValue.Member ENV_SOUL = BooleanGroupValue.Member.of("soul_sand", true);
    private static final BooleanGroupValue.Member ENV_BERRY = BooleanGroupValue.Member.of("sweet_berry", true);
    private static final BooleanGroupValue.Member DEBUFF_SLOWNESS = BooleanGroupValue.Member.of("slowness", true);
    private static final BooleanGroupValue.Member DEBUFF_BLINDNESS = BooleanGroupValue.Member.of("blindness", true);
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final EnumValue<Mode> mode =
            new EnumValue<>("noStunMode", Mode.NORMAL, Mode.values());
    @SettingId(SETTING_FUNCTIONS) private final BooleanGroupValue functions =
            new BooleanGroupValue("noStunFunctions", defaultFunctions());
    @SettingId(SETTING_ENV_BLOCKS) private final BooleanGroupValue envBlocks =
            new BooleanGroupValue("noStunEnvBlocks", defaultEnvBlocks()).visibleWhen(() -> functions.get(FN_ENV_BLOCKS));
    @SettingId(SETTING_VULCAN_WEB_RATIO) private final NumberValue<Double> vulcan297WebRatio =
            new NumberValue<Double>("noStunVulcan297WebRatio", 0.35, 0.0, 1.0).visibleWhen(() -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_WEB) && isVulcan297());
    @SettingId(SETTING_VULCAN_SOUL_RATIO) private final NumberValue<Double> vulcan297SoulSandRatio =
            new NumberValue<Double>("noStunVulcan297SoulSandRatio", 0.35, 0.0, 1.0).visibleWhen(() -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_SOUL) && isVulcan297());
    @SettingId(SETTING_DEBUFFS) private final BooleanGroupValue debuffs =
            new BooleanGroupValue("noStunDebuffs", defaultDebuffs()).visibleWhen(() -> functions.get(FN_DEBUFFS));
    @SettingId(SETTING_EAT_SPEED) private final NumberValue<Double> eatSpeed =
            new NumberValue<Double>("noStunEatSpeed", 0.0, 0.0, 1.0).visibleWhen(() -> functions.get(FN_USE_SPEED));
    private double vulcan297WebBudget;
    private int vulcan297LastWebChargeAge = -1;
    private int vulcan297LastWebDecayAge = -1;
    private double vulcan297SlownessSpeedEBuffer;
    private int vulcan297SlownessJumpTicks;
    private int vulcan297LastSlownessDecisionAge = -1;
    private double vulcan297LastSlownessRatio;

    private static double blend(double ratio, double vanilla, double normalized) {
        return Mth.lerp(Math.clamp(ratio, 0.0, 1.0), vanilla, normalized);
    }

    public static BooleanGroupValue.Member fnUseSpeed() {
        return FN_USE_SPEED;
    }

    public static BooleanGroupValue.Member fnEnvBlocks() {
        return FN_ENV_BLOCKS;
    }

    public static BooleanGroupValue.Member fnNoHurtStun() {
        return FN_NO_HURT_STUN;
    }

    public static BooleanGroupValue.Member fnDebuffs() {
        return FN_DEBUFFS;
    }

    public static BooleanGroupValue.Member envWeb() {
        return ENV_WEB;
    }

    public static BooleanGroupValue.Member envHoney() {
        return ENV_HONEY;
    }

    public static BooleanGroupValue.Member envSlime() {
        return ENV_SLIME;
    }

    public static BooleanGroupValue.Member envSoulSand() {
        return ENV_SOUL;
    }

    public static BooleanGroupValue.Member envBerry() {
        return ENV_BERRY;
    }

    private static List<BooleanGroupValue.Member> defaultFunctions() {
        return List.of(FN_USE_SPEED, FN_ENV_BLOCKS, FN_NO_HURT_STUN, FN_DEBUFFS);
    }

    private static List<BooleanGroupValue.Member> defaultEnvBlocks() {
        return List.of(ENV_WEB, ENV_HONEY, ENV_SLIME, ENV_BERRY, ENV_SOUL);
    }

    private static List<BooleanGroupValue.Member> defaultDebuffs() {
        return List.of(DEBUFF_SLOWNESS, DEBUFF_BLINDNESS);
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
        if (!isEnabled() || !allowsClientMovementOverride(mode.get()) || !functions.get(FN_USE_SPEED) || player == null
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
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || mc.player == null || mc.level == null) {
            GaugeRegistry.removeOwner("nostun");
            resetVulcan297WebBudget();
            resetVulcan297SlownessSpeedEBuffer();
            return;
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
    }

    public boolean isGrim() {
        return mode.get() == Mode.GRIM;
    }

    /**
     * GrimAC predicts item-use, cobweb, slime/honey/soul-sand and slowness movement exactly, so any
     * client-side override produces a prediction offset (Simulation/NoSlow). Grim mode therefore keeps
     * vanilla movement for those states and sends no extra action packets.
     */
    public static boolean allowsClientMovementOverride(Mode mode) {
        return mode != Mode.GRIM;
    }

    public boolean isFunctionEnabled(BooleanGroupValue.Member key) {
        return functions.get(key);
    }

    public boolean isEnvBlockEnabled(BooleanGroupValue.Member key) {
        return envBlocks.get(key);
    }

    public boolean isEnvBlocksEnabled() {
        return functions.get(FN_ENV_BLOCKS);
    }

    public boolean isVulcan297() {
        return mode.get() == Mode.VULCAN_297;
    }

    public float getEatSpeed01() {
        return (float) Math.clamp(eatSpeed.get(), 0.0, 1.0);
    }

    public boolean shouldIgnoreBlindness(Player player) {
        return isEnabled() && isLocalPlayer(player) && functions.get(FN_DEBUFFS) && debuffs.get(DEBUFF_BLINDNESS);
    }

    public double getMovementSpeedAttributeWithoutSlowness(Player player, double original) {
        if (!isEnabled() || !allowsClientMovementOverride(mode.get()) || !isLocalPlayer(player)
                || !functions.get(FN_DEBUFFS) || !debuffs.get(DEBUFF_SLOWNESS)) {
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
        if (!isEnabled() || state == null || !functions.get(FN_ENV_BLOCKS)
                || !allowsClientMovementOverride(mode.get())) {
            return false;
        }
        if (state.is(Blocks.COBWEB) && envBlocks.get(ENV_WEB)) {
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
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)
                || !allowsClientMovementOverride(mode.get())) {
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
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)
                || !allowsClientMovementOverride(mode.get())) {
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
        if (!isEnabled() || !allowsClientMovementOverride(mode.get())
                || !functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_SOUL)) {
            return vanilla;
        }
        if (isVulcan297()) {
            return (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_VELOCITY_MULTIPLIER);
        }
        return vanilla < 1.0F ? 1.0F : vanilla;
    }

    private boolean shouldBlockWebJump() {
        return shouldBlockWebJump(
                isEnabled(),
                mode.get(),
                functions.get(FN_ENV_BLOCKS),
                envBlocks.get(ENV_WEB),
                mc.player != null && isInsideWeb(mc.player)
        );
    }

    static boolean shouldBlockWebJump(boolean enabled, Mode mode, boolean envBlocksEnabled,
                                      boolean webEnabled, boolean insideWeb) {
        return enabled
                && mode == Mode.VULCAN_297
                && envBlocksEnabled
                && webEnabled
                && insideWeb;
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
