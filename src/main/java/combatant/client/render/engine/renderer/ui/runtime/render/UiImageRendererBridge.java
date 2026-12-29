/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.renderer.ui.primitive.UiRoundedTextureComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.svg.SvgRegistry;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiShapeProjection;
import combatant.client.render.engine.ui.material.UiTexturePlacement;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.GuiSpriteBatch;
import combatant.client.render.helpers.PlayerHeadRenderer;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class UiImageRendererBridge {
    private final UiAssetRegistry registry;

    /** The registry is the document's metadata authority, not a value supplied by an acquisition. */
    public UiImageRendererBridge(UiAssetRegistry registry) {
        this.registry = registry;
    }

    boolean matchesRegistry(UiAssetTextureAccess access) {
        return registry != null && access != null && access.registry() == registry;
    }

    private static boolean currentRecording(RenderResourceManager resources, long frameId) {
        return RenderSystem.isOnRenderThread()
                && CombatantRenderSystem.lifecycle() == FrameLifecycle.RECORDING
                && CombatantRenderSystem.resources() == resources && resources.frameId() == frameId;
    }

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
        if (node == null || asset == null || !asset.isReady()) return;
        if ((node.props().features() & UiPropBits.IMAGE_PLACEMENT) != 0L) {
            Object placement = node.props().get("texturePlacement");
            Object coverage = node.props().get("textureCoverage");
            if (placement != null || coverage != null) {
                UiTexturePlacement admitted;
                try {
                    admitted = retainedPlacement(asset, placement, coverage);
                } catch (IllegalArgumentException rejected) {
                    DebugLog.warnOnce("ui.asset.retained-geometry.invalid", "[UI] " + rejected.getMessage());
                    return;
                }
                if (coverage instanceof UiShape shape) {
                    render(node, asset, rawBounds, context, access, admitted, shape, true);
                    return;
                }
                if (admitted != null) {
                    renderPlaced(node, asset, rawBounds, context, access, admitted);
                    return;
                }
            }
        }
        render(node, asset, rawBounds, context, access, null, null, false);
    }

    /** Native retained properties: placement is resolved against the acquired view; coverage
     * uses logical units relative to the image reference box, before fit or crop. A detached map is not geometry. */
    static UiTexturePlacement retainedPlacement(UiAssetRef asset, Object placement, Object coverage) {
        if (placement == null && coverage == null) return null;
        if (placement != null && !(placement instanceof UiTexturePlacement))
            throw new IllegalArgumentException("texturePlacement requires a native UiTexturePlacement");
        if (coverage != null && !(coverage instanceof UiShape))
            throw new IllegalArgumentException("textureCoverage requires a native local UiShape");
        if (asset == null || !asset.isReady() || !requiresLease(asset)
                || (asset.kind() != UiAssetKind.TEXTURE && asset.kind() != UiAssetKind.MEDIA_ARTWORK)
                || asset.colorEncoding() != UiAssetRef.ColorEncoding.UNSPECIFIED)
            throw new IllegalArgumentException("Typed image geometry requires a ready versioned sampled-color asset");
        return placement instanceof UiTexturePlacement typed ? typed : UiTexturePlacement.DEFAULT;
    }

    /**
     * Native placement ingress for an owner-resolved versioned image. The original node request
     * remains the authority for acquisition; placement never authorizes a different texture.
     * The image radius and mask tint use the fitted content rectangle, not an outer shape clip.
     * Typed sampling supersedes the legacy filterMode prop, subject to the provider policy.
     */
    void renderPlaced(UiNode node, UiAssetRef asset, UiBounds rawBounds, UiRenderContext context,
                             UiAssetTextureAccess access, UiTexturePlacement placement) {
        render(node, asset, rawBounds, context, access, Objects.requireNonNull(placement, "placement"), null, false);
    }

    /**
     * Draws the owner-resolved image as paint with independent closed geometry in the coordinate
     * space accepted by ClipFunction. The reference box still follows the node's image placement;
     * clipping never changes its aspect, UVs or gradient tint domain. Unsupported clips reject.
     */
    void renderCovered(UiNode node, UiAssetRef asset, UiBounds rawBounds, UiRenderContext context,
                       UiAssetTextureAccess access, UiTexturePlacement placement, UiShape coverage) {
        render(node, asset, rawBounds, context, access, Objects.requireNonNull(placement, "placement"),
                Objects.requireNonNull(coverage, "coverage"), false);
    }

    private void render(UiNode node, UiAssetRef asset, UiBounds rawBounds, UiRenderContext context,
                        UiAssetTextureAccess access, UiTexturePlacement placement, UiShape coverage,
                        boolean localCoverage) {
        if (node == null || asset == null || !asset.isReady() || rawBounds == null
                || context == null || context.commands() == null) return;
        if (placement != null && !requiresLease(asset)) {
            DebugLog.warnOnce("ui.asset.placement.unversioned", "[UI] Typed texture placement requires a versioned resident asset");
            return;
        }
        UiProps props = node.props();
        long features = props.features();
        float rawX = rawBounds.x(), rawY = rawBounds.y();
        if ((features & UiPropBits.IMAGE_POSITION) != 0L) {
            rawX = props.number("renderX", rawX);
            rawY = props.number("renderY", rawY);
        }
        float rawW = rawBounds.width(), rawH = rawBounds.height();
        if ((features & UiPropBits.RENDER_SIZE) != 0L) {
            rawW = props.number("renderWidth", rawW);
            rawH = props.number("renderHeight", rawH);
        }
        UiBounds logicalBounds = new UiBounds(rawX, rawY, Math.max(0.0f, rawW), Math.max(0.0f, rawH));
        UiBounds bounds = context.renderBounds(logicalBounds);
        if (localCoverage) {
            if (!(bounds.width() > 0f) || !(bounds.height() > 0f)
                    || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())) return;
            try {
                coverage = UiShapeProjection.closed(coverage, bounds.x(), bounds.y(), context.renderLength(1f));
            } catch (IllegalArgumentException rejected) {
                DebugLog.warnOnce("ui.asset.coverage.projection", "[UI] Image coverage rejected: " + rejected.getMessage());
                return;
            }
        }
        UiStyle style = node.style();
        int rawTint = UiReactiveVisual.color(
                node, "tint", style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
        int tint = UiColor.multiplyAlpha(rawTint, context.alpha());
        boolean reactiveTint = (features & UiPropBits.TINT_REACTIVE) != 0L
                && props.get("tintReactive") instanceof java.util.Map<?, ?>;
        boolean gradientEnabled = (features & UiPropBits.IMAGE_GRADIENT) != 0L
                && props.bool("gradientEnabled", false);
        int gradientStart = rawTint, gradientEnd = rawTint;
        float gradientAngle = 90.0f;
        if (gradientEnabled) {
            gradientStart = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientStartColor", ""), rawTint), context.alpha());
            gradientEnd = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientEndColor", ""), rawTint), context.alpha());
            gradientAngle = props.number("gradientAngle", 90.0f);
        }
        if (!gradientEnabled && (tint >>> 24) == 0) return;
        if (gradientEnabled && ((gradientStart | gradientEnd) >>> 24) == 0) return;
        if (requiresLease(asset)) {
            renderVersioned(node, asset, bounds, context, access, tint, gradientEnabled,
                    gradientStart, gradientEnd, gradientAngle, placement, coverage);
            return;
        }
        if (asset.kind() == UiAssetKind.SVG) {
            Identifier svgId = SvgRegistry.resolve(asset.getId());
            if (svgId == null) return;
            String explicitTint = props.string("tint", "");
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
                if (texture != null && texture.textureView() != null) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexRect(
                            bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                            context.renderLength(style.radius()), 0.0f,
                            0.0, 0.0, 1.0, 1.0, tint,
                            texture.textureView(),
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

    private void renderVersioned(UiNode node, UiAssetRef asset, UiBounds bounds,
                                        UiRenderContext context, UiAssetTextureAccess access,
                                        int tint, boolean gradient, int start, int end, float angle,
                                        UiTexturePlacement placement, UiShape coverage) {
        if (!Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || bounds.width() <= 0f || bounds.height() <= 0f) return;
        if (!matchesRegistry(access)) {
            DebugLog.warnOnce("ui.asset.lease.registry", "[UI] Versioned asset draw requires the resolving document registry");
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
        UiAssetRef.Sampling sampling = placement == null
                ? effectiveSampling(asset.sampling(), node.props().string("filterMode", ""))
                : placement.effectiveSampling(asset.sampling());
        if (sampling == null) {
            DebugLog.warnOnce("ui.asset.lease.sampling", "[UI] Versioned asset sampling conflicts with its draw request");
            return;
        }
        if (coverage == null) {
            recordVersioned(node, asset, bounds, context, access, tint, gradient, start, end, angle,
                    placement, sampling, false);
            return;
        }
        // Opening a clip can flush the current recording. Acquire the new borrow only after it opens.
        ClipFunction.withCapturedSnapshot(ClipFunction.currentSnapshot(), () -> {
            try {
                if (!ClipFunction.pushAnalyticRequired(coverage)) return;
                recordVersioned(node, asset, bounds, context, access, tint, gradient, start, end, angle,
                        placement, sampling, true);
                ClipFunction.pop();
            } catch (RuntimeException | Error failure) {
                discardAfterFailure(failure);
                throw failure;
            }
        });
    }

    private void recordVersioned(UiNode node, UiAssetRef asset, UiBounds bounds,
                                        UiRenderContext context, UiAssetTextureAccess access,
                                        int tint, boolean gradient, int start, int end, float angle,
                                        UiTexturePlacement placement, UiAssetRef.Sampling sampling,
                                        boolean independentCoverage) {
        // Clip transitions can flush earlier work. Recheck document authority at actual acquisition.
        if (!matchesRegistry(access) || !RenderSystem.isOnRenderThread()
                || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING) return;
        var resources = CombatantRenderSystem.resources();
        long frameId = resources.frameId();
        boolean auto = context.commands().beginAutoBatch();
        try {
            var selected = new AdmittedImage();
            var lease = access.acquire(node.props(), asset, resources);
            if (lease == null) {
                context.commands().endAutoBatch(auto);
                return;
            }
            boolean submitted = submitAcquired(asset, lease, acquired -> {
                if (!matchesRegistry(access) || !currentRecording(resources, frameId)
                        || acquired.resources() != resources) return false;
                var view = acquired.view();
                var mc = Minecraft.getInstance();
                var target = mc != null && mc.gameRenderer != null ? mc.gameRenderer.mainRenderTarget() : null;
                boolean compatible = UiAssetTextureAccess.acceptsColorView(view)
                        && target != null && RhiColorReplay.canSample(target.getColorTextureView(), view);
                if (!compatible) return false;
                var samplerSpec = acquired.samplerSpec();
                GpuSampler sampler = UiAssetTextureAccess.colorSampler(acquired, sampling);
                if (sampler == null) return false;
                UiTexturePlacement.Resolved mapped = null;
                if (placement != null) {
                    try {
                        mapped = placement.resolve(UiRect.of(bounds.x(), bounds.y(), bounds.width(), bounds.height()),
                                view.getWidth(0), view.getHeight(0), context.renderLength(1f), samplerSpec);
                    } catch (IllegalArgumentException rejected) {
                        DebugLog.warnOnce("ui.asset.placement.invalid", "[UI] Texture placement rejected: " + rejected.getMessage());
                        return false;
                    }
                }
                selected.view = view;
                selected.sampler = sampler;
                selected.placement = mapped;
                return true;
            }, () -> matchesRegistry(access) && currentRecording(resources, frameId),
                    acquired -> context.commands().batches().retainSubmissionBorrow(resources, acquired), acquired -> {
                // The ordered recording owns the pin before encoding can flush the draw.
                GpuSampler sampler = selected.sampler;
                GpuTextureView view = selected.view;
                UiTexturePlacement.Resolved mapped = selected.placement;
                boolean mask = node.props().bool("mask", false) || node.props().bool("alphaMask", false);
                if (independentCoverage) {
                    context.commands().roundedTexture().coveredTexRect(mapped, tint, mask,
                            gradient, start, end, angle, view, sampler);
                    return;
                }
                float radius = context.renderLength(node.style().radius());
                double x = bounds.x(), y = bounds.y(), w = bounds.width(), h = bounds.height();
                double u0 = 0, v0 = 0, u1 = 1, v1 = 1;
                if (mapped != null) {
                    UiRect fitted = mapped.bounds();
                    x = fitted.x(); y = fitted.y(); w = fitted.width(); h = fitted.height();
                    var uv = mapped.uv();
                    u0 = uv.u0(); v0 = uv.v0(); u1 = uv.u1(); v1 = uv.v1();
                }
                if (mask && gradient) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRectGradient(
                            x, y, w, h, radius, 0f,
                            u0, v0, u1, v1, start, end, angle, view, sampler));
                } else if (mask) {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexMaskRect(
                            x, y, w, h, radius, 0f,
                            u0, v0, u1, v1, tint, view, sampler));
                } else {
                    context.commands().submit(UiRoundedTextureComponent.roundedTexRect(
                            x, y, w, h, radius, 0f,
                            u0, v0, u1, v1, tint, view, sampler));
                }
            });
            if (!submitted) DebugLog.warnOnce("ui.asset.lease.rejected",
                    "[UI] Versioned asset draw rejected: stale reference, owner, backend, incompatible texture or placement");
            context.commands().endAutoBatch(auto);
        } catch (RuntimeException | Error failure) {
            // Covered draws discard before restoring their captured clip in the outer scope.
            if (!independentCoverage) discardAfterFailure(failure);
            throw failure;
        }
    }

    private static final class AdmittedImage {
        GpuTextureView view;
        GpuSampler sampler;
        UiTexturePlacement.Resolved placement;
    }

    private static void discardAfterFailure(Throwable failure) {
        try {
            CombatantRenderSystem.ui().discardPending();
        } catch (RuntimeException | Error cleanup) {
            if (cleanup != failure) failure.addSuppressed(cleanup);
        }
    }

    static UiAssetRef.Sampling effectiveSampling(UiAssetRef.Sampling declared, String requested) {
        if (requested == null || requested.isBlank() || "default".equalsIgnoreCase(requested)) return declared;
        UiAssetRef.Sampling explicit;
        if ("linear".equalsIgnoreCase(requested)) explicit = UiAssetRef.Sampling.LINEAR;
        else if ("nearest".equalsIgnoreCase(requested)) explicit = UiAssetRef.Sampling.NEAREST;
        else return null;
        return UiTexturePlacement.effectiveSampling(declared, explicit);
    }

    /** Recheck document/frame authority after provider validation, then transfer before any possible submit. */
    static boolean submitAcquired(UiAssetRef expected, UiAssetTextureAccess.Lease lease,
                                  Predicate<UiAssetTextureAccess.Lease> compatible,
                                  BooleanSupplier authorityCurrent,
                                  Consumer<UiAssetTextureAccess.Lease> retain,
                                  Consumer<UiAssetTextureAccess.Lease> record) {
        if (lease == null) return false;
        boolean transferred = false;
        Throwable failure = null;
        try {
            if (!expected.isReady() || !requiresLease(expected) || !expected.equals(lease.reference())
                    || !compatible.test(lease) || !lease.isCurrent() || !authorityCurrent.getAsBoolean()) return false;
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
