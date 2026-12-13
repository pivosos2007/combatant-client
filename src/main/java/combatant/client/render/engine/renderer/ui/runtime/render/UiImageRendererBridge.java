/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.renderer.ui.primitive.UiRoundedTextureComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.svg.SvgRegistry;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.helpers.GuiSpriteBatch;
import combatant.client.render.helpers.PlayerHeadRenderer;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Predicate;

public final class UiImageRendererBridge {
    private static Identifier identifier(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Identifier.parse(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    public void render(UiNode node, UiAssetRef asset, UiBounds rawBounds, UiRenderContext context) {
        render(node, asset, rawBounds, context, null);
    }

    void render(UiNode node, UiAssetRef asset, UiBounds rawBounds, UiRenderContext context,
                UiAssetTextureAccess access) {
        if (node == null || asset == null || !asset.isReady() || rawBounds == null
                || context == null || context.commands() == null) return;
        UiBounds logicalBounds = new UiBounds(
                node.props().number("renderX", rawBounds.x()),
                node.props().number("renderY", rawBounds.y()),
                Math.max(0.0f, node.props().number("renderWidth", rawBounds.width())),
                Math.max(0.0f, node.props().number("renderHeight", rawBounds.height()))
        );
        UiBounds bounds = context.renderBounds(logicalBounds);
        UiStyle style = node.style();
        String explicitTint = node.props().string("tint", "");
        int rawTint = UiReactiveVisual.color(
                node, "tint", style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
        int tint = UiColor.multiplyAlpha(rawTint, context.alpha());
        boolean reactiveTint = node.props().get("tintReactive") instanceof java.util.Map<?, ?>;
        boolean gradientEnabled = node.props().bool("gradientEnabled", false);
        int gradientStart = UiColor.multiplyAlpha(
                UiColor.parse(node.props().string("gradientStartColor", ""), rawTint),
                context.alpha());
        int gradientEnd = UiColor.multiplyAlpha(
                UiColor.parse(node.props().string("gradientEndColor", ""), rawTint),
                context.alpha());
        float gradientAngle = node.props().number("gradientAngle", 90.0f);
        if (!gradientEnabled && (tint >>> 24) == 0) return;
        if (gradientEnabled && ((gradientStart | gradientEnd) >>> 24) == 0) return;
        if (requiresLease(asset)) {
            renderVersioned(node, asset, bounds, context, access, tint, gradientEnabled,
                    gradientStart, gradientEnd, gradientAngle);
            return;
        }
        if (asset.kind() == UiAssetKind.SVG) {
            Identifier svgId = SvgRegistry.resolve(asset.getId());
            if (svgId == null) return;
            SvgRenderOptions options = gradientEnabled
                    ? SvgRenderOptions.linearGradient(gradientStart, gradientEnd, gradientAngle)
                    : ((explicitTint == null || explicitTint.isBlank()) && !reactiveTint
                    ? SvgRenderOptions.DEFAULT
                    : SvgRenderOptions.overrideColor(tint));
            context.commands().submit(UiSvgComponent.of(svgId, bounds.x(), bounds.y(), bounds.width(), bounds.height(), options));
            return;
        }

        Identifier id = identifier(asset.getId());
        if (id == null) return;

        if (asset.kind() == UiAssetKind.GUI_SPRITE) {
            GuiSpriteBatch.draw(id, bounds.x(), bounds.y(), bounds.width(), bounds.height(), tint);
            return;
        }
        if (asset.kind() == UiAssetKind.PLAYER_HEAD) {
            PlayerHeadRenderer.drawRounded(
                    context.drawContext(),
                    bounds.x(),
                    bounds.y(),
                    Math.min(bounds.width(), bounds.height()),
                    context.renderLength(style.radius()),
                    id,
                    new RenderColor(tint),
                    node.props().bool("secondLayer", true),
                    null,
                    0.0f,
                    false
            );
            return;
        }
        boolean mask = node.props().bool("mask", false) || node.props().bool("alphaMask", false);
        if (mask) {
            if (gradientEnabled) {
                context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRectGradient(
                        bounds.x(),
                        bounds.y(),
                        bounds.width(),
                        bounds.height(),
                        context.renderLength(style.radius()),
                        0.0f,
                        gradientStart,
                        gradientEnd,
                        gradientAngle,
                        id
                ));
            } else {
                context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRect(
                        bounds.x(),
                        bounds.y(),
                        bounds.width(),
                        bounds.height(),
                        context.renderLength(style.radius()),
                        tint,
                        id
                ));
            }
            return;
        }
        if ("linear".equalsIgnoreCase(node.props().string("filterMode", ""))) {
            var mc = Minecraft.getInstance();
            if (mc != null) {
                var texture = mc.getTextureManager().getTexture(id);
                if (texture != null && texture.getTextureView() != null) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexRect(
                            bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                            context.renderLength(style.radius()), 0.0f,
                            0.0, 0.0, 1.0, 1.0, tint,
                            texture.getTextureView(),
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)));
                    return;
                }
            }
        }
        context.commands().submit(UiRoundedTextureComponent.roundedTexRect(
                bounds.x(),
                bounds.y(),
                bounds.width(),
                bounds.height(),
                context.renderLength(style.radius()),
                tint,
                id
        ));
    }

    static boolean requiresLease(UiAssetRef reference) {
        return reference.generation() != 0L || reference.revision() != 0L;
    }

    private static void renderVersioned(UiNode node, UiAssetRef asset, UiBounds bounds,
                                        UiRenderContext context, UiAssetTextureAccess access,
                                        int tint, boolean gradient, int start, int end, float angle) {
        if (!Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || bounds.width() <= 0f || bounds.height() <= 0f) return;
        if (access == null) {
            DebugLog.warnOnce("ui.asset.lease.missing", "[UI] Versioned asset draw requires document texture access");
            return;
        }
        if ((asset.kind() != UiAssetKind.TEXTURE && asset.kind() != UiAssetKind.MEDIA_ARTWORK)
                || asset.colorEncoding() != UiAssetRef.ColorEncoding.UNSPECIFIED) {
            DebugLog.warnOnce("ui.asset.lease.kind-encoding", "[UI] Versioned asset kind or explicit color encoding is unsupported");
            return;
        }
        if (!RenderSystem.isOnRenderThread() || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING) {
            DebugLog.warnOnce("ui.asset.lease.phase", "[UI] Versioned asset draw requires render-thread frame recording");
            return;
        }
        UiAssetRef.Sampling sampling = effectiveSampling(asset.sampling(), node.props().string("filterMode", ""));
        if (sampling == null) {
            DebugLog.warnOnce("ui.asset.lease.sampling", "[UI] Versioned asset sampling conflicts with its draw request");
            return;
        }
        var resources = CombatantRenderSystem.resources();
        long frameId = resources.frameId();
        boolean auto = context.commands().beginAutoBatch();
        try {
            var lease = access.acquire(node.props(), asset, resources);
            if (lease == null) return;
            boolean submitted = submitAcquired(asset, lease, acquired -> {
                var view = acquired.view();
                var mc = Minecraft.getInstance();
                var target = mc != null && mc.gameRenderer != null ? mc.gameRenderer.mainRenderTarget() : null;
                return acquired.resources() == resources && resources.frameId() == frameId
                        && CombatantRenderSystem.lifecycle() == FrameLifecycle.RECORDING
                        && CombatantRenderSystem.resources() == resources
                        && target != null && RhiColorReplay.canSample(target.getColorTextureView(), view)
                        && view.getWidth(0) > 0 && view.getHeight(0) > 0
                        && view.texture().getFormat() == GpuFormat.RGBA8_UNORM
                        && (!(view.texture() instanceof IMsaaTexture msaa) || msaa.combatant$getSamples() == 1)
                        && (sampling != UiAssetRef.Sampling.DEFAULT || acquired.sampler() != null);
            }, acquired -> context.commands().batches().retainSubmissionBorrow(resources, acquired), acquired -> {
                // The ordered recording owns the pin before encoding can flush the draw.
                GpuSampler sampler = switch (sampling) {
                    case DEFAULT -> acquired.sampler();
                    case NEAREST -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                    case LINEAR -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                };
                var view = acquired.view();
                float radius = context.renderLength(node.style().radius());
                boolean mask = node.props().bool("mask", false) || node.props().bool("alphaMask", false);
                if (mask && gradient) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRectGradient(
                            bounds.x(), bounds.y(), bounds.width(), bounds.height(), radius, 0f,
                            0, 0, 1, 1, start, end, angle, view, sampler));
                } else if (mask) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRect(
                            bounds.x(), bounds.y(), bounds.width(), bounds.height(), radius, 0f,
                            0, 0, 1, 1, tint, view, sampler));
                } else {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexRect(
                            bounds.x(), bounds.y(), bounds.width(), bounds.height(), radius, 0f,
                            0, 0, 1, 1, tint, view, sampler));
                }
            });
            if (!submitted) DebugLog.warnOnce("ui.asset.lease.rejected",
                    "[UI] Versioned asset draw rejected: stale reference, owner, backend or incompatible texture");
        } finally {
            context.commands().endAutoBatch(auto);
        }
    }

    static UiAssetRef.Sampling effectiveSampling(UiAssetRef.Sampling declared, String requested) {
        if (requested == null || requested.isBlank() || "default".equalsIgnoreCase(requested)) return declared;
        UiAssetRef.Sampling explicit;
        if ("linear".equalsIgnoreCase(requested)) explicit = UiAssetRef.Sampling.LINEAR;
        else if ("nearest".equalsIgnoreCase(requested)) explicit = UiAssetRef.Sampling.NEAREST;
        else return null;
        return declared == UiAssetRef.Sampling.DEFAULT || declared == explicit ? explicit : null;
    }

    /** Validates acquired metadata before recording and transfers the pin before any possible submit. */
    static boolean submitAcquired(UiAssetRef expected, UiAssetTextureAccess.Lease lease,
                                  Predicate<UiAssetTextureAccess.Lease> compatible,
                                  Consumer<UiAssetTextureAccess.Lease> retain,
                                  Consumer<UiAssetTextureAccess.Lease> record) {
        if (lease == null) return false;
        boolean transferred = false;
        Throwable failure = null;
        try {
            if (!expected.isReady() || !requiresLease(expected) || !expected.equals(lease.reference())
                    || !compatible.test(lease) || !lease.isCurrent()) return false;
            retain.accept(lease);
            transferred = true;
            record.accept(lease);
            return true;
        } catch (RuntimeException | Error error) {
            failure = error;
            throw error;
        } finally {
            if (!transferred) {
                try { lease.close(); }
                catch (RuntimeException | Error closeFailure) {
                    if (failure == null) throw closeFailure;
                    if (failure != closeFailure) failure.addSuppressed(closeFailure);
                }
            }
        }
    }
}
