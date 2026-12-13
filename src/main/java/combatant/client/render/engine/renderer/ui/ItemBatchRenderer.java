/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixins.accessors.GameRendererAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiEffectPipelines;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.GlyphMeshSink;
import combatant.client.render.engine.text.TextBackendPreference;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.CommonColors;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import static combatant.client.render.engine.renderer.ui.primitive.UiItemComponent.ITEM_OVERLAY_COOLDOWN;
import static combatant.client.render.engine.renderer.ui.primitive.UiItemComponent.ITEM_OVERLAY_COUNT;
import static combatant.client.render.engine.renderer.ui.primitive.UiItemComponent.ITEM_OVERLAY_DURABILITY;
import static combatant.client.render.engine.renderer.ui.primitive.UiItemComponent.ITEM_OVERLAY_DURABILITY_TEXT;

public final class ItemBatchRenderer {
    private static final int ITEM_DURABILITY_TRACK_COLOR = 0x72000000;
    private static final int ITEM_DURABILITY_TRACK_HIGHLIGHT = 0x26FFFFFF;
    private static final int ITEM_OVERLAY_PREALLOCATED_ITEMS = Math.max(32,
            Integer.getInteger("combatant.render.itemOverlay.preallocatedItems", 256));

    // GuiItemAtlas feature rendering must not share GameRenderer's staged vertex buffer.
    // During world/Iris rendering that buffer can already be uploaded/in-use; if a second
    // FeatureRenderDispatcher begins on it, prepareFrame() may fail after PreparedFrame.begin(),
    // leaving that dispatcher permanently poisoned ("PreparedFrame already in use").
    //
    // Keep world-billboard atlas work and deferred HUD atlas work isolated from both the main
    // renderer and from each other.
    private static RenderResourceManager itemResourceOwner;
    private static RenderBuffers uiItemRenderBuffers;
    private static FeatureRenderDispatcher uiItemFeatureDispatcher;
    private static RenderBuffers worldItemRenderBuffers;
    private static FeatureRenderDispatcher worldItemFeatureDispatcher;

    // UI and world billboards must never share the same mutable GuiItemAtlas.
    // World render commands are deferred until Renderer3D flushes them; repacking
    // the shared atlas before that point invalidates already-recorded UVs.
    private static GuiItemAtlas itemAtlas;
    private static int itemAtlasSlotTextureSize;
    private static int itemAtlasTextureSize;
    private static boolean uiItemFrameOpen;
    private static final Object2ObjectOpenHashMap<ItemResolveKey, TrackingItemStackRenderState> uiResolvedStates =
            new Object2ObjectOpenHashMap<>(128);
    private static final ObjectArrayList<ItemDrawCommand> uiPreparedCommands = new ObjectArrayList<>(256);
    private static final ObjectArrayList<ItemDrawCommand> uiNewPreparedCommands = new ObjectArrayList<>(64);
    private static final ObjectOpenHashSet<Object> uiModelIdentities = new ObjectOpenHashSet<>();
    private static final List<WorldItemAtlasPage> worldItemAtlases = new ArrayList<>();
    private static int worldItemAtlasCursor;
    private static boolean worldItemFrameOpen;
    private static MeshBuilder itemBlitMesh;
    private static MeshBuilder itemDurabilityGlowMesh;
    private static MeshBuilder itemDurabilityRoundedMesh;
    private static MeshBuilder itemCooldownMesh;

    /**
     * Resolve one billboard submission against a dedicated atlas page.
     *
     * <p>Each caller in the current world phase gets its own persistent page. This is
     * isolated from the normal UI item atlas: NameTags/DropESP can submit
     * deferred world meshes without a later module or CustomHotbar repacking their slots
     * before the GPU draw executes.</p>
     */
    public static List<WorldItemSprite[]> resolveWorldItemSprites(List<WorldItemRow> rows) {
        if (rows == null || rows.isEmpty()) return List.of();

        Minecraft mc = Minecraft.getInstance();
        List<WorldItemSprite[]> sprites = new ArrayList<>(rows.size());
        for (WorldItemRow row : rows) {
            sprites.add(new WorldItemSprite[row == null || row.stacks() == null ? 0 : row.stacks().length]);
        }
        if (mc == null || mc.gameRenderer == null || mc.level == null) return sprites;

        List<TrackingItemStackRenderState[]> states = new ArrayList<>(rows.size());
        ObjectOpenHashSet<Object> identities = new ObjectOpenHashSet<>();
        for (WorldItemRow row : rows) {
            ItemStack[] stacks = row == null || row.stacks() == null ? new ItemStack[0] : row.stacks();
            TrackingItemStackRenderState[] rowStates = new TrackingItemStackRenderState[stacks.length];
            states.add(rowStates);

            for (int i = 0; i < stacks.length; i++) {
                ItemStack stack = stacks[i];
                if (stack == null || stack.isEmpty()) continue;

                TrackingItemStackRenderState state = new TrackingItemStackRenderState();
                Player player = row != null ? row.player() : null;
                int seedBase = row != null ? row.seedBase() : 0;
                mc.getItemModelResolver().updateForTopItem(
                        state,
                        stack,
                        ItemDisplayContext.GUI,
                        player != null ? player.level() : mc.level,
                        player,
                        seedBase + i
                );

                if (!state.isEmpty()) {
                    rowStates[i] = state;
                    identities.add(state.getModelIdentity());
                }
            }
        }
        if (identities.isEmpty()) return sprites;

        if (!worldItemFrameOpen) {
            worldItemAtlasCursor = 0;
            worldItemFrameOpen = true;
        }

        WorldItemAtlasPage page = ensureWorldItemAtlas(
                mc,
                getWorldItemFeatureDispatcher(mc),
                identities,
                worldItemAtlasCursor++
        );
        GuiItemAtlas atlas = page.atlas;
        GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);

        // GuiItemAtlas mutates global RenderSystem state while actually drawing slots. Keep
        // the guard around getOrUpdate only; model resolution and atlas allocation do not need
        // to touch the world render state.
        GuiAtlasRenderState atlasState = GuiAtlasRenderState.capture();
        RuntimeException atlasFailure = null;
        try {
            atlasState.enterGuiPass();
            for (int rowIndex = 0; rowIndex < states.size(); rowIndex++) {
                TrackingItemStackRenderState[] rowStates = states.get(rowIndex);
                WorldItemSprite[] rowSprites = sprites.get(rowIndex);

                for (int i = 0; i < rowStates.length; i++) {
                    TrackingItemStackRenderState state = rowStates[i];
                    if (state == null) continue;

                    GuiItemAtlas.SlotView slot = atlas.getOrUpdate(state);
                    if (slot != null && slot.textureView() != null) {
                        rowSprites[i] = new WorldItemSprite(
                                slot.textureView(),
                                sampler,
                                slot.u0(),
                                slot.v0(),
                                slot.u1(),
                                slot.v1()
                        );
                    }
                }
            }
        } catch (RuntimeException failure) {
            atlasFailure = failure;
        } finally {
            atlasState.restore();
        }
        if (atlasFailure != null) {
            for (WorldItemSprite[] row : sprites) {
                if (row == null) continue;
                for (int i = 0; i < row.length; i++) {
                    row[i] = null;
                }
            }
            resetWorldItemRenderer();
        }
        return sprites;
    }

    public static void finishWorldItemFrame() {
        if (!worldItemFrameOpen) return;

        int usedPages = Math.min(worldItemAtlasCursor, worldItemAtlases.size());
        for (int i = 0; i < usedPages; i++) {
            GuiItemAtlas atlas = worldItemAtlases.get(i).atlas;
            if (atlas != null) {
                atlas.endFrame();
            }
        }

        worldItemAtlasCursor = 0;
        worldItemFrameOpen = false;
        if (worldItemRenderBuffers != null) {
            worldItemRenderBuffers.endFrame();
        }
    }

    /**
     * Exact guard for GuiItemAtlas, which mutates global RenderSystem state by design.
     * Vanilla restores some of that state at a higher GuiRenderer level; Combatant calls the
     * atlas directly, so every touched global has to be restored here.
     */
    private static final class GuiAtlasRenderState {
        private final GpuBufferSlice projection;
        private final ProjectionType projectionType;
        private final Matrix4f modelView;
        private final GpuBufferSlice shaderLights;
        private final GpuBufferSlice shaderFog;
        private final ScissorState scissor;
        private final boolean rendering3D;

        private GuiAtlasRenderState(GpuBufferSlice projection,
                                    ProjectionType projectionType,
                                    Matrix4f modelView,
                                    GpuBufferSlice shaderLights,
                                    GpuBufferSlice shaderFog,
                                    ScissorState scissor,
                                    boolean rendering3D) {
            this.projection = projection;
            this.projectionType = projectionType;
            this.modelView = modelView;
            this.shaderLights = shaderLights;
            this.shaderFog = shaderFog;
            this.scissor = scissor;
            this.rendering3D = rendering3D;
        }

        static GuiAtlasRenderState capture() {
            return new GuiAtlasRenderState(
                    RenderSystem.getProjectionMatrixBuffer(),
                    RenderSystem.getProjectionType(),
                    RenderSystem.getModelViewMatrixCopy(),
                    RenderSystem.getShaderLights(),
                    RenderSystem.getShaderFog(),
                    new ScissorState(RenderSystem.getScissorStateForRenderTypeDraws()),
                    RenderState.rendering3D
            );
        }

        void enterGuiPass() {
            RenderState.rendering3D = false;
            RenderSystem.getModelViewStack().identity();

            // GuiItemAtlas is normally prepared by vanilla after GameRenderer switches the
            // global fog UBO to FogMode.NONE. Calling the atlas from Combatant's world phase
            // without doing the same makes item/feature pipelines sample WORLD fog while
            // drawing into the off-screen atlas. That produces the intermittent grey/
            // "fogged" item sprites (especially on feature/glint paths).
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gameRenderer instanceof GameRendererAccessor accessor) {
                FogRenderer fogRenderer = accessor.combatant$getFogRenderer();
                if (fogRenderer != null) {
                    RenderSystem.setShaderFog(fogRenderer.getBuffer(FogRenderer.FogMode.NONE));
                }
            }
        }

        void restore() {
            // Restore the actual matrix value, not just stack depth. A nested feature pass is
            // allowed to touch the shared stack while GuiItemAtlas renders.
            RenderSystem.getModelViewStack().set(modelView);
            if (projection != null && projectionType != null) {
                RenderSystem.setProjectionMatrix(projection, projectionType);
            }
            RenderSystem.setShaderLights(shaderLights);
            RenderSystem.setShaderFog(shaderFog);
            RenderSystem.getScissorStateForRenderTypeDraws().setFrom(scissor);
            RenderState.rendering3D = rendering3D;
        }
    }

    private static final class WorldItemAtlasPage {
        GuiItemAtlas atlas;
        int slotTextureSize;
        int textureSize;
    }

    public record WorldItemRow(@Nullable Player player, ItemStack[] stacks, int seedBase) {
    }

    public record WorldItemSprite(GpuTextureView textureView,
                                  GpuSampler sampler,
                                  float u0,
                                  float v0,
                                  float u1,
                                  float v1) {
    }

    static float clampRoundedRadius(float radius, double w, double h) {
        return (float) Mth.clamp(radius, 0.0f, (float) Math.min(w, h) * 0.5f);
    }

    /**
     * Materializes the dedicated UI FeatureRenderDispatcher and GuiItemAtlas texture while the
     * client is already in a normal startup/reload phase. This removes the large GPU allocation
     * from the first screen that happens to render an item.
     */
    public static boolean prewarmUiItemAtlas() {
        if (!RenderSystem.isOnRenderThread()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.getWindow() == null || uiItemFrameOpen) return false;

        ensureItemAtlas(mc, getItemFeatureDispatcher(mc), new ObjectOpenHashSet<>());
        return itemAtlas != null;
    }

    /**
     * Incrementally renders a small slice of item models into the persistent UI atlas. The caller
     * controls slice size, so expensive model/feature preparation is spread over
     * ordinary client ticks instead of one first-open frame.
     */
    public static int prewarmUiItems(List<ItemStack> stacks, int startIndex, int maxItems) {
        if (!RenderSystem.isOnRenderThread() || stacks == null || stacks.isEmpty() || maxItems <= 0) return 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.getWindow() == null || uiItemFrameOpen) return 0;

        int start = Math.max(0, startIndex);
        if (start >= stacks.size()) return 0;
        int end = Math.min(stacks.size(), start + maxItems);
        ObjectArrayList<TrackingItemStackRenderState> states = new ObjectArrayList<>(end - start);
        ObjectOpenHashSet<Object> identities = new ObjectOpenHashSet<>();

        for (int i = start; i < end; i++) {
            ItemStack stack = stacks.get(i);
            if (stack == null || stack.isEmpty()) continue;

            TrackingItemStackRenderState state = new TrackingItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(
                    state,
                    stack,
                    ItemDisplayContext.GUI,
                    mc.level,
                    mc.player,
                    i
            );
            if (state.isEmpty()) continue;
            states.add(state);
            identities.add(state.getModelIdentity());
        }
        if (states.isEmpty() || identities.isEmpty()) return end - start;

        GuiItemAtlas atlas = null;
        GuiAtlasRenderState atlasState = GuiAtlasRenderState.capture();
        boolean frameTouched = false;
        try {
            atlas = ensureItemAtlas(mc, getItemFeatureDispatcher(mc), identities);
            atlasState.enterGuiPass();
            for (int i = 0; i < states.size(); i++) {
                atlas.getOrUpdate(states.get(i));
                frameTouched = true;
            }
        } catch (RuntimeException failure) {
            frameTouched = false;
            atlas = null;
            resetUiItemRenderer();
            throw failure;
        } finally {
            atlasState.restore();
            if (frameTouched && atlas != null) {
                atlas.endFrame();
                if (uiItemRenderBuffers != null) uiItemRenderBuffers.endFrame();
            }
        }
        return end - start;
    }

    /** Drop model/atlas objects that may reference resources replaced by a reload. */
    public static void onResourceReload() {
        if (!RenderSystem.isOnRenderThread()) return;
        resetUiItemRenderer();
        resetWorldItemRenderer();
    }

    /** Detaches both atlas domains before their owning backend is destroyed. */
    public static void releaseBackendResources(RenderResourceManager owner) {
        if (itemResourceOwner == null || itemResourceOwner != owner) return;
        resetUiItemRenderer();
        resetWorldItemRenderer();
        itemResourceOwner = null;
    }

    public static void init() {
        itemBlitMesh = createItemOverlayMesh(UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA, 1);
        itemDurabilityGlowMesh = createItemOverlayMesh(UiEffectPipelines.UI_ROUNDED_GLOW_BATCH, 1);
        itemDurabilityRoundedMesh = createItemOverlayMesh(UiGeometryPipelines.UI_ROUNDED_BATCH, 3);
        itemCooldownMesh = createItemOverlayMesh(UiGeometryPipelines.UI_COLORED, 1);
    }

    private static MeshBuilder createItemOverlayMesh(RenderPipeline pipeline, int quadsPerItem) {
        int quads = Math.max(1, ITEM_OVERLAY_PREALLOCATED_ITEMS * Math.max(1, quadsPerItem));
        return new MeshBuilder(pipeline.getVertexFormatBinding(0), pipeline.getPrimitiveTopology(), quads * 4, quads * 6);
    }

    private static MeshBuilder beginItemOverlayMesh(MeshBuilder mesh, int commandCount, int quadsPerCommand) {
        if (mesh.isBuilding()) {
            mesh.end();
        }

        int quads = Math.max(1, Math.max(ITEM_OVERLAY_PREALLOCATED_ITEMS, commandCount) * Math.max(1, quadsPerCommand));
        mesh.reserve(quads * 4, quads * 6);
        mesh.begin();
        return mesh;
    }

    private static MeshBuilder beginItemBlitMesh(int commandCount) {
        if (itemBlitMesh == null) {
            itemBlitMesh = createItemOverlayMesh(UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA, 1);
        }
        return beginItemOverlayMesh(itemBlitMesh, commandCount, 1);
    }

    private static MeshBuilder beginItemDurabilityGlowMesh(int commandCount) {
        if (itemDurabilityGlowMesh == null) {
            itemDurabilityGlowMesh = createItemOverlayMesh(UiEffectPipelines.UI_ROUNDED_GLOW_BATCH, 1);
        }
        return beginItemOverlayMesh(itemDurabilityGlowMesh, commandCount, 1);
    }

    private static MeshBuilder beginItemDurabilityRoundedMesh(int commandCount) {
        if (itemDurabilityRoundedMesh == null) {
            itemDurabilityRoundedMesh = createItemOverlayMesh(UiGeometryPipelines.UI_ROUNDED_BATCH, 3);
        }
        return beginItemOverlayMesh(itemDurabilityRoundedMesh, commandCount, 3);
    }

    private static MeshBuilder beginItemCooldownMesh(int commandCount) {
        if (itemCooldownMesh == null) {
            itemCooldownMesh = createItemOverlayMesh(UiGeometryPipelines.UI_COLORED, 1);
        }
        return beginItemOverlayMesh(itemCooldownMesh, commandCount, 1);
    }

    /**
     * Prepare all item models and GuiItemAtlas slots before ordered UI replay.
     *
     * <p>This mirrors vanilla GuiRenderer.prepareItemElements(): the atlas is an
     * offscreen preparation pass, not an ordered HUD draw. Keeping getOrUpdate() here prevents
     * its projection/lighting/render-target transitions from occurring between liquid-glass,
     * clipped and ordinary UI draws. The path is backend-agnostic; no GL/Vulkan state
     * probing or backend bypass is involved.</p>
     */
    static void prepareUiItems(List<ItemBatch> batches) {
        if (batches == null || batches.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null) return;

        uiNewPreparedCommands.clear();
        try {
            collectUiItemCommands(mc, batches);
            if (uiNewPreparedCommands.isEmpty() || uiModelIdentities.isEmpty()) return;

            GuiAtlasRenderState atlasState = GuiAtlasRenderState.capture();
            try {
                atlasState.enterGuiPass();
                GuiItemAtlas previousAtlas = itemAtlas;
                GuiItemAtlas atlas = ensureItemAtlas(mc, getItemFeatureDispatcher(mc), uiModelIdentities);
                uiItemFrameOpen = true;

                // A recreated atlas invalidates every earlier SlotView, including deferred batches.
                ObjectArrayList<ItemDrawCommand> commandsToUpdate = atlas != previousAtlas
                        ? uiPreparedCommands
                        : uiNewPreparedCommands;
                for (int i = 0, size = commandsToUpdate.size(); i < size; i++) {
                    ItemDrawCommand command = commandsToUpdate.get(i);
                    TrackingItemStackRenderState renderState = command.resolvedState;
                    if (renderState == null || renderState.isEmpty()) {
                        command.preparedSlot = null;
                        continue;
                    }
                    GuiItemAtlas.SlotView slot = atlas.getOrUpdate(renderState);
                    command.preparedSlot = slot != null && slot.textureView() != null ? slot : null;
                }
            } finally {
                atlasState.restore();
            }
        } catch (RuntimeException | Error failure) {
            try {
                resetUiItemRenderer();
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        } finally {
            uiNewPreparedCommands.clear();
        }
    }

    private static void collectUiItemCommands(Minecraft mc, List<ItemBatch> batches) {
        for (ItemBatch batch : batches) {
            if (batch == null || batch.isEmpty()) continue;

            for (ItemDrawCommand command : batch.commands) {
                if (command == null || command.stack.isEmpty() || !command.drawItem || command.alpha <= 0.001f) {
                    continue;
                }
                if (command.atlasPreparationRegistered) {
                    continue;
                }

                command.preparedSlot = null;
                ItemResolveKey key = new ItemResolveKey(command.player, command.stack, command.seed);
                TrackingItemStackRenderState renderState = uiResolvedStates.get(key);
                if (renderState == null) {
                    renderState = new TrackingItemStackRenderState();
                    mc.getItemModelResolver().updateForTopItem(
                            renderState,
                            command.stack,
                            ItemDisplayContext.GUI,
                            command.player != null ? command.player.level() : mc.level,
                            command.player,
                            command.seed
                    );
                    uiResolvedStates.put(key, renderState);
                }

                command.resolvedState = renderState;
                if (renderState.isEmpty()) continue;

                uiModelIdentities.add(renderState.getModelIdentity());
                uiPreparedCommands.add(command);
                command.atlasPreparationRegistered = true;
                uiNewPreparedCommands.add(command);
            }
        }
    }

    static int flush(ItemBatch batch) {
        return flush(batch, null);
    }

    static int flush(ItemBatch batch, @Nullable GpuTextureView replayTargetView) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || batch.isEmpty()) {
            return 0;
        }

        UiEffectChain effects = batch.effectChain;
        GpuTextureView uiUnderlayView = replayTargetView != null
                ? replayTargetView
                : UiBlurResources.activeUiUnderlayView();
        var target = mc.gameRenderer.mainRenderTarget();
        GpuTextureView color = target != null ? target.getColorTextureView() : null;
        if (!UiSceneResources.isLive(color)) return 0;
        uiUnderlayView = RhiColorReplay.distinctTarget(color, uiUnderlayView);
        GpuTextureView depth = target.getDepthTextureView();
        int width = mc.getWindow().getWidth(), height = mc.getWindow().getHeight();
        // Ordinary replay must not re-enter the global text queue or lose the explicit target.
        boolean preparedLabels = effects.active() || uiUnderlayView != null;
        try (UiPreparedGlyphs labels = preparedLabels && containsTextOverlays(batch)
                ? new UiPreparedGlyphs(batch.clipSnapshot, batch.scissorSnapshot, effects) : null) {
            if (effects.active()) {
                requireEffectTarget(color, width, height);
                if (uiUnderlayView != null) requireEffectTarget(uiUnderlayView, width, height);
            }
            validatePreparedItemSlots(batch, color, uiUnderlayView);
            if (labels != null) {
                // Materialize all runs before any part of this item batch is written.
                renderItemLabels(batch, labels);
                labels.validateTargets(color, uiUnderlayView, depth);
            }
            int drawCalls = 0;
            MeshBuilder itemMesh = null;
            GpuTextureView itemAtlasTextureView = null;
            GpuSampler itemSampler = null;
            for (ItemDrawCommand command : batch.commands) {
                GuiItemAtlas.SlotView slot = command.preparedSlot;
                if (slot == null || slot.textureView() == null || command.alpha <= 0.001f) continue;

                GpuTextureView slotView = slot.textureView();
                // All participating slot views were validated before the first batch write.
                if (itemMesh != null && itemAtlasTextureView != slotView) {
                    // UVs belong to their exact atlas view. Split only consecutive runs,
                    // never reorder overlapping translucent items by texture.
                    if (submitItemBlitMesh(mc, itemMesh, itemAtlasTextureView, itemSampler,
                            batch.clipSnapshot, batch.scissorSnapshot, uiUnderlayView, effects)) drawCalls++;
                    itemMesh = null;
                }
                if (itemMesh == null) {
                    itemMesh = beginItemBlitMesh(batch.commands.size());
                    if (itemSampler == null) itemSampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
                }
                itemAtlasTextureView = slotView;
                try (var ignoredWarp = RenderWarpStack.push(command.warp)) {
                    appendItemAtlasBlit(itemMesh, command, slot);
                }
            }

            if (submitItemBlitMesh(mc, itemMesh, itemAtlasTextureView, itemSampler,
                    batch.clipSnapshot, batch.scissorSnapshot, uiUnderlayView, effects)) {
                drawCalls++;
            }

            MeshBuilder durabilityGlowMesh = null;
            MeshBuilder durabilityRoundedMesh = null;
            MeshBuilder cooldownMesh = null;
            for (ItemDrawCommand command : batch.commands) {
                if (hasItemDurabilityBar(command)) {
                    if (durabilityGlowMesh == null) {
                        durabilityGlowMesh = beginItemDurabilityGlowMesh(batch.commands.size());
                    }
                    if (durabilityRoundedMesh == null) {
                        durabilityRoundedMesh = beginItemDurabilityRoundedMesh(batch.commands.size());
                    }
                    appendItemDurabilityBar(command, durabilityGlowMesh, durabilityRoundedMesh);
                }

                if (hasItemCooldownOverlay(mc, command)) {
                    if (cooldownMesh == null) {
                        cooldownMesh = beginItemCooldownMesh(batch.commands.size());
                    }
                    appendItemCooldownOverlayQuads(mc, command, cooldownMesh);
                }
            }

            if (submitItemOverlayMesh(mc, UiEffectPipelines.UI_ROUNDED_GLOW_BATCH,
                    durabilityGlowMesh, true, batch.clipSnapshot, batch.scissorSnapshot, uiUnderlayView, effects)) {
                drawCalls++;
            }
            if (submitItemOverlayMesh(mc, UiGeometryPipelines.UI_ROUNDED_BATCH,
                    durabilityRoundedMesh, true, batch.clipSnapshot, batch.scissorSnapshot, uiUnderlayView, effects)) {
                drawCalls++;
            }
            if (submitItemOverlayMesh(mc, UiGeometryPipelines.UI_COLORED,
                    cooldownMesh, false, batch.clipSnapshot, batch.scissorSnapshot, uiUnderlayView, effects)) {
                drawCalls++;
            }

            if (labels != null) {
                drawCalls += labels.draw(color, uiUnderlayView, depth, width, height);
            } else if (!preparedLabels) {
                renderItemLabels(batch, null);
            }
            return drawCalls;
        }
    }

    /** Missing slots retain their existing skip semantics; published slots must be usable. */
    private static void validatePreparedItemSlots(ItemBatch batch, GpuTextureView color,
                                                  @Nullable GpuTextureView replay) {
        for (ItemDrawCommand command : batch.commands) {
            GuiItemAtlas.SlotView slot = command.preparedSlot;
            if (slot == null || command.alpha <= 0.001f) continue;
            GpuTextureView view = slot.textureView();
            if (itemResourceOwner != CombatantRenderSystem.resources() || !uiItemFrameOpen
                    || !command.atlasPreparationRegistered || !UiNativeClip.singleSample(view)
                    || !UiSceneResources.canSample(color, view)
                    || (replay != null && !UiSceneResources.canSample(replay, view)))
                throw new IllegalStateException("Prepared item atlas slot is not valid for this batch");
        }
    }

    private static boolean containsTextOverlays(ItemBatch batch) {
        for (ItemDrawCommand command : batch.commands) {
            if (hasTextOverlays(command)) return true;
        }
        return false;
    }

    private static TextRenderer acquireLabelRenderer(@Nullable GlyphMeshSink sink) {
        TextRenderer renderer = TextRenderer.get();
        if (sink != null && renderer.isBuilding())
            throw new IllegalStateException("Cannot prepare item labels with an active text renderer");
        return renderer;
    }

    private static void beginLabelRenderer(TextRenderer renderer, float scale, @Nullable GlyphMeshSink sink) {
        if (sink == null) renderer.begin(scale, false, false);
        else renderer.beginGlyphs(scale, false, false, TextBackendPreference.AUTO, sink);
    }

    private static void renderItemLabels(ItemBatch batch, @Nullable GlyphMeshSink sink) {
        TextRenderer overlayTextRenderer = null;
        float overlayTextScale = Float.NaN;
        try {
            for (ItemDrawCommand command : batch.commands) {
                if (hasItemDurabilityText(command)) {
                    String durabilityText = getItemDurabilityText(command);
                    if (durabilityText != null && !durabilityText.isEmpty()) {
                        float textScale = Math.max(0.0001f, command.scaleX * 0.44f);
                        if (overlayTextRenderer == null) {
                            overlayTextRenderer = acquireLabelRenderer(sink);
                        }
                        if (!overlayTextRenderer.isBuilding() || Float.compare(overlayTextScale, textScale) != 0) {
                            if (overlayTextRenderer.isBuilding()) {
                                overlayTextRenderer.end();
                            }
                            beginLabelRenderer(overlayTextRenderer, textScale, sink);
                            overlayTextScale = textScale;
                        }

                        float textW = (float) overlayTextRenderer.getWidth(durabilityText, false);
                        float textX = command.x + (16.0f * command.scaleX - textW) * 0.5f;
                        float textY = command.y + 11.0f * command.scaleX;
                        overlayTextRenderer.render(durabilityText, textX, textY,
                                new RenderColor(multiplyAlpha(getItemDurabilityTextColor(command), command.alpha)), true);
                    }
                }

                String overlayText = getItemOverlayText(command);
                if (overlayText == null || overlayText.isEmpty()) {
                    continue;
                }

                float textScale = Math.max(0.0001f, command.scaleX * 0.5f);
                if (overlayTextRenderer == null) {
                    overlayTextRenderer = acquireLabelRenderer(sink);
                }
                if (!overlayTextRenderer.isBuilding() || Float.compare(overlayTextScale, textScale) != 0) {
                    if (overlayTextRenderer.isBuilding()) {
                        overlayTextRenderer.end();
                    }
                    beginLabelRenderer(overlayTextRenderer, textScale, sink);
                    overlayTextScale = textScale;
                }

                float textX = command.x + 19.0f * command.scaleX - 2.0f * command.scaleX
                        - (float) overlayTextRenderer.getWidth(overlayText, false);
                float textY = command.y + 9.0f * command.scaleX;
                overlayTextRenderer.render(overlayText, textX, textY,
                        new RenderColor(multiplyAlpha(CommonColors.WHITE, command.alpha)), true);
            }
        } finally {
            if (overlayTextRenderer != null && overlayTextRenderer.isBuilding()) {
                overlayTextRenderer.end();
            }
        }

    }

    private static WorldItemAtlasPage ensureWorldItemAtlas(Minecraft mc,
                                                           FeatureRenderDispatcher dispatcher,
                                                           ObjectOpenHashSet<Object> modelIdentities,
                                                           int pageIndex) {
        int guiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
        int slotTextureSize = Math.max(16, 16 * guiScale);
        int requiredTextureSize = GuiItemAtlas.computeTextureSizeFor(
                slotTextureSize,
                Math.max(ITEM_OVERLAY_PREALLOCATED_ITEMS, modelIdentities.size())
        );

        while (worldItemAtlases.size() <= pageIndex) {
            worldItemAtlases.add(new WorldItemAtlasPage());
        }

        WorldItemAtlasPage page = worldItemAtlases.get(pageIndex);
        boolean needsRecreate = page.atlas == null
                || page.slotTextureSize != slotTextureSize
                || page.textureSize < requiredTextureSize;

        if (!needsRecreate && !page.atlas.tryPrepareFor(modelIdentities)) {
            needsRecreate = true;
        }

        if (needsRecreate) {
            retireWorldAtlas(page);
            page.atlas = new GuiItemAtlas(dispatcher, requiredTextureSize, slotTextureSize);
            page.slotTextureSize = slotTextureSize;
            page.textureSize = requiredTextureSize;
        }

        return page;
    }

    private static GuiItemAtlas ensureItemAtlas(Minecraft mc,
                                               FeatureRenderDispatcher dispatcher,
                                               ObjectOpenHashSet<Object> modelIdentities) {
        int guiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
        int slotTextureSize = Math.max(16, 16 * guiScale);
        int requiredTextureSize = GuiItemAtlas.computeTextureSizeFor(
                slotTextureSize, Math.max(ITEM_OVERLAY_PREALLOCATED_ITEMS, modelIdentities.size()));

        if (itemAtlas != null
                && itemAtlasSlotTextureSize == slotTextureSize
                && itemAtlasTextureSize >= requiredTextureSize
                && !itemAtlas.tryPrepareFor(modelIdentities)) {
            closeItemAtlas();
        }

        if (itemAtlas == null || itemAtlasSlotTextureSize != slotTextureSize || itemAtlasTextureSize < requiredTextureSize) {
            closeItemAtlas();
            itemAtlas = new GuiItemAtlas(dispatcher, requiredTextureSize, slotTextureSize);
            itemAtlasSlotTextureSize = slotTextureSize;
            itemAtlasTextureSize = requiredTextureSize;
        }

        return itemAtlas;
    }

    private static void closeItemAtlas() {
        GuiItemAtlas retired = itemAtlas;
        itemAtlas = null;
        itemAtlasSlotTextureSize = 0;
        itemAtlasTextureSize = 0;
        if (retired != null) itemResourceOwner.retire(retired::close);
    }

    private static void retireWorldAtlas(WorldItemAtlasPage page) {
        GuiItemAtlas retired = page.atlas;
        page.atlas = null;
        page.slotTextureSize = 0;
        page.textureSize = 0;
        if (retired != null) itemResourceOwner.retire(retired::close);
    }

    private static RenderResourceManager itemResourceOwner() {
        if (itemResourceOwner == null) itemResourceOwner = CombatantRenderSystem.resources();
        return itemResourceOwner;
    }

    private static FeatureRenderDispatcher createItemFeatureDispatcher(Minecraft mc, RenderBuffers buffers) {
        return new FeatureRenderDispatcher(buffers, mc.getModelManager(), mc.getAtlasManager(),
                mc.font, mc.gameRenderer.gameRenderState());
    }

    private static FeatureRenderDispatcher getItemFeatureDispatcher(Minecraft mc) {
        if (uiItemFeatureDispatcher == null) {
            RenderResourceManager owner = itemResourceOwner();
            RenderBuffers buffers = new RenderBuffers(1);
            try {
                uiItemFeatureDispatcher = createItemFeatureDispatcher(mc, buffers);
                uiItemRenderBuffers = buffers;
            } catch (RuntimeException | Error failure) {
                owner.retire(buffers::close);
                throw failure;
            }
        }
        return uiItemFeatureDispatcher;
    }

    private static FeatureRenderDispatcher getWorldItemFeatureDispatcher(Minecraft mc) {
        if (worldItemFeatureDispatcher == null) {
            RenderResourceManager owner = itemResourceOwner();
            RenderBuffers buffers = new RenderBuffers(1);
            try {
                worldItemFeatureDispatcher = createItemFeatureDispatcher(mc, buffers);
                worldItemRenderBuffers = buffers;
            } catch (RuntimeException | Error failure) {
                owner.retire(buffers::close);
                throw failure;
            }
        }
        return worldItemFeatureDispatcher;
    }

    private static void resetWorldItemRenderer() {
        for (WorldItemAtlasPage page : worldItemAtlases) retireWorldAtlas(page);
        worldItemAtlases.clear();
        worldItemAtlasCursor = 0;
        worldItemFrameOpen = false;

        FeatureRenderDispatcher dispatcher = worldItemFeatureDispatcher;
        RenderBuffers buffers = worldItemRenderBuffers;
        worldItemFeatureDispatcher = null;
        worldItemRenderBuffers = null;
        if (dispatcher != null) itemResourceOwner.retire(dispatcher::close);
        if (buffers != null) itemResourceOwner.retire(buffers::close);
    }

    /** Finish vanilla's item-atlas resources at the real frame boundary, not per ordered batch. */
    public static void finishUiItemFrame() {
        for (int i = 0, size = uiPreparedCommands.size(); i < size; i++) {
            ItemDrawCommand command = uiPreparedCommands.get(i);
            if (command != null) {
                command.preparedSlot = null;
                command.atlasPreparationRegistered = false;
            }
        }
        uiResolvedStates.clear();
        uiPreparedCommands.clear();
        uiNewPreparedCommands.clear();
        uiModelIdentities.clear();
        if (uiItemFrameOpen) {
            if (itemAtlas != null) itemAtlas.endFrame();
            if (uiItemRenderBuffers != null) uiItemRenderBuffers.endFrame();
        }
        uiItemFrameOpen = false;
    }

    private static void resetUiItemRenderer() {
        uiItemFrameOpen = false;
        for (int i = 0, size = uiPreparedCommands.size(); i < size; i++) {
            ItemDrawCommand command = uiPreparedCommands.get(i);
            if (command != null) {
                command.preparedSlot = null;
                command.atlasPreparationRegistered = false;
            }
        }
        uiResolvedStates.clear();
        uiPreparedCommands.clear();
        uiNewPreparedCommands.clear();
        uiModelIdentities.clear();
        closeItemAtlas();
        FeatureRenderDispatcher dispatcher = uiItemFeatureDispatcher;
        RenderBuffers buffers = uiItemRenderBuffers;
        uiItemFeatureDispatcher = null;
        uiItemRenderBuffers = null;
        if (dispatcher != null) itemResourceOwner.retire(dispatcher::close);
        if (buffers != null) itemResourceOwner.retire(buffers::close);
    }

    private static boolean hasItemDurabilityBar(ItemDrawCommand command) {
        int overlayFlags = command.overlayFlags;
        return (overlayFlags & ITEM_OVERLAY_DURABILITY) != 0
                && (overlayFlags & ITEM_OVERLAY_DURABILITY_TEXT) == 0
                && isItemDurabilityOverlayVisible(command);
    }

    private static boolean hasItemDurabilityText(ItemDrawCommand command) {
        return (command.overlayFlags & ITEM_OVERLAY_DURABILITY_TEXT) != 0
                && isItemDurabilityOverlayVisible(command);
    }

    private static boolean isItemDurabilityOverlayVisible(ItemDrawCommand command) {
        ItemStack stack = command.stack;
        if (stack == null || stack.isEmpty() || !stack.isDamageableItem() || !stack.isBarVisible()) {
            return false;
        }
        int threshold = Mth.clamp(command.durabilityThresholdPercent, 0, 100);
        return durabilityPercentInt(stack) <= threshold;
    }

    private static boolean hasItemCooldownOverlay(Minecraft mc, ItemDrawCommand command) {
        if ((command.overlayFlags & ITEM_OVERLAY_COOLDOWN) == 0) {
            return false;
        }
        LocalPlayer player = mc.player;
        float progress = player == null
                ? 0.0f
                : player.getCooldowns().getCooldownPercent(command.stack, mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        return progress > 0.0f;
    }

    private static void appendItemDurabilityBar(ItemDrawCommand command, MeshBuilder glowMesh, MeshBuilder roundedMesh) {
        ItemStack stack = command.stack;
        float x = command.x;
        float y = command.y;
        float scale = command.scaleX;
        float barX = x + 2.0f * scale;
        float barY = y + 13.15f * scale;
        float barW = 13.0f * scale;
        float barH = Math.max(1.35f * scale, 1.0f);
        float radius = Math.max(0.85f * scale, barH * 0.5f);
        float pct = durabilityPercent(stack);
        float fillW = Mth.clamp(barW * pct, 0.0f, barW);
        if (fillW <= 0.01f) {
            return;
        }

        int base = ARGB.opaque(stack.getBarColor());
        int bright = adjustRgb(base, 1.18f);
        int deep = adjustRgb(base, 0.74f);
        int glow = multiplyAlpha(withAlpha(base, Mth.clamp(96 + Math.round((1.0f - pct) * 48.0f), 96, 144)), command.alpha);
        int innerGlow = multiplyAlpha(withAlpha(adjustRgb(base, 1.35f), 118), command.alpha);
        int trackTop = multiplyAlpha(ITEM_DURABILITY_TRACK_HIGHLIGHT, command.alpha);
        int trackBottom = multiplyAlpha(ITEM_DURABILITY_TRACK_COLOR, command.alpha);
        int brightAlpha = multiplyAlpha(bright, command.alpha);
        int deepAlpha = multiplyAlpha(deep, command.alpha);

        appendRoundedGlowQuad(glowMesh, barX, barY, fillW, barH, radius, Math.max(3.0f * scale, 2.0f), glow);
        appendRoundedRectQuad(roundedMesh, barX, barY, barW, barH,
                barX, barY, barW, barH,
                radius, trackTop, trackTop, trackBottom, trackBottom);
        appendRoundedRectQuad(roundedMesh, barX, barY, fillW, barH,
                barX, barY, barW, barH,
                radius, brightAlpha, brightAlpha, deepAlpha, deepAlpha);
        appendRoundedRectQuad(roundedMesh, barX, barY, Math.min(fillW, Math.max(1.2f * scale, fillW * 0.28f)), barH,
                barX, barY, barW, barH,
                radius, innerGlow, multiplyAlpha(withAlpha(innerGlow, 70), command.alpha), multiplyAlpha(withAlpha(innerGlow, 34), command.alpha), multiplyAlpha(withAlpha(innerGlow, 58), command.alpha));
    }

    private static void appendItemCooldownOverlayQuads(Minecraft mc, ItemDrawCommand command, MeshBuilder mesh) {
        if ((command.overlayFlags & ITEM_OVERLAY_COOLDOWN) == 0) {
            return;
        }
        LocalPlayer player = mc.player;
        float progress = player == null
                ? 0.0f
                : player.getCooldowns().getCooldownPercent(command.stack, mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (progress > 0.0f) {
            float scale = command.scaleX;
            float top = command.y + Mth.floor(16.0f * (1.0f - progress)) * scale;
            float height = Mth.ceil(16.0f * progress) * scale;
            appendQuad(mesh, command.x, top, 16.0f * scale, height, multiplyAlpha(Integer.MAX_VALUE, command.alpha));
        }
    }

    private static @Nullable String getItemOverlayText(ItemStack stack, int overlayFlags, @Nullable String stackCountText) {
        if (stack == null || stack.isEmpty()) return null;
        if ((overlayFlags & ITEM_OVERLAY_COUNT) != 0 && (stack.getCount() != 1 || stackCountText != null)) {
            return stackCountText == null ? String.valueOf(stack.getCount()) : stackCountText;
        }
        return null;
    }

    /** Actual label visibility, including count-one and durability threshold semantics. */
    private static boolean hasTextOverlays(ItemDrawCommand command) {
        String count = getItemOverlayText(command);
        return hasItemDurabilityText(command) || (count != null && !count.isEmpty());
    }

    private static @Nullable String getItemOverlayText(ItemDrawCommand command) {
        return getItemOverlayText(command.stack, command.overlayFlags, command.stackCountText);
    }

    private static @Nullable String getItemDurabilityText(ItemDrawCommand command) {
        if (!hasItemDurabilityText(command)) {
            return null;
        }
        return durabilityPercentInt(command.stack) + "%";
    }

    private static int getItemDurabilityTextColor(ItemDrawCommand command) {
        int pct = durabilityPercentInt(command.stack);
        int threshold = Mth.clamp(command.durabilityTextColorThresholdPercent, 0, 100);
        if (pct <= threshold) {
            return ARGB.opaque(command.stack.getBarColor());
        }
        return CommonColors.WHITE;
    }

    private static boolean submitItemBlitMesh(Minecraft mc,
                                              @Nullable MeshBuilder mesh,
                                              @Nullable GpuTextureView atlasTextureView,
                                              @Nullable GpuSampler sampler,
                                              UiClipSnapshot clipSnapshot,
                                              UiScissorSnapshot scissorSnapshot,
                                              @Nullable GpuTextureView uiUnderlayView, UiEffectChain effects) {
        return UiPreparedContent.drawPremultiplied(mesh,
                mc.gameRenderer.mainRenderTarget().getColorTextureView(), uiUnderlayView,
                atlasTextureView, sampler, clipSnapshot, scissorSnapshot, effects,
                mc.getWindow().getWidth(), mc.getWindow().getHeight());
    }

    private static void appendItemAtlasBlit(MeshBuilder mesh, ItemDrawCommand command, GuiItemAtlas.SlotView slot) {
        mesh.ensureQuadCapacity();

        double x0;
        double y0;
        double x1;
        double y1;
        double x2;
        double y2;
        double x3;
        double y3;

        if (command.pivoted) {
            x0 = transformItemX(command, 0.0f);
            y0 = transformItemY(command, 0.0f);
            x1 = transformItemX(command, 0.0f);
            y1 = transformItemY(command, 16.0f);
            x2 = transformItemX(command, 16.0f);
            y2 = transformItemY(command, 16.0f);
            x3 = transformItemX(command, 16.0f);
            y3 = transformItemY(command, 0.0f);
        } else {
            x0 = command.x;
            y0 = command.y;
            x1 = command.x;
            y1 = command.y + 16.0f * command.scaleY;
            x2 = command.x + 16.0f * command.scaleX;
            y2 = command.y + 16.0f * command.scaleY;
            x3 = command.x + 16.0f * command.scaleX;
            y3 = command.y;
        }

        int alpha = Mth.clamp(Math.round(command.alpha * 255.0f), 0, 255);
        int i1 = mesh.vec2(x0, y0).raw2(slot.u0(), slot.v0()).color(alpha, alpha, alpha, alpha).next();
        int i2 = mesh.vec2(x1, y1).raw2(slot.u0(), slot.v1()).color(alpha, alpha, alpha, alpha).next();
        int i3 = mesh.vec2(x2, y2).raw2(slot.u1(), slot.v1()).color(alpha, alpha, alpha, alpha).next();
        int i4 = mesh.vec2(x3, y3).raw2(slot.u1(), slot.v0()).color(alpha, alpha, alpha, alpha).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static double transformItemX(ItemDrawCommand command, float localX) {
        return command.x + command.pivotX + (localX - command.pivotX) * command.scaleX;
    }

    private static double transformItemY(ItemDrawCommand command, float localY) {
        return command.y + command.pivotY + (localY - command.pivotY) * command.scaleY;
    }

    private static boolean submitItemOverlayMesh(Minecraft mc,
                                                 RenderPipeline pipeline,
                                                 @Nullable MeshBuilder mesh,
                                                 boolean uiBatchUniform,
                                                 UiClipSnapshot clipSnapshot,
                                                 UiScissorSnapshot scissorSnapshot,
                                                 @Nullable GpuTextureView uiUnderlayView, UiEffectChain effects) {
        if (mesh == null) {
            return false;
        }
        if (mesh.isBuilding()) {
            mesh.end();
        }
        if (mesh.getIndicesCount() <= 0) {
            return false;
        }

        UiClipSnapshot clip = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        GpuTextureView mainView = mc.gameRenderer.mainRenderTarget().getColorTextureView();
        if (!UiSceneResources.isLive(mainView)) return false;
        uiUnderlayView = RhiColorReplay.distinctTarget(mainView, uiUnderlayView);
        if (clip.usesAnalyticPipeline()) {
            if (UiNativeClip.drawItemOverlay(CombatantRenderSystem.rhi(), pipeline, mesh,
                    mainView, uiUnderlayView, clip, scissorSnapshot, effects)) return true;
            pipeline = itemOverlayClipPipeline(pipeline);
            uiBatchUniform = true;
        }
        MeshRenderer renderer = MeshRenderer.begin()
                .attachments(mainView, null)
                .pipeline(pipeline)
                .mesh(mesh);
        if (uiBatchUniform) {
            UIBatchUniforms.update(mc.getWindow().getWidth(), mc.getWindow().getHeight());
            renderer.uniform("UIBatch", UIBatchUniforms.get());
        }
        if (clip.usesAnalyticPipeline()) renderer.analyticClip(clip);
        if (effects.active() || uiUnderlayView != null) {
            return UiPreparedContent.submitOrdered(renderer, uiUnderlayView, effects,
                    mc.getWindow().getWidth(), mc.getWindow().getHeight());
        }
        UiPassExecutor.invalidateCapturedWrite(mainView);
        renderer.end();
        return true;
    }

    private static void requireEffectTarget(GpuTextureView target, int width, int height) {
        if (!UiNativeClip.singleSample(target) || target.texture().getFormat() != GpuFormat.RGBA8_UNORM
                || width <= 0 || height <= 0 || target.getWidth(0) != width || target.getHeight(0) != height)
            throw new IllegalStateException("Item surface response requires a full-size single-sample RGBA8 target");
    }

    private static RenderPipeline itemOverlayClipPipeline(RenderPipeline pipeline) {
        if (pipeline == UiEffectPipelines.UI_ROUNDED_GLOW_BATCH) return UiEffectPipelines.UI_ROUNDED_GLOW_BATCH_ANALYTIC_CLIP;
        if (pipeline == UiGeometryPipelines.UI_ROUNDED_BATCH) return UiGeometryPipelines.UI_ROUNDED_BATCH_ANALYTIC_CLIP;
        if (pipeline == UiGeometryPipelines.UI_COLORED) return UiGeometryPipelines.UI_COLORED_ANALYTIC_CLIP;
        throw new IllegalArgumentException("Item overlay has no analytic clip variant: " + pipeline.getLocation());
    }

    private static void appendRoundedRectQuad(MeshBuilder mesh,
                                              double x,
                                              double y,
                                              double w,
                                              double h,
                                              double maskX,
                                              double maskY,
                                              double maskW,
                                              double maskH,
                                              float radius,
                                              int cTopLeft,
                                              int cTopRight,
                                              int cBottomRight,
                                              int cBottomLeft) {
        if (w <= 0.0 || h <= 0.0 || maskW <= 0.0 || maskH <= 0.0) {
            return;
        }
        mesh.ensureQuadCapacity();

        int tlA = (cTopLeft >>> 24) & 0xFF;
        int tlR = (cTopLeft >>> 16) & 0xFF;
        int tlG = (cTopLeft >>> 8) & 0xFF;
        int tlB = cTopLeft & 0xFF;
        int trA = (cTopRight >>> 24) & 0xFF;
        int trR = (cTopRight >>> 16) & 0xFF;
        int trG = (cTopRight >>> 8) & 0xFF;
        int trB = cTopRight & 0xFF;
        int brA = (cBottomRight >>> 24) & 0xFF;
        int brR = (cBottomRight >>> 16) & 0xFF;
        int brG = (cBottomRight >>> 8) & 0xFF;
        int brB = cBottomRight & 0xFF;
        int blA = (cBottomLeft >>> 24) & 0xFF;
        int blR = (cBottomLeft >>> 16) & 0xFF;
        int blG = (cBottomLeft >>> 8) & 0xFF;
        int blB = cBottomLeft & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, maskW, maskH);

        int i1 = mesh.vec2(x, y).local2(x, y).color(tlR, tlG, tlB, tlA).vec4(maskX, maskY, maskW, maskH).vec4(clampedRadius, 0.0f, 0.0f, 0.0f).next();
        int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(blR, blG, blB, blA).vec4(maskX, maskY, maskW, maskH).vec4(clampedRadius, 0.0f, 0.0f, 0.0f).next();
        int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(brR, brG, brB, brA).vec4(maskX, maskY, maskW, maskH).vec4(clampedRadius, 0.0f, 0.0f, 0.0f).next();
        int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(trR, trG, trB, trA).vec4(maskX, maskY, maskW, maskH).vec4(clampedRadius, 0.0f, 0.0f, 0.0f).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static void appendRoundedGlowQuad(MeshBuilder mesh,
                                              double x,
                                              double y,
                                              double w,
                                              double h,
                                              float radius,
                                              float glow,
                                              int argb) {
        if (w <= 0.0 || h <= 0.0 || glow <= 0.0f) {
            return;
        }
        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);

        double gx = x - glow;
        double gy = y - glow;
        double gw = w + glow * 2.0;
        double gh = h + glow * 2.0;

        int i1 = mesh.vec2(gx, gy).local2(gx, gy).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, glow, 0f).next();
        int i2 = mesh.vec2(gx, gy + gh).local2(gx, gy + gh).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, glow, 0f).next();
        int i3 = mesh.vec2(gx + gw, gy + gh).local2(gx + gw, gy + gh).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, glow, 0f).next();
        int i4 = mesh.vec2(gx + gw, gy).local2(gx + gw, gy).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, glow, 0f).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static float durabilityPercent(ItemStack stack) {
        int max = stack.getMaxDamage();
        if (max <= 0) {
            return 1.0f;
        }
        return Mth.clamp((max - stack.getDamageValue()) / (float) max, 0.0f, 1.0f);
    }

    private static int durabilityPercentInt(ItemStack stack) {
        return Math.round(durabilityPercent(stack) * 100.0f);
    }

    private static int withAlpha(int argb, int alpha) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    private static int multiplyAlpha(int argb, float alphaFactor) {
        int alpha = (argb >>> 24) & 0xFF;
        return withAlpha(argb, Math.round(alpha * Mth.clamp(alphaFactor, 0.0f, 1.0f)));
    }

    private static int adjustRgb(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Mth.clamp(Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void appendQuad(MeshBuilder mesh, double x, double y, double width, double height, int argb) {
        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int i1 = mesh.vec2(x, y).color(r, g, b, a).next();
        int i2 = mesh.vec2(x, y + height).color(r, g, b, a).next();
        int i3 = mesh.vec2(x + width, y + height).color(r, g, b, a).next();
        int i4 = mesh.vec2(x + width, y).color(r, g, b, a).next();
        mesh.quad(i1, i2, i3, i4);
    }

}
