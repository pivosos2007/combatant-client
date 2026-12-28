/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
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
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.item.EnchantUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.function.Predicate;

@ModuleInfo(
        id = "automend",
        displayName = "AutoMend",
        aliases = {"AutoExperience", "AutoRepair", "PacketExp"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.automend.description")
public final class AutoMend extends Module {
    private static final int ROTATION_PRIORITY = 45;
    private static final BooleanGroupValue.Member TARGET_ARMOR = BooleanGroupValue.Member.of("armor", true);
    private static final BooleanGroupValue.Member TARGET_MAIN_HAND = BooleanGroupValue.Member.of("main_hand", true);
    private static final BooleanGroupValue.Member TARGET_OFF_HAND = BooleanGroupValue.Member.of("off_hand", true);

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("targets") private final BooleanGroupValue targets = new BooleanGroupValue("autoMendTargets", defaultTargets());
    @SettingId("repair_below") private final NumberValue<Float> repairBelow =
            new NumberValue<Float>("autoMendRepairBelow", 85.0F, 5.0F, 99.0F);
    @SettingId("mode") private final EnumValue<Mode> mode =
            new EnumValue<>("autoMendMode", Mode.NORMAL, Mode.values());
    @SettingId("cooldown_ticks") private final NumberValue<Integer> cooldownTicks =
            new NumberValue<Integer>("autoMendCooldownTicks", 1, 0, 20);

    private int cooldown;
    private boolean pendingRotation;

    @Override
    public void onEnable() {
        resetState(false);
    }

    @Override
    public void onDisable() {
        resetState(true);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetState(false);
        RotationManager.INSTANCE.release(this, false);
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || mc.isPaused()) {
            resetState(true);
            return;
        }

        if (cooldown > 0) {
            cooldown--;
            return;
        }

        if (pendingRotation || player.isUsingItem() || !needsRepair(player)) return;
        if (!hasExperienceBottle(player)) return;
        if (requiresInventoryClick() && !PacketWindow.INSTANCE.stationaryForClick()) return;

        pendingRotation = true;
    }

    @EventHandler(priority = 20)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.PRE || !isEnabled() || !pendingRotation) return;

        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !needsRepair(player)) {
            pendingRotation = false;
            return;
        }

        RotationTarget target = new RotationTarget(
                new Rotation(player.getYRot(), 90.0F),
                player,
                java.util.List.of(),
                1,
                4.0F,
                false,
                MovementCorrection.SILENT,
                new RestrictedSingleUseAction(this::throwExperience)
        );
        RotationManager.INSTANCE.setRotationTarget(target, ROTATION_PRIORITY, this);
    }

    private void throwExperience() {
        if (!pendingRotation) return;
        pendingRotation = false;

        LocalPlayer player = mc.player;
        if (!isEnabled() || player == null || mc.gameMode == null || !needsRepair(player)) return;

        Predicate<ItemStack> predicate = stack -> stack != null && !stack.isEmpty() && stack.is(Items.EXPERIENCE_BOTTLE);
        InventorySwapRequest request = InventorySwapRequest.builder(predicate, () -> useExperience(player))
                .scope(InventorySearchScope.FULL)
                .visibility(InventorySwapVisibility.SILENT)
                .restore(true)
                .actionKind(InventoryActionKind.USE_ITEM)
                .build();

        // PACKET mode keeps throwing every tick; NORMAL waits out the cooldown. One use per tick either way.
        if (InventorySwap.INSTANCE.execute(request)) {
            cooldown = mode.get() == Mode.PACKET ? 0 : cooldownTicks.get();
        }
    }

    private void useExperience(LocalPlayer player) {
        InteractionResult result = InventorySwap.INSTANCE.useItem(InteractionHand.MAIN_HAND);
        if (result != null && result.consumesAction()) InventorySwap.INSTANCE.swingHand(InteractionHand.MAIN_HAND);
    }

    private boolean needsRepair(LocalPlayer player) {
        Holder<Enchantment> mending = EnchantUtil.holder(mc.level, Enchantments.MENDING);
        if (mending == null) return false;

        if (targets.get(TARGET_ARMOR)) {
            if (needsRepair(player.getItemBySlot(EquipmentSlot.HEAD), mending)) return true;
            if (needsRepair(player.getItemBySlot(EquipmentSlot.CHEST), mending)) return true;
            if (needsRepair(player.getItemBySlot(EquipmentSlot.LEGS), mending)) return true;
            if (needsRepair(player.getItemBySlot(EquipmentSlot.FEET), mending)) return true;
        }
        if (targets.get(TARGET_MAIN_HAND) && needsRepair(player.getMainHandItem(), mending)) return true;
        return targets.get(TARGET_OFF_HAND) && needsRepair(player.getOffhandItem(), mending);
    }

    private boolean needsRepair(ItemStack stack, Holder<Enchantment> mending) {
        if (stack == null || stack.isEmpty() || !stack.isDamageableItem() || !stack.isDamaged()) return false;
        if (EnchantmentHelper.getItemEnchantmentLevel(mending, stack) <= 0) return false;
        int maxDamage = stack.getMaxDamage();
        if (maxDamage <= 0) return false;
        float remaining = (maxDamage - stack.getDamageValue()) * 100.0F / maxDamage;
        return remaining <= repairBelow.get();
    }

    private boolean hasExperienceBottle(LocalPlayer player) {
        for (int slot = 0; slot < 36; slot++) {
            if (player.getInventory().getItem(slot).is(Items.EXPERIENCE_BOTTLE)) return true;
        }
        return false;
    }

    private boolean requiresInventoryClick() {
        Predicate<ItemStack> predicate = stack -> stack != null && !stack.isEmpty() && stack.is(Items.EXPERIENCE_BOTTLE);
        return !InventorySwap.INSTANCE.findHotbar(predicate).found()
                && InventorySwap.INSTANCE.findInventory(predicate).found();
    }

    private void resetState(boolean releaseRotation) {
        cooldown = 0;
        pendingRotation = false;
        if (releaseRotation) RotationManager.INSTANCE.release(this);
    }

    private static List<BooleanGroupValue.Member> defaultTargets() {
        return List.of(TARGET_ARMOR, TARGET_MAIN_HAND, TARGET_OFF_HAND);
    }

    public enum Mode implements EnumValue.IdProvider {
        NORMAL("normal"),
        PACKET("packet");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }
}
