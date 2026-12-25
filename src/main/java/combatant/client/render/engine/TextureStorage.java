/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine;

import combatant.client.util.resources.asset.AssetAutoLoader;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.TextureCatalog;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

@TextureCatalog
public enum TextureStorage {
    ;
    public static final Identifier BLACK_HOLE_TRANSFER =
            Identifier.fromNamespaceAndPath("combatant", "textures/environment/black_hole_transfer.png");
    public static final Identifier BLOOM =
            Identifier.fromNamespaceAndPath("combatant", "textures/bloom.png");
    public static final Identifier FIRE_FLY =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/firefly.png");
    public static final Identifier DEFAULT_CIRCLE =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/default_circle.png");
    public static final Identifier JUMP_CIRCLE =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/jump_circle.png");
    public static final Identifier BUBBLE =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/bubble.png");
    public static final Identifier FUNNEL_EYE =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/funnel/funnel_eye.png");
    public static final Identifier FUNNEL_DISTORTION =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/funnel/distortion.png");
    public static final Identifier AMBIENT_PARTICLE_ATLAS =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/ambient_atlas.png");
    public static final Identifier PARTICLE_STARS =
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/star.png");
    public static final Identifier[] RANDOM_PARTICLES = new Identifier[]{
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p1.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p2.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p3.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p4.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p5.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p7.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p8.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p9.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p10.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p11.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/p12.png")
    };
    /** TargetESP capture-mark variants. Keep these static for asset preloading and batching. */
    public static final Identifier[] CAPTURE_MARKS = new Identifier[]{
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/capture/capture1.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/capture/capture2.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/capture/capture3.png"),
            Identifier.fromNamespaceAndPath("combatant", "textures/particles/capture/capture4.png")
    };

    @AssetLoad(order = 200)
    public static void preload() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        TextureManager tm = mc.getTextureManager();
        int loaded = AssetAutoLoader.preloadTextures(tm);
        DebugLog.renderThread("[Combatant][Assets] preloaded %d textures", loaded);
    }
}
