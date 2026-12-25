/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.mixins.accessors.PersistentProjectileEntityAccessor;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.target.TargetingUtil;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
        id = "autoblock",
        displayName = "AutoBlock",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.PROTECT,
        description = "module.autoblock.description")
public final class AutoBlock extends Module {
    private static final int LOOKAHEAD_TICKS = 8;
    private final Minecraft mc = Minecraft.getInstance();
    private LocalPlayer owner;
    private InteractionHand hand;
    private KeyMapping heldKey;

    @EventHandler(priority = 900)
    private void onGameTick(GameTickEvent event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.level() != mc.level || mc.gameMode == null
                || mc.options == null || !mc.isWindowActive() || ClientScreen.current(mc) != null
                || !player.isAlive() || player.isRemoved() || player.isSpectator() || player.isSleeping()
                || mc.gameMode.isDestroying() || mc.options.keyAttack.isDown()) {
            release();
            return;
        }

        KeyMapping use = mc.options.keyUse;
        if (heldKey != null) {
            if (heldKey != use || !use.isDown() || MinecraftInputAdapter.isPressed(use)
                    || !ownsShield(player) || !usable(player, hand) || !threatened(player)) release();
            return;
        }
        if (player.isUsingItem() || use.isDown() || MinecraftInputAdapter.isPressed(use)) return;
        boolean mainHandAvailable = !InventorySwap.INSTANCE.isHotbarLeased()
                && !InventorySwap.INSTANCE.hasPendingActions()
                && InventorySwap.INSTANCE.effectiveSelectedSlot() == InventorySwap.INSTANCE.clientSelectedSlot();
        InteractionHand shield = usable(player, InteractionHand.OFF_HAND) ? InteractionHand.OFF_HAND
                : usable(player, InteractionHand.MAIN_HAND) && mainHandAvailable
                ? InteractionHand.MAIN_HAND : null;
        if (shield == null || !threatened(player)) return;

        // Start the shield directly so vanilla cannot use the other hand or open a block under the crosshair.
        if (!InventorySwap.INSTANCE.useItem(shield).consumesAction() || !isEnabled()
                || player != mc.player || player.level() != mc.level || !player.isUsingItem()
                || player.getUsedItemHand() != shield || !player.getUseItem().is(Items.SHIELD)) return;
        owner = player;
        hand = shield;
        heldKey = use;
        use.setDown(true);
    }

    private static boolean usable(LocalPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return stack.is(Items.SHIELD) && !player.getCooldowns().isOnCooldown(stack);
    }

    private boolean ownsShield(LocalPlayer player) {
        return player == owner && player.isUsingItem() && player.getUsedItemHand() == hand
                && player.getUseItem().is(Items.SHIELD);
    }

    @Override
    public void onDisable() {
        release();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        release();
    }

    private void release() {
        if (heldKey == null) return;
        // A physical press transfers the ongoing use to vanilla, including when Use is rebound.
        boolean manual = MinecraftInputAdapter.isPressed(heldKey);
        if (!manual) heldKey.setDown(false);
        boolean stop = !manual && mc.gameMode != null && mc.level == owner.level() && ownsShield(mc.player);
        heldKey = null;
        owner = null;
        hand = null;
        if (stop) mc.gameMode.releaseUsingItem(mc.player);
    }

    private boolean threatened(LocalPlayer player) {
        AABB body = player.getBoundingBox();
        Vec3 look = player.getLookAngle();
        for (Entity entity : mc.level.getEntities(player, body.inflate(24), AutoBlock::potentialThreat)) {
            Vec3 source;
            Vec3 hit;
            if (entity instanceof Projectile projectile) {
                if (projectile.getOwner() == player) continue;
                source = projectile.position();
                hit = threatHit(body.inflate(0.3), look, source, projectile.getDeltaMovement().scale(LOOKAHEAD_TICKS));
            } else if (entity instanceof LivingEntity attacker) {
                if (attacker.distanceToSqr(player) > 36 || attacker.isAlliedTo(player)
                        || !TargetingUtil.isHostileCombatCandidate(attacker)) continue;
                double reach = attacker instanceof Player other ? other.entityInteractionRange() : 3.0;
                source = attacker.getEyePosition();
                hit = threatHit(body, look, source, attacker.getLookAngle().scale(reach));
            } else continue;
            if (hit != null && mc.level.clip(new ClipContext(source, hit, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    private static boolean potentialThreat(Entity entity) {
        if (!entity.isAlive() || entity.isRemoved() || entity.isSpectator()) return false;
        if (entity instanceof AbstractArrow arrow) return !((PersistentProjectileEntityAccessor) arrow).combatant$isInGround();
        return entity instanceof Fireball || entity instanceof ShulkerBullet
                || entity instanceof Player player && (player.isSwinging() || RightClickShield.isWeapon(player.getMainHandItem()))
                || entity instanceof Mob mob && (mob.isAggressive() || mob.isSwinging());
    }

    static Vec3 threatHit(AABB body, Vec3 look, Vec3 source, Vec3 travel) {
        // Shields protect the forward horizontal half-plane, independently of camera pitch.
        double dx = source.x - (body.minX + body.maxX) * 0.5;
        double dz = source.z - (body.minZ + body.maxZ) * 0.5;
        if (dx * look.x + dz * look.z <= 0 || dx * travel.x + dz * travel.z >= 0) return null;
        return body.clip(source, source.add(travel)).orElse(null);
    }
}
