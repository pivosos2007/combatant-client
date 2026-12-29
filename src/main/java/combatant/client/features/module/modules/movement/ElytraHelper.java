/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.features.module.hud.HudActionData;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.player.ElytraRecastUtil;
import combatant.client.util.player.inventory.FireworkUseController;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.pvp.client.CooldownsState;

@ModuleInfo(
        id = "elytrahelper",
        displayName = "ElytraHelper",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.elytrahelper.description")
public class ElytraHelper extends Module implements HudActionData.ElytraSwapSource, HudActionData.FireworkSource {

    private static final String SETTING_AUTO_TAKEOFF = "auto_takeoff";
    private static final String ACTION_SWAP_ELYTRA = "swap_elytra";
    private static final String ACTION_USE_FIREWORK = "use_firework";
    private static final String SETTING_RECAST_MODE = "recast_mode";
    private static final String SETTING_RECAST_AUTO_WALK = "recast_auto_walk";
    private static final String SETTING_RECAST_AUTO_JUMP = "recast_auto_jump";
    private static final String SETTING_RECAST_ALLOW_BROKEN = "recast_allow_broken";
    private static final String SETTING_RECAST_DELAY = "recast_delay";
    private static final int MANUAL_FIREWORK_COOLDOWN_TICKS = FireworkUseController.DEFAULT_MANUAL_COOLDOWN_TICKS;
    private final Minecraft client = Minecraft.getInstance();
    @SettingId(SETTING_AUTO_TAKEOFF) private final BooleanValue autoTakeoff =
            new BooleanValue("auto_takeoff", true);
    @SettingId(SETTING_RECAST_MODE) private final EnumValue<ElytraRecastUtil.Mode> recastMode =
            new EnumValue<>("recast_mode", ElytraRecastUtil.Mode.NORMAL, ElytraRecastUtil.Mode.values());
    @SettingId(SETTING_RECAST_AUTO_WALK) private final BooleanValue recastAutoWalk =
            new BooleanValue("recast_auto_walk", true);
    @SettingId(SETTING_RECAST_AUTO_JUMP) private final BooleanValue recastAutoJump =
            new BooleanValue("recast_auto_jump", true);
    @SettingId(SETTING_RECAST_ALLOW_BROKEN) private final BooleanValue recastAllowBroken =
            new BooleanValue("recast_allow_broken", true);
    @SettingId(SETTING_RECAST_DELAY) private final NumberValue<Integer> recastDelay =
            new NumberValue<Integer>("recast_delay", 0, 0, 5);
    private ItemStack previousChest = ItemStack.EMPTY;
    private boolean swapLock = false;
    private boolean pendingFirework = false;
    private boolean queuedFireworkUse = false;
    private boolean queuedJump = false;
    private boolean pendingAutoTakeoff = false;
    // Ticks to wait after the takeoff jump before attempting the in-air glide start
    private int glideDelayTicks = 0;
    private static final int FIREWORK_HUD_GLIDE_GRACE_TICKS = 24;
    private static final int AUTO_EQUIP_RETRY_TICKS = 8;
    private static final int TAKEOFF_JUMP_RETRY_TICKS = 5;
    private static final int TAKEOFF_PACKET_RETRY_TICKS = 5;
    private static final int TAKEOFF_TIMEOUT_TICKS = 60;
    private int autoTakeoffStartedTick = Integer.MIN_VALUE;
    private int lastAutoEquipTick = Integer.MIN_VALUE;
    private int lastTakeoffJumpTick = Integer.MIN_VALUE;
    private int firstGlideAttemptTick = Integer.MIN_VALUE;
    private int lastGlidePacketTick = Integer.MIN_VALUE;
    private LocalPlayer fireworkHudPlayer;
    private int lastFireworkGlideTick = Integer.MIN_VALUE;

    @SettingId(ACTION_SWAP_ELYTRA) @BindSetting private final combatant.client.config.values.ActionBind swapElytraBind =
            new ActionBind(new KeyBindValue(ACTION_SWAP_ELYTRA, "R"), BindMode.PRESS);
    @SettingId(ACTION_USE_FIREWORK) @BindSetting private final combatant.client.config.values.ActionBind useFireworkBind =
            new ActionBind(new KeyBindValue(ACTION_USE_FIREWORK, "F"), BindMode.PRESS);

    {
        toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord("LEFT_CTRL+R"));
    }

    @Override
    public HudActionData.ElytraSwapStatus elytraSwapStatus() {
        LocalPlayer player = client.player;
        boolean equipped = player != null && player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        boolean swappable = player != null && (equipped
                ? findPreviousOrAnyChest(player) >= 0 : findElytra(player) >= 0);
        return new HudActionData.ElytraSwapStatus(equipped, swappable);
    }

    @Override
    public HudActionData.FireworkStatus fireworkStatus() {
        LocalPlayer player = client.player;
        if (player != fireworkHudPlayer) {
            fireworkHudPlayer = player;
            lastFireworkGlideTick = Integer.MIN_VALUE;
        }
        boolean flying = player != null && player.isFallFlying();
        if (flying) lastFireworkGlideTick = player.tickCount;
        boolean recentGlide = player != null && lastFireworkGlideTick != Integer.MIN_VALUE
                && player.tickCount >= lastFireworkGlideTick
                && player.tickCount - lastFireworkGlideTick <= FIREWORK_HUD_GLIDE_GRACE_TICKS;
        boolean hasRockets = hasItem(player, Items.FIREWORK_ROCKET);
        boolean canTakeoff = player != null && autoTakeoff.get() && !player.isPassenger()
                && (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) || findElytra(player) >= 0);
        boolean eligible = hasRockets && (flying || recentGlide || pendingAutoTakeoff
                || pendingFirework || canTakeoff);
        boolean cooldown = CooldownsState.MANAGER.isInPvp()
                && CooldownsState.MANAGER.isCooling(Items.FIREWORK_ROCKET)
                || !FireworkUseController.INSTANCE.canPassCooldown(MANUAL_FIREWORK_COOLDOWN_TICKS);
        boolean queued = pendingFirework || queuedFireworkUse;
        return new HudActionData.FireworkStatus(eligible, queued && hasRockets,
                flying && hasRockets && !cooldown, cooldown ? 1.0f : 0.0f);
    }

    private static boolean hasItem(LocalPlayer player, net.minecraft.world.item.Item item) {
        if (player == null || item == null) return false;
        if (player.getOffhandItem().is(item)) return true;
        for (int slot = 0; slot < 36; slot++) {
            if (player.getInventory().getItem(slot).is(item)) return true;
        }
        return false;
    }

    private boolean isRecastActive() {
        if (!isEnabled()) return false;
        return client != null && client.options != null && client.options.keyJump.isDown();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (client.player == null || client.gameMode == null) return;

        LocalPlayer player = client.player;

        if (swapElytraBind.isPressedOnce() && !swapLock) {
            swapLock = true;
            swapChest();
        }
        if (!swapElytraBind.isHeld()) {
            swapLock = false;
        }

        if (glideDelayTicks > 0) {
            glideDelayTicks--;
        }
        if (pendingFirework && player.isFallFlying()) {
            pendingFirework = false;
            queueFireworkUse();
        }
        if (pendingAutoTakeoff) {
            tickAutoTakeoff(player);
        }

        if (useFireworkBind.isPressedOnce()) {
            handleFireworkOrTakeoff(player);
        } else if (useFireworkBind.isHeld() && player.isFallFlying() && canQueueManualFirework(player, false)) {
            queueFireworkUse();
        }
        if (isRecastActive()) {
            handleRecast(player);
        } else if (!pendingAutoTakeoff) {
            ElytraRecastUtil.INSTANCE.reset(this);
        }
    }

    @Override
    public void onDisable() {
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        if (client == null) return;
        InventorySwap.INSTANCE.releaseHotbar(this);
        queuedJump = false;
        pendingAutoTakeoff = false;
        pendingFirework = false;
        queuedFireworkUse = false;
        glideDelayTicks = 0;
        resetTakeoffTimers();
        fireworkHudPlayer = null;
        lastFireworkGlideTick = Integer.MIN_VALUE;
        ElytraRecastUtil.INSTANCE.reset(this);
    }

    private void handleRecast(LocalPlayer player) {
        ElytraRecastUtil.INSTANCE.request(
                this,
                player,
                recastMode.get(),
                recastAllowBroken.get(),
                !recastAutoJump.get(),
                recastAutoWalk.get(),
                recastDelay.get()
        );
        ElytraRecastUtil.INSTANCE.tick(this, player);
    }

    //           FIREWORK + AUTO TAKEOFF
    private void handleFireworkOrTakeoff(LocalPlayer player) {

        // Respect PVP firework cooldown first.
        if (CooldownsState.MANAGER.isInPvp()
                && CooldownsState.MANAGER.isCooling(Items.FIREWORK_ROCKET)) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(ElytraHelper.class, NotificationMessage.Severity.WARNING, "Firework is on cooldown"));
            return;
        }

        // Already gliding: queue the firework in sync phase. Holding the action keeps retrying,
        // but FireworkUseController and KillAura sync gates decide the actual shot frame.
        if (player.isFallFlying()) {
            clearAutoTakeoff();
            if (canQueueManualFirework(player, true)) {
                queueFireworkUse();
            }
            pendingFirework = false;
            return;
        }

        // AUTO TAKEOFF
        if (!autoTakeoff.get() || player.isPassenger()) return;
        // The firework action is also an auto-takeoff request. Equip available
        // elytra first; a ground jump with a chestplate cannot start gliding.
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)
                && findElytra(player) < 0) return;
        if (pendingAutoTakeoff) {
            pendingFirework = true;
            return;
        }

        // Queue jump for sync phase; water and lava are allowed.
        pendingAutoTakeoff = true;
        autoTakeoffStartedTick = player.tickCount;
        if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && canJumpNow(player)) {
            queueJump();
            glideDelayTicks = player.onGround() ? 1 : 0;
        }

        // Firework will be used after glide starts.
        pendingFirework = true;
    }

    //                 DEFERRED FIREWORK USE
    private void queueFireworkUse() {
        queuedFireworkUse = true;
    }

    private boolean canQueueManualFirework(LocalPlayer player, boolean notifyCooldown) {
        if (player == null || !player.isFallFlying() || player.isUsingItem()) return false;
        if (CooldownsState.MANAGER.isInPvp()
                && CooldownsState.MANAGER.isCooling(Items.FIREWORK_ROCKET)) {
            if (notifyCooldown) {
                NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(ElytraHelper.class, NotificationMessage.Severity.WARNING, "Firework is on cooldown"));
            }
            return false;
        }
        return FireworkUseController.INSTANCE.canPassCooldown(MANUAL_FIREWORK_COOLDOWN_TICKS);
    }

    private void queueJump() {
        queuedJump = true;
    }

    private boolean canJumpNow(LocalPlayer player) {
        return player != null
                && !player.isPassenger()
                && !player.getAbilities().flying
                && (player.onGround() || player.isInWater() || player.isInLava());
    }

    private void clearAutoTakeoff() {
        pendingAutoTakeoff = false;
        queuedJump = false;
        glideDelayTicks = 0;
        resetTakeoffTimers();
    }

    private void resetTakeoffTimers() {
        autoTakeoffStartedTick = Integer.MIN_VALUE;
        lastAutoEquipTick = Integer.MIN_VALUE;
        lastTakeoffJumpTick = Integer.MIN_VALUE;
        firstGlideAttemptTick = Integer.MIN_VALUE;
        lastGlidePacketTick = Integer.MIN_VALUE;
    }

    private static boolean elapsed(int now, int previous, int ticks) {
        return previous == Integer.MIN_VALUE || now - previous >= ticks;
    }

    private void tickAutoTakeoff(LocalPlayer player) {
        if (player == null) {
            clearAutoTakeoff();
            return;
        }
        if (player.isFallFlying()) {
            clearAutoTakeoff();
            return;
        }
        if (!autoTakeoff.get() || player.isPassenger()
                || (autoTakeoffStartedTick != Integer.MIN_VALUE
                && player.tickCount - autoTakeoffStartedTick >= TAKEOFF_TIMEOUT_TICKS)) {
            clearAutoTakeoff();
            pendingFirework = false;
            ElytraRecastUtil.INSTANCE.reset(this);
            return;
        }
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            if (findElytra(player) < 0) {
                clearAutoTakeoff();
                pendingFirework = false;
                return;
            }
            // Only swap in the player inventory screen: slot 6 is NOT the chest
            // slot in another open container. Wait for inventory acknowledgement.
            if (player.containerMenu == player.inventoryMenu
                    && elapsed(player.tickCount, lastAutoEquipTick, AUTO_EQUIP_RETRY_TICKS)) {
                lastAutoEquipTick = player.tickCount;
                swapChest();
            }
            return;
        }

        if (player.isInWater() || player.isInLava()) {
            queueJump();
            glideDelayTicks = 0;
            return;
        }

        if (player.onGround()) {
            // Preserve a released-jump tick between retries. Constantly forcing
            // jump=true only makes the player bounce without a usable input edge.
            ElytraRecastUtil.INSTANCE.reset(this);
            firstGlideAttemptTick = Integer.MIN_VALUE;
            if (elapsed(player.tickCount, lastTakeoffJumpTick, TAKEOFF_JUMP_RETRY_TICKS)) {
                queueJump();
                glideDelayTicks = 1;
            }
            return;
        }

        if (glideDelayTicks > 0) {
            return;
        }

        if (player.getDeltaMovement().y > 0.0) {
            return;
        }

        // Legal start: release jump for a tick, then press it so vanilla itself sends START_FALL_FLYING
        // (Grim ElytraB/C/F: fresh jump edge, no repeated starts, not on ground).
        ElytraRecastUtil.INSTANCE.request(this, player, recastMode.get(), false, false, false, 0);
        ElytraRecastUtil.INSTANCE.tick(this, player);

        // The normal input path handles the first attempt. If another input
        // consumer suppresses its jump edge, send the vanilla start command as
        // a bounded fallback while still falling with usable elytra equipped.
        if (firstGlideAttemptTick == Integer.MIN_VALUE) {
            firstGlideAttemptTick = player.tickCount;
        } else if (player.tickCount - firstGlideAttemptTick >= 3
                && elapsed(player.tickCount, lastGlidePacketTick, TAKEOFF_PACKET_RETRY_TICKS)
                && ElytraRecastUtil.INSTANCE.canStartGliding(player, false)
                && client.getConnection() != null) {
            client.getConnection().send(new ServerboundPlayerCommandPacket(
                    player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            lastGlidePacketTick = player.tickCount;
        }
    }

    @EventHandler(priority = -1000)
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled()) return;

        if (ElytraRecastUtil.INSTANCE.handleMovementInput(this, event)) {
            return;
        }

        if (!queuedJump) return;

        LocalPlayer player = client.player;
        if (player == null) {
            queuedJump = false;
            return;
        }

        if (canJumpNow(player)) {
            event.setJump(true);
            lastTakeoffJumpTick = player.tickCount;
        }
        queuedJump = false;
    }

    @EventHandler(priority = -1000)
    private void onSync(EventSync event) {
        if (!isEnabled()) return;

        LocalPlayer player = client.player;
        MultiPlayerGameMode manager = client.gameMode;
        if (player == null || manager == null) return;

        if (ElytraRecastUtil.INSTANCE.handleSync(this, event)) {
            return;
        }

        if (!queuedFireworkUse) return;
        queuedFireworkUse = false;
        FireworkUseController.INSTANCE.use(
                event.getYaw(),
                event.getPitch(),
                true,
                true,
                true,
                MANUAL_FIREWORK_COOLDOWN_TICKS,
                true
        );
    }

    //                     SWAP / UTILS
    private void swapChest() {
        LocalPlayer player = client.player;
        if (player == null) return;

        ItemStack equipped = getChestStack(player);

        if (!isElytra(equipped)) {
            int elytraSlot = findElytra(player);
            if (elytraSlot == -1) return;
            if (!equipped.isEmpty()) previousChest = equipped.copy();
            swapInventoryWithChest(player, elytraSlot);
            return;
        }

        int chestSlot = findPreviousOrAnyChest(player);
        if (chestSlot == -1) return;
        swapInventoryWithChest(player, chestSlot);
        previousChest = ItemStack.EMPTY;
    }

    private void swapInventoryWithChest(LocalPlayer player, int invSlot) {
        if (player == null || player.inventoryMenu == null) return;
        int chestScreenSlot = 6;
        InventorySwap.INSTANCE.command(this, combatant.client.util.player.inventory.InventoryActionKind.INVENTORY_CLICK, () -> {
            LocalPlayer current = client.player;
            if (current == null || current.containerMenu != current.inventoryMenu) return;
            int invScreenSlot = InventorySwap.mapInventoryToScreenSlot(invSlot);
            if (invScreenSlot < 0) return;
            InventorySwap.INSTANCE.swapScreenSlotsNow(invScreenSlot, chestScreenSlot);
        });
    }

    private ItemStack getChestStack(LocalPlayer player) {
        return player.getInventory()
                .getItem(EquipmentSlot.CHEST.getIndex(36));
    }

    private boolean isElytra(ItemStack stack) {
        return !stack.isEmpty() && stack.is(Items.ELYTRA);
    }

    private boolean isChestplate(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ELYTRA)) return false;
        Equippable eq = stack.get(DataComponents.EQUIPPABLE);
        return eq != null && eq.slot() == EquipmentSlot.CHEST;
    }

    private int findElytra(LocalPlayer player) {
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).is(Items.ELYTRA)) return i;
        }
        return -1;
    }

    private int findPreviousOrAnyChest(LocalPlayer player) {
        if (!previousChest.isEmpty()) {
            for (int i = 0; i < 36; i++) {
                ItemStack s = player.getInventory().getItem(i);
                if (!s.isEmpty() && ItemStack.isSameItem(s, previousChest)) {
                    return i;
                }
            }
        }

        int best = findBestChestplate(player);
        if (best != -1) return best;

        for (int i = 0; i < 36; i++) {
            if (isChestplate(player.getInventory().getItem(i))) return i;
        }

        return -1;
    }

    private int findBestChestplate(LocalPlayer player) {
        int bestSlot = -1;
        int bestScore = -1;

        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            int score = getChestDefenseScore(s);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private int getChestDefenseScore(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ELYTRA)) return 0;

        int base =
                stack.is(Items.LEATHER_CHESTPLATE) ? 3 :
                        stack.is(Items.COPPER_CHESTPLATE) ? 4 :
                                stack.is(Items.CHAINMAIL_CHESTPLATE) ? 5 :
                                        stack.is(Items.GOLDEN_CHESTPLATE) ? 5 :
                                                stack.is(Items.IRON_CHESTPLATE) ? 6 :
                                                        stack.is(Items.DIAMOND_CHESTPLATE) ? 8 :
                                                                stack.is(Items.NETHERITE_CHESTPLATE) ? 9 : 0;

        if (base == 0) return 0;
        return base * 10 + getProtectionLevel(stack) * 4;
    }

    private int getProtectionLevel(ItemStack stack) {
        Holder<Enchantment> prot = getProtectionEnchant();
        return prot == null ? 0 : EnchantmentHelper.getItemEnchantmentLevel(prot, stack);
    }

    private Holder<Enchantment> getProtectionEnchant() {
        if (client.level == null) return null;
        var registry = client.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Enchantment ench = registry.getValue(Enchantments.PROTECTION);
        return ench == null ? null : registry.wrapAsHolder(ench);
    }

}
