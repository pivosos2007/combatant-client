/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

/** Base color is authored sRGB; remaining parameters are dimensionless. */
public record LogoMaterial(int rgb, float metallic, float roughness, float anisotropy, float reflection, float clearcoat, float bevelLight) {
    public static final LogoMaterial C = new LogoMaterial(0x646A74, .94f, .32f, .65f, 1.15f, .15f, .65f);
    public static final LogoMaterial B = new LogoMaterial(0xC2C8D1, .88f, .23f, .35f, 1.2f, .3f, .9f);
    public static final LogoMaterial RED = new LogoMaterial(0x87050B, .32f, .26f, .08f, .9f, .8f, .6f);

    public LogoMaterial {
        metallic=unit(metallic); roughness=Math.max(.08f,unit(roughness)); anisotropy=unit(anisotropy);
        reflection=Float.isFinite(reflection)?Math.max(0,Math.min(3,reflection)):1;
        clearcoat=unit(clearcoat); bevelLight=unit(bevelLight);
    }
    private static float unit(float v) { return Float.isFinite(v)?Math.max(0,Math.min(1,v)):0; }
}
