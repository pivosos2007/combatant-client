package combatant.client.runtime;

import net.minecraft.util.Mth;

public final class PacingMath {
    private PacingMath() {}

    public static int immediatePacingTarget(int refreshRate) {
        int base = refreshRate > 0 ? refreshRate : 120;
        return Mth.clamp(base * 2, 120, 360);
    }
}
