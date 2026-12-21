package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.projectile.PearlTrajectoryPredictor;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;

@ModuleInfo(id = "autopearl", displayName = "AutoPearl", category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.ATTACK, description = "module.autopearl.description")
public final class AutoPearl extends Module {
    @SettingId("health") private final NumberValue<Float> health = new NumberValue<>("autoPearlHealth", 8.0f, 6.0f, 20.0f);
    private boolean escaped;

    @Override
    public void onDisable() {
        escaped = false;
    }

    @EventHandler
    private void onRotation(RotationUpdateEvent event) {
        if (!isEnabled() || event.getType() != RotationUpdateEvent.Type.PRE) return;
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || !player.isAlive() || player.getHealth() > health.get()) {
            escaped = false;
            return;
        }
        // A pearl deals five points of damage on landing. Never count on armor to survive it.
        if (escaped || player.getHealth() <= 5.0f || mc.level == null || mc.gameMode == null
                || player.isSpectator() || player.isUsingItem() || ClientScreen.current() != null
                || player.getCooldowns().isOnCooldown(Items.ENDER_PEARL.getDefaultInstance())
                || RotationManager.INSTANCE.getActiveRotationTarget() != null || PearlCatch.hasOwnPearl(mc)) return;

        var inventory = InventorySwap.INSTANCE;
        boolean offhand = player.getOffhandItem().is(Items.ENDER_PEARL);
        int slot = offhand ? -1 : inventory.findHotbar(stack -> stack.is(Items.ENDER_PEARL)).slot();
        if (!offhand && slot < 0) return;
        var hit = PearlTrajectoryPredictor.nominal(player, player.getYRot(), player.getXRot(), 100).impact();
        if (!PearlLanding.escape(hit, player.position()) || !mc.level.isEmptyBlock(hit.block().above())
                || !mc.level.isEmptyBlock(hit.block().above(2))) return;

        if (offhand) {
            inventory.withHeldItem(InteractionHand.OFF_HAND, () -> use(InteractionHand.OFF_HAND));
        } else {
            inventory.withOneShotHotbar(this, slot, InventoryActionKind.USE_ITEM, false, true,
                    () -> use(InteractionHand.MAIN_HAND));
        }
    }

    private void use(InteractionHand hand) {
        if (InventorySwap.INSTANCE.useItem(hand).consumesAction()) {
            escaped = true;
            InventorySwap.INSTANCE.swingHand(hand);
        }
    }
}
