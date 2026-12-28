/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicReference;

@ModuleInfo(
        id = "autofish",
        displayName = "AutoFish",
        aliases = {"FishBot", "FishingHelper"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.autofish.description")
public final class AutoFish extends Module {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("recast_delay") private final NumberValue<Integer> recastDelay =
            new NumberValue<Integer>("autoFishRecastDelay", 6, 2, 40);
    @SettingId("auto_cast") private final BooleanValue autoCast =
            new BooleanValue("autoFishAutoCast", true);
    @SettingId("save_rod") private final BooleanValue saveRod =
            new BooleanValue("autoFishSaveRod", true);
    @SettingId("minimum_durability") private final NumberValue<Integer> minimumDurability = new NumberValue<Integer>("autoFishMinimumDurability", 10, 1, 100).visibleWhen(saveRod::get);

    private final AtomicReference<FishingHook> pendingBite = new AtomicReference<>();
    private int recastTicks;
    private int initialCastTicks;
    private boolean pendingReelAfterSwap;
    private boolean warnedNoRod;

    @Override
    public void onEnable() {
        resetState();
    }

    @Override
    public void onDisable() {
        resetState();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetState();
    }

    /** Runs at tick start, before movement; casting and rod replacement stay in a pre-movement window. */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;

        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.level == null) {
            resetState();
            return;
        }

        InteractionHand rodHand = rodHand(player);
        if (rodHand == null) {
            resetState();
            return;
        }

        boolean rodSwapPending = InventorySwap.INSTANCE.hasQueuedInventoryAction(this, InventoryActionKind.INVENTORY_CLICK);
        if (saveRod.get() && isLowDurability(player.getItemInHand(rodHand))) {
            if (!rodSwapPending && !replaceRod(player, rodHand)) {
                if (!warnedNoRod) {
                    warnedNoRod = true;
                    NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoFish.class, NotificationMessage.Severity.WARNING, I18n.get("notification.autofish.no_replacement")));
                }
            }
            return;
        }
        warnedNoRod = false;

        if (rodSwapPending) InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);

        if (pendingReelAfterSwap) {
            pendingReelAfterSwap = false;
            if (player.fishing != null) {
                useRod(player, rodHand);
                recastTicks = recastDelay.get();
                pendingBite.set(null);
                return;
            }
        }

        FishingHook bite = pendingBite.getAndSet(null);
        if (bite != null && bite == player.fishing) {
            useRod(player, rodHand);
            recastTicks = recastDelay.get();
            return;
        }

        if (recastTicks > 0) {
            recastTicks--;
            if (recastTicks == 0 && player.fishing == null) {
                InteractionHand currentHand = rodHand(player);
                if (currentHand != null) useRod(player, currentHand);
            }
            return;
        }

        if (player.fishing == null && autoCast.get()) {
            initialCastTicks++;
            if (initialCastTicks >= recastDelay.get()) {
                initialCastTicks = 0;
                useRod(player, rodHand);
            }
        } else {
            initialCastTicks = 0;
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!isEnabled() || !(event.getPacket() instanceof ClientboundSoundPacket sound)) return;
        if (sound.getSound().value() != SoundEvents.FISHING_BOBBER_SPLASH) return;

        LocalPlayer player = mc.player;
        if (player == null) return;
        FishingHook hook = player.fishing;
        if (hook == null) return;

        Vec3 hookPos = hook.position();
        double dx = sound.getX() - hookPos.x;
        double dy = sound.getY() - hookPos.y;
        double dz = sound.getZ() - hookPos.z;
        if (dx * dx + dy * dy + dz * dz <= 4.0D) pendingBite.set(hook);
    }

    private boolean replaceRod(LocalPlayer player, InteractionHand currentHand) {
        int bestSlot = bestReplacementSlot(player);
        if (bestSlot < 0) return false;

        if (currentHand == InteractionHand.MAIN_HAND && bestSlot < 9) {
            if (!InventorySwap.INSTANCE.selectHotbar(bestSlot)) return false;
            InteractionHand replacementHand = rodHand(player);
            if (player.fishing != null && replacementHand != null) {
                useRod(player, replacementHand);
                recastTicks = recastDelay.get();
                pendingBite.set(null);
            }
            return true;
        }

        return InventorySwap.INSTANCE.command(
                this,
                InventoryActionKind.INVENTORY_CLICK,
                () -> {
                    if (!isEnabled() || mc.player != player || !saveRod.get() || rodHand(player) != currentHand
                            || !isLowDurability(player.getItemInHand(currentHand))) return;
                    ItemStack replacement = player.getInventory().getItem(bestSlot);
                    if (!replacement.is(Items.FISHING_ROD) || isLowDurability(replacement)) return;

                    boolean swapped;
                    boolean didClickSwap = false;
                    if (currentHand == InteractionHand.OFF_HAND) {
                        int screenSlot = InventorySwap.mapInventoryToScreenSlot(bestSlot);
                        swapped = screenSlot >= 0 && InventorySwap.INSTANCE.clickSwap(screenSlot, 40);
                        didClickSwap = swapped;
                    } else if (bestSlot < 9) {
                        swapped = InventorySwap.INSTANCE.selectHotbar(bestSlot);
                    } else {
                        int selected = InventorySwap.INSTANCE.clientSelectedSlot();
                        int screenSlot = InventorySwap.mapInventoryToScreenSlot(bestSlot);
                        swapped = screenSlot >= 0 && InventorySwap.INSTANCE.clickSwap(screenSlot, selected)
                                && InventorySwap.INSTANCE.selectHotbar(selected);
                        didClickSwap = swapped;
                    }
                    if (!swapped) return;

                    InteractionHand replacementHand = rodHand(player);
                    if (player.fishing != null && replacementHand != null) {
                        if (didClickSwap) {
                            pendingReelAfterSwap = true;
                            pendingBite.set(null);
                        } else {
                            useRod(player, replacementHand);
                            recastTicks = recastDelay.get();
                            pendingBite.set(null);
                        }
                    }
                }
        );
    }

    private int bestReplacementSlot(LocalPlayer player) {
        int bestSlot = -1;
        int bestDurability = minimumDurability.get();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.is(Items.FISHING_ROD)) continue;
            int durability = remainingDurability(stack);
            if (durability <= bestDurability) continue;
            bestDurability = durability;
            bestSlot = slot;
        }
        return bestSlot;
    }

    private boolean isLowDurability(ItemStack stack) {
        return stack.is(Items.FISHING_ROD) && remainingDurability(stack) <= minimumDurability.get();
    }

    private int remainingDurability(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamageValue();
    }

    private InteractionHand rodHand(LocalPlayer player) {
        if (player.getMainHandItem().is(Items.FISHING_ROD)) return InteractionHand.MAIN_HAND;
        if (player.getOffhandItem().is(Items.FISHING_ROD)) return InteractionHand.OFF_HAND;
        return null;
    }

    private void useRod(LocalPlayer player, InteractionHand hand) {
        InteractionResult result = InventorySwap.INSTANCE.useItem(hand);
        if (result != null && result.consumesAction()) player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
    }

    private void resetState() {
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        pendingBite.set(null);
        recastTicks = 0;
        initialCastTicks = 0;
        pendingReelAfterSwap = false;
        warnedNoRod = false;
    }
}
