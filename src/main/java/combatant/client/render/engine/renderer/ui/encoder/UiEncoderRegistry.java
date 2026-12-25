/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder;

import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class UiEncoderRegistry {
    private record Key(Class<?> geometry, Class<?> material) {}
    private final Map<Key, UiPrimitiveEncoder<?, ?>> encoders = new HashMap<>();

    public <G extends UiShape, M> void register(Class<G> geometry, Class<M> material,
                                               UiPrimitiveEncoder<G, M> encoder) {
        Key key = new Key(Objects.requireNonNull(geometry), Objects.requireNonNull(material));
        if (encoders.putIfAbsent(key, Objects.requireNonNull(encoder)) != null) {
            throw new IllegalArgumentException("Duplicate UI encoder binding: " + key);
        }
    }

    @SuppressWarnings("unchecked")
    public <G extends UiShape, M> UiGeometryComponent<G, M> component(Class<G> geometry, Class<M> material) {
        UiPrimitiveEncoder<G, M> encoder = (UiPrimitiveEncoder<G, M>) encoders.get(new Key(geometry, material));
        if (encoder == null) throw new IllegalArgumentException("Unsupported UI geometry/material: "
                + geometry.getName() + "/" + material.getName());
        return new UiGeometryComponent<>(encoder);
    }
}
