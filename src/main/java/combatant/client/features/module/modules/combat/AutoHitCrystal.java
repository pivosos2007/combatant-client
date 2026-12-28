/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.combat;

import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import combatant.client.util.combat.AttackUtil;
import combatant.client.features.module.modules.combat.autocrystal.AutoCrystalInteractionUtil;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.combat.CombatBlockUseUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;

/**
 * Hit-crystal macro driven by the player's own aim: obsidian on the looked-at block, crystal on top of it, then the
 * crystal is detonated. Everything runs in the pre-rotation phase so it never interleaves with post-movement packets.
 */
@ModuleInfo(
        id = "autohitcrystal",
        displayName = "AutoHitCrystal",
        aliases = {"HitCrystal", "CrystalMacro", "ObiCrystal"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.LEGIT,
        description = "module.autohitcrystal.description")
public final class AutoHitCrystal extends Module {

    private static final int TIMEOUT_TICKS = 20;
    /** Stays inside the interaction ranges GrimAC's FarPlace and Reach checks allow. */
    private static final double REACH_MARGIN = 0.1;

    private final Minecraft mc = Minecraft.getInstance();

    @BindSetting @SettingId("activation_key") private final ActionBind activationKey = new ActionBind(new KeyBindValue("autoHitCrystalKey", "NONE"), BindMode.HOLD);
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("autoHitCrystalMode", Mode.SINGLE, Mode.values());
    @SettingId("obsidian_delay") private final NumberValue<Integer> obsidianDelay = new NumberValue<Integer>("autoHitCrystalObsidianDelay", 0, 0, 10);
    @SettingId("place_delay") private final NumberValue<Integer> placeDelay = new NumberValue<Integer>("autoHitCrystalPlaceDelay", 0, 0, 10);
    @SettingId("break_delay") private final NumberValue<Integer> breakDelay = new NumberValue<Integer>("autoHitCrystalBreakDelay", 0, 0, 10);
    @SettingId("switch_back") private final BooleanValue switchBack = new BooleanValue("autoHitCrystalSwitchBack", true);

    private State state = State.IDLE;
    private boolean keyWasHeld;
    private BlockPos base;
    private int waitTicks;
    private int stateTicks;
    private int originalSlot = -1;

    @Override
    public void onEnable() {
        keyWasHeld = keyHeld();
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @EventHandler
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (!isEnabled() || event.getType() != RotationUpdateEvent.Type.PRE) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) {
            reset();
            return;
        }

        boolean held = keyHeld();
        boolean pressed = held && !keyWasHeld;
        keyWasHeld = held;

        if (state == State.IDLE) {
            boolean start = mode.get() == Mode.SPAM ? held : pressed;
            if (start && noScreen()) begin(player);
            return;
        }

        if (++stateTicks > TIMEOUT_TICKS || !noScreen()) {
            reset();
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        // Attacking or placing while an item is in use flags GrimAC MultiActionsA/E; vanilla blocks both too.
        if (player.isUsingItem()) return;

        switch (state) {
            case OBSIDIAN -> placeObsidian(player);
            case CRYSTAL -> placeCrystal(player);
            case BREAK -> breakCrystal(player);
            default -> {
            }
        }
    }

    private boolean noScreen() {
        return combatant.client.util.screen.ClientScreen.current(mc) == null;
    }

    private void begin(LocalPlayer player) {
        base = null;
        originalSlot = InventorySwap.INSTANCE.clientSelectedSlot();
        stateTicks = 0;
        waitTicks = 0;

        if (mc.hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof EndCrystal crystal && crystal.isAlive()) {
            base = crystal.blockPosition().below();
            state = State.BREAK;
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            reset();
            return;
        }
        BlockPos looked = hit.getBlockPos();
        if (isBase(looked)) {
            base = looked;
            state = State.CRYSTAL;
            return;
        }
        state = State.OBSIDIAN;
        waitTicks = obsidianDelay.get();
    }

    private void placeObsidian(LocalPlayer player) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            reset();
            return;
        }
        int slot = findHotbar(player, Items.OBSIDIAN);
        if (slot < 0) {
            reset();
            return;
        }
        BlockPos target = hit.getBlockPos().relative(hit.getDirection());
        if (!mc.level.getBlockState(target).canBeReplaced() || !spaceAbove(target)) {
            reset();
            return;
        }
        if (!clickable(player, hit)) {
            return;
        }
        if (!InventorySwap.INSTANCE.selectHotbar(slot)) {
            return; // The Grim window does not allow the slot change yet; retry next tick.
        }
        if (!CombatBlockUseUtil.admitBlockInteraction(mc)) {
            return; // Another module already used this tick or the window is closed; retry next tick.
        }
        if (!interact(player, InteractionHand.MAIN_HAND, hit)) {
            reset();
            return;
        }
        base = target;
        state = State.CRYSTAL;
        waitTicks = placeDelay.get();
    }

    private void placeCrystal(LocalPlayer player) {
        if (base == null || !isBase(base)) {
            // The obsidian may still be in flight; the timeout resets the macro if it never lands.
            return;
        }
        if (!spaceAbove(base)) {
            reset();
            return;
        }
        // The placement has to be made along the real aim: GrimAC RotationPlace rejects a click on a block the
        // rotation does not point at, so without that aim the macro waits (the timeout covers it).
        if (!(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(base)) {
            return;
        }
        if (!clickable(player, hit)) {
            return;
        }
        InteractionHand hand;
        if (player.getOffhandItem().is(Items.END_CRYSTAL)) {
            hand = InteractionHand.OFF_HAND;
        } else {
            int slot = findHotbar(player, Items.END_CRYSTAL);
            if (slot < 0) {
                reset();
                return;
            }
            if (!InventorySwap.INSTANCE.selectHotbar(slot)) {
                return; // Retry next tick.
            }
            hand = InteractionHand.MAIN_HAND;
        }
        if (!CombatBlockUseUtil.admitBlockInteraction(mc)) {
            return; // Another module already used this tick or the window is closed; retry next tick.
        }
        if (!interact(player, hand, hit)) {
            reset();
            return;
        }
        state = State.BREAK;
        waitTicks = breakDelay.get();
    }

    private void breakCrystal(LocalPlayer player) {
        if (base == null) {
            reset();
            return;
        }
        // GrimAC Reach/hitbox check the look direction: only the crystal under the crosshair is hit.
        if (!(mc.hitResult instanceof EntityHitResult looking)
                || !(looking.getEntity() instanceof EndCrystal crystal)
                || !crystal.isAlive() || !crystal.blockPosition().below().equals(base)) {
            return; // Wait for the server to spawn it; timeout covers a rejected placement.
        }

        double reach = player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) - REACH_MARGIN;
        if (AutoCrystalInteractionUtil.distanceSqToBox(FaceVisibility.serverEyePosition(player),
                crystal.getBoundingBox()) > reach * reach) {
            return; // Out of reach of the position the server last saw; wait.
        }
        if (switchBack.get() && originalSlot >= 0 && originalSlot < 9
                && InventorySwap.INSTANCE.clientSelectedSlot() != originalSlot) {
            restoreSlot();
            if (!InventorySwap.INSTANCE.attackSlotReady()) {
                return;
            }
        }
        if (!InventorySwap.INSTANCE.attackSlotReady()) {
            return;
        }
        if (CombatBlockUseUtil.containerBusy(mc)
                || !PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.ATTACK_ENTITY)
                || PacketWindow.INSTANCE.isPostMovement()) {
            return; // A block interaction, open menu or post-move window owns this tick; retry next tick.
        }
        mc.gameMode.attack(player, crystal);
        AttackUtil.swingMainHand(player);
        originalSlot = -1;
        finishCycle(player);
    }

    private void finishCycle(LocalPlayer player) {
        if (mode.get() == Mode.SPAM && keyHeld()) {
            // Keep spamming: the next cycle starts on the next tick from the current aim.
            base = null;
            state = State.IDLE;
            return;
        }
        reset();
    }

    private boolean interact(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        InteractionResult result = mc.gameMode.useItemOn(player, hand, hit);
        if (result == null || !result.consumesAction()) return false;
        player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
        return true;
    }

    /**
     * GrimAC judges a click sent before the movement packet from the last position the server received: the clicked
     * face must face those eyes (PositionPlace) and the block must be in reach of them (FarPlace). The crosshair hit
     * comes from the interpolated render eye, which can differ from both on the edge.
     */
    private boolean clickable(LocalPlayer player, BlockHitResult hit) {
        if (hit == null || hit.getLocation() == null) return false;
        if (!FaceVisibility.isVisible(player, hit.getBlockPos(), hit.getDirection())) return false;
        double range = player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) - REACH_MARGIN;
        if (range <= 0.0 || !BlockInteractionPipeline.cubeWithinReach(player, hit.getBlockPos(), range)) {
            return false;
        }
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        return server != null && BlockInteractionPipeline.rayMeetsCube(
                FaceVisibility.serverEyePosition(player), server, hit.getBlockPos(), range);
    }

    private boolean isBase(BlockPos pos) {
        var block = mc.level.getBlockState(pos).getBlock();
        return block == Blocks.OBSIDIAN || block == Blocks.BEDROCK;
    }

    private boolean spaceAbove(BlockPos pos) {
        BlockPos above = pos.above();
        if (!mc.level.getBlockState(above).isAir()) return false;
        AABB box = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0);
        return mc.level.getEntities((Entity) null, box, entity -> !(entity instanceof EndCrystal) || !entity.isAlive()).isEmpty();
    }

    private static int findHotbar(LocalPlayer player, Item item) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private void restoreSlot() {
        if (originalSlot >= 0 && originalSlot < 9) InventorySwap.INSTANCE.restoreHotbar(originalSlot);
    }

    private void reset() {
        LocalPlayer player = mc.player;
        if (state != State.IDLE && switchBack.get() && player != null && mc.gameMode != null) {
            restoreSlot();
        }
        state = State.IDLE;
        base = null;
        waitTicks = 0;
        stateTicks = 0;
        originalSlot = -1;
    }

    private boolean keyHeld() {
        return !activationKey.isNone() && activationKey.isHeld();
    }

    private enum State {
        IDLE, OBSIDIAN, CRYSTAL, BREAK
    }

    public enum Mode {
        SINGLE, SPAM
    }
}
