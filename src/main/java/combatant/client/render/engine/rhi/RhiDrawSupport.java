/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import combatant.client.render.engine.rhi.pipeline.PipelineMetadata;
import combatant.client.util.logging.DebugLog;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.jetbrains.annotations.Nullable;

/**
 * Shared RHI helpers for draw-state uniform inspection and fault-isolated teardown across backends.
 */
public final class RhiDrawSupport {
    private static final String DYNAMIC_TRANSFORMS_UNIFORM = "DynamicTransforms";

    private RhiDrawSupport() {
    }

    /**
     * Checks whether {@code pipeline} declares the dynamic model-view uniform block, caching results
     * per pipeline instance because bind-group layouts are immutable.
     */
    public static boolean pipelineUsesDynamicTransforms(
            @Nullable IdentityHashMap<RenderPipeline, Boolean> cache,
            @Nullable RenderPipeline pipeline) {
        if (pipeline == null) return false;
        if (cache != null) {
            Boolean cached = cache.get(pipeline);
            if (cached != null) return cached;
        }
        boolean uses = pipelineUsesUniform(pipeline, DYNAMIC_TRANSFORMS_UNIFORM);
        if (cache != null) {
            cache.put(pipeline, uses);
        }
        return uses;
    }

    /**
     * Returns {@code true} if {@code pipeline} declares a uniform named {@code uniformName}.
     */
    public static boolean pipelineUsesUniform(@Nullable RenderPipeline pipeline, @Nullable String uniformName) {
        if (pipeline == null || uniformName == null) return false;
        for (BindGroupLayout.UniformDescription uniform :
                BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts())) {
            if (uniformName.equals(uniform.name())) return true;
        }
        return false;
    }

    @FunctionalInterface
    public interface ThrowingAction {
        void run() throws Throwable;
    }

    public record TeardownStep(String label, ThrowingAction action) {
        public TeardownStep {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(action, "action");
        }
    }

    public static TeardownStep step(String label, ThrowingAction action) {
        return new TeardownStep(label, action);
    }

    /**
     * Closes every borrowed mesh handle attached to the submitted command stream after submission.
     * Closing a handle releases its borrow only; backend-owned arena or persistent storage is not freed.
     */
    public static void closeMeshes(List<? extends RhiGraphicsCommand> commands) {
        if (commands == null) return;
        for (RhiGraphicsCommand command : commands) {
            if (command != null && command.mesh() != null) command.mesh().close();
        }
    }

    /**
     * Returns whether the pipeline metadata requires the runtime-filled uniform.
     */
    public static boolean requiresUniform(@Nullable PipelineMetadata metadata, @Nullable String uniformName) {
        return metadata != null && uniformName != null && metadata.requiresUniform(uniformName);
    }

    /**
     * Executes every teardown step in order, isolating failures so later resources still release,
     * and logs warnings via {@link DebugLog}. Returns the number of steps that threw.
     */
    public static int runAllIsolated(String scope, TeardownStep... steps) {
        String safeScope = scope == null || scope.isBlank() ? "rhi" : scope;
        return runAllIsolated((stepLabel, error) -> DebugLog.warnOnChange(
                "combatant.rhi.teardown." + safeScope + "." + stepLabel,
                error.getClass().getSimpleName() + "|" + error.getMessage(),
                "[CombatantRHI] teardown failed (scope={}, step={}): {}: {}",
                safeScope,
                stepLabel,
                error.getClass().getSimpleName(),
                error.getMessage()
        ), steps);
    }

    /**
     * Executes every teardown step in order, isolating failures and reporting them to {@code onError}.
     * Returns the number of steps that threw.
     */
    public static int runAllIsolated(@Nullable BiConsumer<String, Throwable> onError, TeardownStep... steps) {
        if (steps == null || steps.length == 0) return 0;
        int failures = 0;
        for (TeardownStep step : steps) {
            if (step == null) continue;
            try {
                step.action().run();
            } catch (Throwable t) {
                failures++;
                if (onError != null) {
                    onError.accept(step.label(), t);
                }
            }
        }
        return failures;
    }
}
