/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.mixins;

import com.llamalad7.mixinextras.sugar.Local;
import combatant.client.events.Events;
import combatant.client.events.impl.BlockPlacedEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    // Only the success return retains the position resolved by updatePlacementContext.
    @Inject(method = "place", at = @At("TAIL"))
    private void combatant$placed(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir,
                                  @Local BlockPos pos, @Local Level level, @Local Player player) {
        if (!(player instanceof LocalPlayer) || !Events.BUS.hasListeners(BlockPlacedEvent.class)) return;
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player && level == mc.level && cir.getReturnValue().consumesAction()) {
            Events.BUS.post(new BlockPlacedEvent(pos));
        }
    }
}
