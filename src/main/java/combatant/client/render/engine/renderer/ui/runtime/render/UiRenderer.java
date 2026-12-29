/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.UiRendererSubsystem;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.renderer.ui.effect.UiEffectStack;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.input.UiRuntimeInputHost;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayDeque;

// TODO: Support extensible component rendering and custom viewport submissions through existing render context. Preserve clipping, transforms, opacity, ordering, batching and backend-independent rendering.
public final class UiRenderer {
    private final UiRuntimeScissorStack clipStack = new UiRuntimeScissorStack();
    private final UiAssetResolver assetResolver;
    private final UiAssetRegistry assetRegistry;
    private final UiAssetTextureAccess scopedAssetAccess;
    private final UiImageRendererBridge imageRenderer;
    private final UiItemRendererBridge itemRenderer = new UiItemRendererBridge();
    private final UiShapeRenderer shapeRenderer = new UiShapeRenderer();
    private final UiConnectorRenderer connectorRenderer = new UiConnectorRenderer();
    private final UiPathNodeRenderer pathNodeRenderer = new UiPathNodeRenderer();
    private final UiBoxRenderer boxRenderer = new UiBoxRenderer();
    private final UiTextNodeRenderer textNodeRenderer;
    private final UiTextRenderer textRenderer;
    private final UiScrollbarRenderer scrollbarRenderer = new UiScrollbarRenderer();
    private final ArrayDeque<Scratch> scratchPool = new ArrayDeque<>();
    private UiRenderProgram program;
    private EffectResolver effectResolver;

    /** Optional authoring hook; bounds are already transformed into the shared render space. */
    @FunctionalInterface
    public interface EffectResolver {
        UiEffectScope.Declaration resolve(UiNode node, UiBounds renderBounds);
    }

    /**
     * Borrowed owner-supplied native editor paint binding for a single render call.
     * The TEXT paint node must be the origin or its descendant and carry only presentation.
     * The host is the sole source of draft/preedit; the binding never stores private text.
     */
    public record EditorPaint(UiRuntimeInputHost host, UiNode origin, UiNode paintNode,
                                    int selectionColor, int compositionColor, int focusedCompositionColor,
                                    int caretColor, float caretWidth, boolean caretVisible) {
        public EditorPaint {
            java.util.Objects.requireNonNull(host);
            java.util.Objects.requireNonNull(origin);
            java.util.Objects.requireNonNull(paintNode);
            if (paintNode.type() != UiNodeType.TEXT || !Float.isFinite(caretWidth) || caretWidth <= 0f)
                throw new IllegalArgumentException("Invalid native editor paint binding");
        }

        @Override public String toString() { return "EditorPaint"; }
    }

    /** Per-run render state so nested isolated layer replays never share stacks. */
    private static final class Scratch {
        final UiRenderContext[] nodeContexts;
        final UiRenderContext[] childContexts;
        final boolean[] pushedClips;
        final boolean[] pushedLayerClips;
        final UiEffectStack.Scope[] scopes;
        final UiBounds[] savedClips;

        Scratch(int capacity) {
            nodeContexts = new UiRenderContext[capacity];
            childContexts = new UiRenderContext[capacity];
            pushedClips = new boolean[capacity];
            pushedLayerClips = new boolean[capacity];
            scopes = new UiEffectStack.Scope[capacity];
            savedClips = new UiBounds[capacity];
        }
    }

    private static UiBounds intersectClip(UiBounds parent, UiBounds pushed) {
        if (parent == null) return pushed;
        float x = Math.max(parent.x(), pushed.x());
        float y = Math.max(parent.y(), pushed.y());
        float right = Math.min(parent.x() + parent.width(), pushed.x() + pushed.width());
        float bottom = Math.min(parent.y() + parent.height(), pushed.y() + pushed.height());
        return new UiBounds(x, y, Math.max(0.0f, right - x), Math.max(0.0f, bottom - y));
    }

    private static boolean outsideClip(UiBounds logical, UiRenderContext context, UiBounds clip, float margin) {
        if (clip == null) return false;
        UiRenderTransform transform = context.transform();
        float scale = transform.scale();
        float x = transform.x(logical.x());
        float y = transform.y(logical.y());
        float w = logical.width() * scale;
        float h = logical.height() * scale;
        return x + w + margin <= clip.x() || x - margin >= clip.x() + clip.width()
                || y + h + margin <= clip.y() || y - margin >= clip.y() + clip.height();
    }

    /** Lexical effect state captured when a translucent layer is scheduled for later replay. */
    private record AmbientEffects(UiEffectScope scope, UiSurfaceRole role) { }

    public void setEffectResolver(EffectResolver resolver) {
        this.effectResolver = resolver;
    }

    public UiRenderer(UiTextRenderer textRenderer) {
        this(textRenderer, null);
    }

    public UiRenderer(UiTextRenderer textRenderer, UiAssetRegistry assetRegistry) {
        this.textRenderer = textRenderer;
        this.textNodeRenderer = new UiTextNodeRenderer(textRenderer);
        this.assetRegistry = assetRegistry;
        this.scopedAssetAccess = assetRegistry == null ? null : new UiScopedAssetTextureAccess(assetRegistry);
        this.assetResolver = new UiAssetResolver(assetRegistry);
        this.imageRenderer = new UiImageRendererBridge(assetRegistry);
    }

    /** Pre-bake the instruction tape after reconciliation (never during a frame). */
    public void compile(UiNode root) {
        program = UiRenderProgram.compile(root);
    }

    /** Builds a candidate tape without replacing the live tape until the final owner check succeeds.
     * A denied or throwing check leaves the previous tape installed, including for a null root.
     * The check must not mutate this renderer or the provisional tree.
     */
    public boolean tryCompile(UiNode root, java.util.function.BooleanSupplier admission) {
        java.util.Objects.requireNonNull(admission);
        var candidate = UiRenderProgram.compile(root);
        if (!admission.getAsBoolean()) return false;
        program = candidate;
        return true;
    }

    public void render(UiNode root, UiRenderContext context) {
        render(root, context, null);
    }

    /**
     * Paints a caller-owned editor in its exact retained text slot. False means no editor was
     * painted (not visited, inactive, clipped or unsupported); never replay authored draft text.
     * The caller must fence tree publication and host ownership for the synchronous render call.
     */
    public boolean render(UiNode root, UiRenderContext context, EditorPaint editor) {
        return render(root, context, editor, scopedAssetAccess);
    }

    /** Explicit access overrides the document-scoped default for this call. Null disables versioned
     * texture acquisition; non-null access must belong to the same registry. */
    public boolean render(UiNode root, UiRenderContext context, EditorPaint editor,
                          UiAssetTextureAccess assetAccess) {
        if (root == null || context == null || context.commands() == null) return false;
        if (assetAccess != null && (assetRegistry == null || assetAccess.registry() != assetRegistry)) {
            DebugLog.warnOnce("ui.asset.lease.registry", "[UI] Texture access belongs to a different document registry");
            assetAccess = null;
        }
        if (program == null || program.root != root) compile(root);

        // Preserve the existing single-batch draw path. This changes only CPU traversal.
        boolean ownBatch = !CombatantRenderSystem.ui().batcher().isActive();
        Scratch scratch = borrowScratch(program.nodeContexts.length);
        try {
            if (ownBatch) context.commands().beginLayer();
            boolean painted = executeRange(program, scratch, 0, program.length, -1,
                    context, editor, assetAccess, null, null);
            if (ownBatch) context.commands().endLayer();
            return painted;
        } finally {
            releaseScratch(scratch);
        }
    }

    private Scratch borrowScratch(int capacity) {
        Scratch scratch = scratchPool.pollFirst();
        if (scratch == null || scratch.nodeContexts.length < capacity) return new Scratch(capacity);
        return scratch;
    }

    private void releaseScratch(Scratch scratch) {
        if (scratchPool.size() < 4) scratchPool.addFirst(scratch);
    }

    /**
     * Executes a tape range in retained paint order.
     *
     * @param replayRootPc ENTER index of a layer replay root, or -1 for an ordinary root walk
     * @param writer isolated destination writer during layer replay, or null for root recording
     * @param ambientEffects lexical effects captured when the layer was scheduled
     */
    private boolean executeRange(UiRenderProgram tape, Scratch scratch, int startPc, int endPc,
                                 int replayRootPc, UiRenderContext context, EditorPaint editor,
                                 UiAssetTextureAccess assetAccess, UiRendererSubsystem.IsolatedLayerWriter writer,
                                 AmbientEffects ambientEffects) {
        UiEffectStack effects = context.commands().effects();
        EffectResolver resolver = effectResolver;
        UiEffectStack.Scope ambientScope = null;
        int depth = 0;
        boolean editorPainted = false;
        UiBounds activeClip = null;
        try {
            if (ambientEffects != null) ambientScope = effects.pushState(ambientEffects.scope(), ambientEffects.role());
            for (int pc = startPc; pc < endPc; pc++) {
                UiNode node = tape.nodes[pc];
                if (tape.operation[pc] == UiRenderProgram.LEAVE) {
                    int leaving = depth - 1;
                    if (leaving < 0) throw new IllegalStateException("Unbalanced UI render tape");
                    if ((tape.flags[pc] & UiRenderProgram.SCROLL) != 0) {
                        try (var role = effects.active() ? effects.role(UiSurfaceRole.DECORATION) : null) {
                            scrollbarRenderer.render(node, scratch.nodeContexts[leaving]);
                        }
                    }
                    boolean layer = node.style().layer();
                    leave(scratch, leaving);
                    --depth;
                    activeClip = scratch.savedClips[leaving];
                    if (layer && writer == null) flushLayerBoundary();
                    continue;
                }

                if (!node.state().visible()) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                UiStyle style = node.style();
                UiRenderContext parentContext = depth == 0 ? context : scratch.childContexts[depth - 1];
                UiBounds bounds = paintBounds(node);
                boolean isLayer = style.layer();
                boolean replayRoot = pc == replayRootPc;
                UiProps nodeProps = node.props();
                long propFeatures = nodeProps.features();
                float opacity = style.opacity();
                if (opacity <= 0.0f && !replayRoot) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                if ((propFeatures & UiPropBits.RUNTIME_OPACITY) != 0L) {
                    opacity *= nodeProps.number("runtimeOpacity", 1f);
                }
                if ((propFeatures & UiPropBits.OPACITY_REACTIVE) != 0L) {
                    opacity *= UiReactiveVisual.opacity(node);
                }
                opacity = clamp01(opacity);
                UiRenderContext baseContext;
                if (isLayer) {
                    if (!replayRoot) {
                        if (opacity <= 0.001f || parentContext.alpha() <= 0.001f) {
                            pc = tape.jump[pc] - 1;
                            continue;
                        }
                        if (opacity < 0.999f) {
                            boolean fallback = UiLayerSupport.requiresDirectFallback(node)
                                    || (editor != null && UiLayerSupport.containsNode(node, editor.paintNode()));
                            if (!fallback) {
                                AmbientEffects ambient = new AmbientEffects(effects.current(), effects.role());
                                UiCompositeSpec spec = layerCompositeSpec(opacity);
                                final int enterPc = pc;
                                if (writer == null) {
                                    CombatantRenderSystem.ui().submitLayerComposite(spec, target -> replayLayer(
                                            tape, enterPc, parentContext, assetAccess, ambient, target));
                                } else {
                                    writer.compositeNested(spec, target -> replayLayer(
                                            tape, enterPc, parentContext, assetAccess, ambient, target));
                                }
                                pc = tape.jump[pc] - 1;
                                continue;
                            }
                            baseContext = parentContext.multiplyAlpha(opacity);
                            DebugLog.warnOnce("ui.layer.direct.fallback",
                                    "[UI] Translucent layer contains scene-dependent content; using direct layer painting");
                        } else {
                            baseContext = parentContext;
                        }
                    } else {
                        baseContext = parentContext;
                    }
                } else {
                    baseContext = parentContext.multiplyAlpha(opacity);
                }
                if (baseContext.alpha() <= 0.001f) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                boolean clipped = (tape.flags[pc] & UiRenderProgram.CLIP) != 0;
                if (clipped && (bounds.width() <= 0.0f || bounds.height() <= 0.0f)) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                UiRenderContext nodeContext = UiLayerTransform.apply(node, bounds, baseContext);
                if (isLayer && !replayRoot && writer == null) flushLayerBoundary();
                int nodeDepth = depth++;
                scratch.savedClips[nodeDepth] = activeClip;
                scratch.pushedClips[nodeDepth] = false;
                scratch.pushedLayerClips[nodeDepth] = false;
                scratch.scopes[nodeDepth] = null;
                if (resolver != null) {
                    scratch.scopes[nodeDepth] = effects.push(
                            resolver.resolve(node, nodeContext.renderBounds(bounds)));
                }
                if (isLayer && style.layerClip() != UiLayerClip.NONE) {
                    UiShape clipShape = UiLayerTransform.layerClipShape(
                            style.layerClip(), bounds, style.radius(), nodeContext);
                    if (clipShape == null || !ClipFunction.pushAnalyticRequired(clipShape)) {
                        leave(scratch, nodeDepth);
                        --depth;
                        pc = tape.jump[pc] - 1;
                        continue;
                    }
                    scratch.pushedLayerClips[nodeDepth] = true;
                }
                if (style.boxPaintFlags() != 0
                        || (propFeatures & (UiPropBits.MATERIAL_RIPPLE | UiPropBits.BLUR_MASK
                            | UiPropBits.BACKGROUND_PAINT | UiPropBits.BORDER_PAINT)) != 0L) {
                    boxRenderer.render(node, style, bounds, nodeContext, assetRegistry, assetAccess);
                }

                UiRenderContext childContext = nodeContext;
                if ((tape.flags[pc] & UiRenderProgram.VECTOR) != 0) {
                    UiBounds viewport = new UiBounds(
                            bounds.x() + style.paddingLeft(),
                            bounds.y() + style.paddingTop(),
                            Math.max(0.0f, bounds.width() - style.paddingX()),
                            Math.max(0.0f, bounds.height() - style.paddingY())
                    );
                    childContext = nodeContext.withVectorSpace(UiVectorSpace.from(node.props(), viewport));
                }

                scratch.nodeContexts[nodeDepth] = nodeContext;
                scratch.childContexts[nodeDepth] = childContext;
                if (clipped) {
                    boolean admitted = clipStack.push(bounds, nodeContext);
                    scratch.pushedClips[nodeDepth] = true; // Includes a rejected push's logical marker.
                    if (!admitted) {
                        // Decorations were recorded in the parent scope; content must not escape
                        // its own empty clip. Close this node and jump past its children and LEAVE.
                        leave(scratch, nodeDepth);
                        --depth;
                        pc = tape.jump[pc] - 1;
                        continue;
                    }
                    activeClip = intersectClip(activeClip, nodeContext.renderBounds(bounds));
                }

                try (var role = effects.active() ? effects.role(UiSurfaceRole.CONTENT) : null) {
                    if (editor != null && node == editor.paintNode()) {
                        editorPainted = UiTextEditorRenderer.paint(textRenderer, clipStack, editor,
                                bounds, style, nodeContext);
                        continue;
                    }
                    switch (tape.drawCode[pc]) {
                        case UiRenderProgram.DRAW_TEXT -> {
                            long skipFeatures = UiPropBits.TEXT_GLOW | UiPropBits.TEXT_OFFSET
                                    | UiPropBits.TEXT_MORPH | UiPropBits.VECTOR_RECT
                                    | UiPropBits.COORDINATE_SPACE;
                            if (activeClip == null || (nodeProps.features() & skipFeatures) != 0L
                                    || !outsideClip(bounds, nodeContext, activeClip,
                                            8.0f * nodeContext.transform().scale())) {
                                textNodeRenderer.render(node, bounds, style, nodeContext);
                            }
                        }
                        case UiRenderProgram.DRAW_ASSET -> {
                            if (activeClip == null
                                    || (nodeProps.features() & (UiPropBits.IMAGE_PLACEMENT
                                        | UiPropBits.IMAGE_POSITION | UiPropBits.RENDER_SIZE)) != 0L
                                    || !outsideClip(bounds, nodeContext, activeClip, 1.0f)) {
                                UiAssetRef asset = assetResolver.resolve(nodeProps);
                                imageRenderer.render(node, asset, bounds, nodeContext, assetAccess);
                            }
                        }
                        case UiRenderProgram.DRAW_SHAPE -> {
                            if (activeClip == null
                                    || !shapeRenderer.clipCullable(node, bounds, nodeContext, activeClip)) {
                                shapeRenderer.render(node, bounds, nodeContext, assetRegistry, assetAccess);
                            }
                        }
                        case UiRenderProgram.DRAW_CONNECTOR -> connectorRenderer.render(node, bounds, nodeContext);
                        case UiRenderProgram.DRAW_PATH -> pathNodeRenderer.render(node, bounds, nodeContext);
                        case UiRenderProgram.DRAW_ITEM -> itemRenderer.render(node, bounds, nodeContext);
                        default -> { }
                    }
                }
            }
            return editorPainted;
        } catch (RuntimeException | Error failure) {
            // Pop can flush. Cancel incomplete CPU recordings before restoring any clip;
            // submitted work and transferred pins retain their existing fence ownership.
            while (depth > 0) {
                try {
                    leave(scratch, --depth);
                } catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
            }
            if (!CombatantRenderSystem.ui().isRecordingIsolated()) {
                try {
                    CombatantRenderSystem.ui().discardPending();
                } catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        } finally {
            if (ambientScope != null) ambientScope.close();
        }
    }

    private void replayLayer(UiRenderProgram tape, int enterPc, UiRenderContext parentContext,
                             UiAssetTextureAccess assetAccess, AmbientEffects ambient,
                             UiRendererSubsystem.IsolatedLayerWriter writer) {
        Scratch scratch = borrowScratch(tape.nodeContexts.length);
        try {
            executeRange(tape, scratch, enterPc, tape.jump[enterPc], enterPc,
                    parentContext, null, assetAccess, writer, ambient);
        } finally {
            releaseScratch(scratch);
        }
    }

    private static void flushLayerBoundary() {
        if (CombatantRenderSystem.ui().isRecordingIsolated()) return;
        UiRenderDispatcher.flushBatch(UiFlushReason.LAYER);
    }

    private void leave(Scratch scratch, int depth) {
        try {
            if (scratch.pushedClips[depth]) {
                scratch.pushedClips[depth] = false;
                clipStack.pop();
            }
            if (scratch.pushedLayerClips[depth]) {
                scratch.pushedLayerClips[depth] = false;
                ClipFunction.pop();
            }
        } finally {
            UiEffectStack.Scope scope = scratch.scopes[depth];
            scratch.scopes[depth] = null;
            if (scope != null) scope.close();
        }
    }

    private UiBounds paintBounds(UiNode node) {
        UiBounds bounds = node.bounds();
        if (bounds.width() >= 0.0f && bounds.height() >= 0.0f) return bounds;
        return new UiBounds(bounds.x(), bounds.y(), Math.max(0.0f, bounds.width()),
                Math.max(0.0f, bounds.height()));
    }

    /** Whole-layer normal source-over composite spec for the resolved layer opacity. */
    static UiCompositeSpec layerCompositeSpec(float opacity) {
        return new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1.0f), clamp01(opacity));
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0f) return 0.0f;
        return Math.min(1.0f, value);
    }
}
