/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.lootview;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.world.item.Item;

import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class LootViewCapture {
    private static final int MAX_SPRITES = 64;
    private static final int MAX_QUADS_PER_LAYER = 4096;
    private static final int MAX_LAYERS = 64;
    private static final ThreadLocal<Context> CONTEXT = ThreadLocal.withInitial(Context::new);

    private LootViewCapture() {}

    public static Session begin() {
        Context context = CONTEXT.get();
        Session session = context.idle;
        context.idle = null;
        if (session == null) session = new Session(context);
        session.previous = context.active;
        context.active = session;
        return session;
    }

    public static void collect(ItemQuads quads) {
        Session session = CONTEXT.get().active;
        if (session == null || session.failure != null || session.sprites.size() >= MAX_SPRITES) return;
        try {
            List<BakedQuad> all = quads.all();
            if (session.visited.size() >= MAX_LAYERS || session.visited.put(all, Boolean.TRUE) != null) return;
            int limit = Math.min(all.size(), MAX_QUADS_PER_LAYER);
            for (int i = 0; i < limit; i++) {
                BakedQuad quad = all.get(i);
                if (quad == null) continue;
                TextureAtlasSprite sprite = quad.materialInfo().sprite();
                if (sprite != null) session.sprites.add(sprite);
                if (session.sprites.size() >= MAX_SPRITES) break;
            }
        } catch (RuntimeException failure) {
            session.failure = failure;
        }
    }

    public record Source(int id, UUID uuid, Item item) {}

    private static final class Context {
        private Session active;
        private Session idle;
    }

    public static final class Session implements AutoCloseable {
        private final Context context;
        private Session previous;
        private final Set<TextureAtlasSprite> sprites = Collections.newSetFromMap(new IdentityHashMap<>());
        private final IdentityHashMap<List<BakedQuad>, Boolean> visited = new IdentityHashMap<>();
        private RuntimeException failure;

        private Session(Context context) {
            this.context = context;
        }

        @Override
        public void close() {
            context.active = previous;
            previous = null;
            sprites.clear();
            visited.clear();
            failure = null;
            if (context.idle == null) context.idle = this;
        }

        public RuntimeException failure() {
            return failure;
        }

        public Set<TextureAtlasSprite> sprites() {
            return sprites;
        }
    }
}
