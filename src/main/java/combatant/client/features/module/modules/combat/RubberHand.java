/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventSync;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.combat.AttackUtil;
import combatant.client.util.item.FoodUtil;

import java.util.LinkedHashMap;

@ModuleInfo(
        id = "rubberhand",
        displayName = "RubberHand",
        aliases = "MultiActions",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.rubberhand.description")
public class RubberHand extends Module {

    private static final String SETTING_ACTIONS = "actions";
    private static final BooleanGroupValue.Member ACTION_ATTACK_WHILE_SHIELD = BooleanGroupValue.Member.of("attack_while_shield", true);
    private static final BooleanGroupValue.Member ACTION_ATTACK_WHILE_EATING = BooleanGroupValue.Member.of("attack_while_eating", false);

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_ACTIONS) private final BooleanGroupValue actions = new BooleanGroupValue("rubberhand_actions", List.of(ACTION_ATTACK_WHILE_SHIELD, ACTION_ATTACK_WHILE_EATING));
    private boolean didAttackThisHold = false;

    public boolean canAttackWhileShield() {
        return isEnabled() && actions.get(ACTION_ATTACK_WHILE_SHIELD);
    }

    public boolean canAttackWhileEating() {
        return isEnabled() && actions.get(ACTION_ATTACK_WHILE_EATING);
    }

    public boolean canBypassShieldUse() {
        return canAttackWhileShield();
    }

    public boolean canBypassFoodUse() {
        return canAttackWhileEating();
    }

    @Override
    public void onDisable() {
        didAttackThisHold = false;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (mc.player == null) return;

        boolean attackPressed = mc.options.keyAttack.isDown();

        if (!attackPressed) {
            didAttackThisHold = false;
        }
    }

    @EventHandler
    private void onSync(EventSync event) {
        if (!isEnabled() || mc.player == null || mc.gameMode == null) return;
        if (didAttackThisHold) return;
        if (!mc.options.keyAttack.isDown() || !mc.options.keyUse.isDown()) return;
        if (!(mc.hitResult instanceof EntityHitResult ehr)) return;

        LocalPlayer player = mc.player;
        Entity target = ehr.getEntity();

        boolean usingShield = player.isUsingItem()
                && (player.getUseItem().is(Items.SHIELD) || player.getOffhandItem().is(Items.SHIELD));
        boolean usingFood = player.isUsingItem() && FoodUtil.isFood(player.getUseItem());

        if (usingFood) {
            if (!canAttackWhileEating()) {
                return;
            }

            if (target instanceof net.minecraft.world.entity.LivingEntity living) {
                AttackUtil.attackCurrentItem(mc, living, false);
                didAttackThisHold = true;
            }
            return;
        }

        if (!usingShield || !canAttackWhileShield()) {
            return;
        }

        boolean restoreUseKey = mc.options.keyUse.isDown();

        player.releaseUsingItem();
        mc.options.keyUse.setDown(false);

        performAttack(player, target);

        if (restoreUseKey) {
            event.addPostAction(() -> mc.options.keyUse.setDown(true));
        }
    }

    private void performAttack(LocalPlayer player, Entity target) {
        mc.gameMode.attack(player, target);
        AttackUtil.swingMainHand(player);
        didAttackThisHold = true;
    }
}
