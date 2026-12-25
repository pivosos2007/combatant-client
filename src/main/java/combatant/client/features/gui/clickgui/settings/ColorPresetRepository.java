/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.settings;

import java.util.List;
// TODO: Expose existing preset data to shared color picker components through an explicit model/service contract; do not add a second preset store.
public final class ColorPresetRepository {
    private ColorPresetRepository() { }
    public static List<Integer> load() { return List.copyOf(ColorPresetStore.presets()); }
    public static void save(int argb) { ColorPresetStore.add(argb); }
    public static boolean delete(int argb) { return ColorPresetStore.removeExact(argb); }
}
