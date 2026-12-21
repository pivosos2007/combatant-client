/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.combat.autoclicker.ClickGate;
import combatant.client.features.relations.CategoryRules;
import combatant.client.features.relations.CategoryType;
import combatant.client.util.click.ClickScheduler;
import combatant.client.util.combat.AttackUtil;
import combatant.client.util.screen.ClientScreen;

/**
 * Left-click macro for servers where holding the button should keep hitting (1.8-style PvP, or
 * ViaFabricPlus into an older version). It never clicks while you look at a block, so mining stays
 * vanilla, and by default it waits for the attack cooldown so it is also usable on current servers.
 */
@ModuleInfo(
        id = "autoclicker",
        displayName = "AutoClicker",
        aliases = {"Clicker", "HoldClick"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.LEGIT,
        description = "module.autoclicker.description")
public final class AutoClicker extends Module {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("min_cps") private final NumberValue<Integer> minCps = new NumberValue<Integer>("autoClickerMinCps", 8, 1, 20);
    @SettingId("max_cps") private final NumberValue<Integer> maxCps = new NumberValue<Integer>("autoClickerMaxCps", 12, 1, 20);
    @SettingId("hold_to_click") private final BooleanValue holdToClick = new BooleanValue("autoClickerHoldToClick", true);
    @CommonSetting("combat.respect_cooldown") @SettingId("respect_cooldown") private final BooleanValue respectCooldown = new BooleanValue("autoClickerRespectCooldown", true);
    @SettingId("entities_only") private final BooleanValue entitiesOnly = new BooleanValue("autoClickerEntitiesOnly", false);
    @SettingId("weapon_only") private final BooleanValue weaponOnly = new BooleanValue("autoClickerWeaponOnly", false);
    @SettingId("ignore_friends") private final BooleanValue ignoreFriends = new BooleanValue("autoClickerIgnoreFriends", true);

    // Ordered at initialization to prevent constructing the scheduler with min > max.
    private final ClickScheduler clicker =
            new ClickScheduler(Math.min(minCps.get(), maxCps.get()), Math.max(minCps.get(), maxCps.get()));

    @Override
    public void onEnable() {
        clicker.reset();
    }

    /**
     * Clicks from the pre-tick hook. {@code onTick} runs after the player's movement packet, which put every
     * attack behind the flying packet of its tick; a vanilla client sends its click first, and Grim's Post check
     * flags the other order.
     */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        if (ClientScreen.current() != null || player.isUsingItem() || player.isSpectator()) return;

        // Effective values are kept ordered (min <= max) without modifying saved user settings.
        clicker.setCps(Math.min(minCps.get(), maxCps.get()), Math.max(minCps.get(), maxCps.get()));

        clicker.tick();
        if (!clicker.shouldClick()) return;

        HitResult hit = mc.hitResult;
        Entity entity = hit instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        boolean attackable = entity instanceof LivingEntity;

        ClickGate.Verdict verdict = ClickGate.decide(
                holdToClick.get(),
                mc.options.keyAttack.isDown(),
                hit != null && hit.getType() == HitResult.Type.BLOCK,
                attackable,
                attackable && ignoreFriends.get() && isFriend(entity),
                entitiesOnly.get(),
                weaponOnly.get(),
                isWeapon(player.getMainHandItem()),
                respectCooldown.get(),
                player.getAttackStrengthScale(0.5f));

        switch (verdict) {
            case ATTACK -> AttackUtil.attack(mc, (LivingEntity) entity);
            case SWING -> {
                AttackUtil.swingMainHand(player);
                player.resetAttackStrengthTicker();
            }
            case SKIP -> {
            }
        }
    }

    private static boolean isFriend(Entity entity) {
        if (!(entity instanceof Player other)) return false;
        CategoryType type = CategoryRules.determine(other.getGameProfile().name());
        return type == CategoryType.FRIEND || type == CategoryType.BEDWARS_SELF;
    }

    private static boolean isWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS)
                || stack.is(Items.MACE) || stack.is(Items.TRIDENT);
    }
}
