/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiSvgEncoder;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.nio.file.Path;
import java.util.Objects;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public record UiSvgComponent(Source source, double x, double y, double width, double height,
                             SvgRenderOptions options, double opacity,
                             RenderWarp transform, @Nullable UiShape clip) implements UiRenderComponent {
    public sealed interface Source permits Name, Resource, File {}
    public record Name(String name) implements Source {}
    public record Resource(Identifier id) implements Source {}
    public record File(Path path) implements Source {}

    public UiSvgComponent {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }

    public static UiSvgComponent of(String name, double x, double y, double width, double height) {
        return of(name, x, y, width, height, SvgRenderOptions.DEFAULT);
    }

    public static UiSvgComponent of(String name, double x, double y, double width, double height, SvgRenderOptions options) {
        return new UiSvgComponent(new Name(name), x, y, width, height,
                options != null ? options : SvgRenderOptions.DEFAULT, 1, RenderWarp.IDENTITY, null);
    }

    public static UiSvgComponent of(Identifier id, double x, double y, double width, double height) {
        return of(id, x, y, width, height, SvgRenderOptions.DEFAULT);
    }

    public static UiSvgComponent of(Identifier id, double x, double y, double width, double height, SvgRenderOptions options) {
        return new UiSvgComponent(new Resource(id), x, y, width, height,
                options != null ? options : SvgRenderOptions.DEFAULT, 1, RenderWarp.IDENTITY, null);
    }

    public static UiSvgComponent of(Path path, double x, double y, double width, double height) {
        return of(path, x, y, width, height, SvgRenderOptions.DEFAULT);
    }

    public static UiSvgComponent of(Path path, double x, double y, double width, double height, SvgRenderOptions options) {
        return new UiSvgComponent(new File(path), x, y, width, height,
                options != null ? options : SvgRenderOptions.DEFAULT, 1, RenderWarp.IDENTITY, null);
    }

    public UiSvgComponent opacity(double value) {
        return new UiSvgComponent(source, x, y, width, height, options, value, transform, clip);
    }

    public UiSvgComponent transform(RenderWarp value) {
        return new UiSvgComponent(source, x, y, width, height, options, opacity, value, clip);
    }

    public UiSvgComponent clip(UiShape value) {
        return new UiSvgComponent(source, x, y, width, height, options, opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiSvgEncoder.encode(context, this);
    }
}
