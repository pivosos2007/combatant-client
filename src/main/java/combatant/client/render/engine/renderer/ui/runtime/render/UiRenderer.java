/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.effect.UiEffectStack;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import combatant.client.render.engine.renderer.ui.runtime.animation.UiAnimationState;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

// TODO: Support extensible component rendering and custom viewport submissions through existing render context. Preserve clipping, transforms, opacity, ordering, batching and backend-independent rendering.
public final class UiRenderer {
    private final UiRuntimeScissorStack clipStack = new UiRuntimeScissorStack();
    private final UiAssetResolver assetResolver;
    private final UiImageRendererBridge imageRenderer = new UiImageRendererBridge();
    private final UiItemRendererBridge itemRenderer = new UiItemRendererBridge();
    private final UiShapeRenderer shapeRenderer = new UiShapeRenderer();
    private final UiConnectorRenderer connectorRenderer = new UiConnectorRenderer();
    private final UiPathNodeRenderer pathNodeRenderer = new UiPathNodeRenderer();
    private final UiBoxRenderer boxRenderer = new UiBoxRenderer();
    private final UiTextNodeRenderer textNodeRenderer;
    private final UiScrollbarRenderer scrollbarRenderer = new UiScrollbarRenderer();
    private UiRenderProgram program;
    private EffectResolver effectResolver;
    private UiEffectStack.Scope[] effectScopes;

    /** Optional authoring hook; bounds are already transformed into the shared render space. */
    @FunctionalInterface
    public interface EffectResolver {
        UiEffectScope.Declaration resolve(UiNode node, UiBounds renderBounds);
    }

    public void setEffectResolver(EffectResolver resolver) {
        this.effectResolver = resolver;
    }

    public UiRenderer(UiTextRenderer textRenderer) {
        this(textRenderer, null);
    }

    public UiRenderer(UiTextRenderer textRenderer, UiAssetRegistry assetRegistry) {
        this.textNodeRenderer = new UiTextNodeRenderer(textRenderer);
        this.assetResolver = new UiAssetResolver(assetRegistry);
    }

    /** Pre-bake the instruction tape after reconciliation (never during a frame). */
    public void compile(UiNode root) {
        program = UiRenderProgram.compile(root);
    }

    public void render(UiNode root, UiRenderContext context) {
        if (root == null || context == null || context.commands() == null) return;
        if (program == null || program.root != root) compile(root);

        // Preserve the existing single-batch draw path. This changes only CPU traversal.
        boolean ownBatch = !CombatantRenderSystem.ui().batcher().isActive();
        if (ownBatch) context.commands().beginLayer();
        try {
            execute(program, context);
        } finally {
            if (ownBatch) context.commands().endLayer();
        }
    }

    private void execute(UiRenderProgram tape, UiRenderContext context) {
        UiEffectStack effects = context.commands().effects();
        EffectResolver resolver = effectResolver;
        UiEffectStack.Scope[] scopes = null;
        if (resolver != null) {
            if (effectScopes == null || effectScopes.length < tape.nodeContexts.length)
                effectScopes = new UiEffectStack.Scope[tape.nodeContexts.length];
            scopes = effectScopes;
        }
        int depth = 0;
        try {
            for (int pc = 0; pc < tape.length; pc++) {
                UiNode node = tape.nodes[pc];
                if (tape.operation[pc] == UiRenderProgram.LEAVE) {
                    --depth;
                    try {
                        if ((tape.flags[pc] & UiRenderProgram.SCROLL) != 0) {
                            try (var role = effects.active() ? effects.role(UiSurfaceRole.DECORATION) : null) {
                                scrollbarRenderer.render(node, tape.nodeContexts[depth]);
                            }
                        }
                    } finally {
                        leave(tape, scopes, depth);
                    }
                    continue;
                }

                if (!node.state().visible()) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                UiRenderContext parentContext = depth == 0 ? context : tape.childContexts[depth - 1];
                UiStyle style = node.style();
                UiRenderContext nodeContext = parentContext.multiplyAlpha(
                        style.opacity() * node.props().number("runtimeOpacity", 1f));
                if (nodeContext.alpha() <= 0.001f) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                UiBounds bounds = animatedBounds(node);
                boolean clipped = (tape.flags[pc] & UiRenderProgram.CLIP) != 0;
                if (clipped && (bounds.width() <= 0.0f || bounds.height() <= 0.0f)) {
                    pc = tape.jump[pc] - 1;
                    continue;
                }
                int nodeDepth = depth++;
                tape.pushedClips[nodeDepth] = false;
                if (scopes != null) scopes[nodeDepth] = effects.push(resolver.resolve(node, nodeContext.renderBounds(bounds)));
                boxRenderer.render(node, style, bounds, nodeContext);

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

                tape.nodeContexts[nodeDepth] = nodeContext;
                tape.childContexts[nodeDepth] = childContext;
                if (clipped) {
                    clipStack.push(bounds, nodeContext);
                    tape.pushedClips[nodeDepth] = true;
                }

                try (var role = effects.active() ? effects.role(UiSurfaceRole.CONTENT) : null) {
                    switch (tape.drawCode[pc]) {
                        case UiRenderProgram.DRAW_TEXT -> textNodeRenderer.render(node, bounds, style, nodeContext);
                        case UiRenderProgram.DRAW_ASSET -> {
                            UiAssetRef asset = assetResolver.resolve(node.props());
                            imageRenderer.render(node, asset, bounds, nodeContext);
                        }
                        case UiRenderProgram.DRAW_SHAPE -> shapeRenderer.render(node, bounds, nodeContext);
                        case UiRenderProgram.DRAW_CONNECTOR -> connectorRenderer.render(node, bounds, nodeContext);
                        case UiRenderProgram.DRAW_PATH -> pathNodeRenderer.render(node, bounds, nodeContext);
                        case UiRenderProgram.DRAW_ITEM -> itemRenderer.render(node, bounds, nodeContext);
                        default -> { }
                    }
                }
            }
        } finally {
            // Unwind only active nested clips when drawing aborts unexpectedly.
            // Normal frames finish with depth == 0 and perform no cleanup walk.
            while (depth > 0) {
                --depth;
                leave(tape, scopes, depth);
            }
        }
    }

    private void leave(UiRenderProgram tape, UiEffectStack.Scope[] scopes, int depth) {
        try {
            if (tape.pushedClips[depth]) {
                tape.pushedClips[depth] = false;
                clipStack.pop();
            }
        } finally {
            if (scopes != null) {
                var scope = scopes[depth];
                scopes[depth] = null;
                if (scope != null) scope.close();
            }
        }
    }

    private UiBounds animatedBounds(UiNode node) {
        UiBounds bounds = node.bounds();
        var animations = node.state().animations();
        if (animations.isEmpty() && bounds.width() >= 0.0f && bounds.height() >= 0.0f) {
            return bounds;
        }
        UiAnimationState ax = animations.get("x");
        UiAnimationState ay = animations.get("y");
        UiAnimationState aw = animations.get("width");
        UiAnimationState ah = animations.get("height");
        float x = ax != null ? ax.value() : bounds.x();
        float y = ay != null ? ay.value() : bounds.y();
        float w = aw != null ? aw.value() : bounds.width();
        float h = ah != null ? ah.value() : bounds.height();
        return new UiBounds(x, y, Math.max(0.0f, w), Math.max(0.0f, h));
    }
}
