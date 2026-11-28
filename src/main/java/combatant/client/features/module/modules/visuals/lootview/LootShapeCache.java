/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.lootview;

import com.mojang.blaze3d.platform.NativeImage;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.lang.reflect.Field;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class LootShapeCache {
    private static final int MAX_CACHE = 512;
    private static final int ALPHA_THRESHOLD = 96;
    private static final int[] DENSITIES = {7, 11, 15};
    private static final Field IMAGE_FIELD = resolveImageField();
    private final Map<TextureAtlasSprite, BitSet> spriteMasks = lru();
    private final Map<BitSet, Shapes> shapes = lru();

    public Shapes get(Set<TextureAtlasSprite> sprites) {
        BitSet mask = new BitSet(LootSilhouette.CELLS);
        for (TextureAtlasSprite sprite : sprites) {
            mask.or(spriteMasks.computeIfAbsent(sprite, LootShapeCache::sample));
        }
        return shapes.computeIfAbsent(mask, Shapes::new);
    }

    public void clear() {
        spriteMasks.clear();
        shapes.clear();
    }

    private static <K, V> Map<K, V> lru() {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > MAX_CACHE;
            }
        };
    }

    private static Field resolveImageField() {
        try {
            Field field = SpriteContents.class.getDeclaredField("originalImage");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            DebugLog.warn("[LootView] Sprite CPU image is unavailable; silhouettes are disabled.");
            return null;
        }
    }

    private static BitSet sample(TextureAtlasSprite sprite) {
        BitSet mask = new BitSet(LootSilhouette.CELLS);
        if (IMAGE_FIELD == null) return mask;
        try {
            SpriteContents contents = sprite.contents();
            NativeImage image = (NativeImage) IMAGE_FIELD.get(contents);
            if (image == null) return mask;
            int w = Math.min(contents.width(), image.getWidth());
            int h = Math.min(contents.height(), image.getHeight());
            if (w <= 0 || h <= 0) return mask;
            int grid = LootSilhouette.GRID;
            for (int y = 0; y < grid; y++) {
                for (int x = 0; x < grid; x++) {
                    int pixel = image.getPixel(x * w / grid, y * h / grid);
                    if ((pixel >>> 24) >= ALPHA_THRESHOLD) mask.set(y * grid + x);
                }
            }
        } catch (IllegalAccessException | RuntimeException failure) {
            mask.clear();
        }
        return mask;
    }

    public static final class Shapes {
        private final BitSet mask;
        private final LootSilhouette[] densities = new LootSilhouette[DENSITIES.length];

        private Shapes(BitSet mask) {
            this.mask = mask;
        }

        public LootSilhouette at(int density) {
            LootSilhouette result = densities[density];
            if (result == null) densities[density] = result = LootSilhouette.fromMask(mask, DENSITIES[density]);
            return result;
        }
    }
}
