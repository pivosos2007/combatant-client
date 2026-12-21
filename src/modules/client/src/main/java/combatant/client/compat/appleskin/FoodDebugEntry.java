/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class FoodDebugEntry implements DebugScreenEntry {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("combatant", "food_stats");
    public static final Identifier SECTION_ID = Identifier.fromNamespaceAndPath("combatant", "food_debug");
    private static final DecimalFormat SATURATION_FORMAT =
            new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
    private static final DecimalFormat EXHAUSTION_VALUE_FORMAT =
            new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.ROOT));
    private static final DecimalFormat EXHAUSTION_MAX_FORMAT =
            new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

    public static String formatLine(int foodLevel, float saturation, float exhaustion) {
        return "hunger: " + foodLevel
                + ", sat: " + SATURATION_FORMAT.format(saturation)
                + ", exh: " + EXHAUSTION_VALUE_FORMAT.format(exhaustion)
                + "/" + EXHAUSTION_MAX_FORMAT.format(FoodHelper.MAX_EXHAUSTION);
    }

    @Override
    public void display(DebugScreenDisplayer lines, @Nullable Level world,
                        @Nullable LevelChunk clientChunk, @Nullable LevelChunk chunk) {
        if (world == null || !AppleSkinIntegration.showDebugInfo()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        FoodData stats = mc.player.getFoodData();
        if (stats == null) return;
        float exhaustion = FoodExhaustion.get(mc.player);
        lines.addToGroup(SECTION_ID, formatLine(stats.getFoodLevel(), stats.getSaturationLevel(), exhaustion));
    }
}
