/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.inventory;

import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.BetterMinecraft;
import combatant.client.runtime.RuntimeGate;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BeaconScreen;
import net.minecraft.client.gui.screens.inventory.BlastFurnaceScreen;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CrafterScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.GrindstoneScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.LoomScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.gui.screens.inventory.NautilusInventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.gui.screens.inventory.SmithingScreen;
import net.minecraft.client.gui.screens.inventory.SmokerScreen;
import net.minecraft.client.gui.screens.inventory.StonecutterScreen;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Set;

public final class VanillaContainerSlide {
    private static final Set<Class<?>> SCREENS = Set.of(
            InventoryScreen.class, CreativeModeInventoryScreen.class, CraftingScreen.class,
            ContainerScreen.class, ShulkerBoxScreen.class, DispenserScreen.class, HopperScreen.class,
            FurnaceScreen.class, BlastFurnaceScreen.class, SmokerScreen.class, BrewingStandScreen.class,
            CrafterScreen.class, AnvilScreen.class, SmithingScreen.class, GrindstoneScreen.class,
            CartographyTableScreen.class, EnchantmentScreen.class, LoomScreen.class,
            StonecutterScreen.class, BeaconScreen.class, MerchantScreen.class,
            HorseInventoryScreen.class, NautilusInventoryScreen.class);

    private VanillaContainerSlide() {}

    public static boolean canAnimate(Screen screen) {
        if (!RuntimeGate.canRunClientLogic() || !SCREENS.contains(screen.getClass())) return false;
        BetterMinecraft module = Modules.get(BetterMinecraft.class);
        return module != null && module.isInventoryAnimationEnabled();
    }

    public static MouseButtonEvent localEvent(Screen screen, MouseButtonEvent event) {
        int offset = VanillaContainerMotion.displayedOffset(screen);
        return offset == 0 ? event : new MouseButtonEvent(event.x(), event.y() - offset, event.buttonInfo());
    }
}
