/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.common.CommonSettingSchemas;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.WorldPhase;
import combatant.client.features.module.modules.visuals.lootview.LootShapeCache;
import combatant.client.features.module.modules.visuals.lootview.LootSilhouette;
import combatant.client.features.module.modules.visuals.lootview.LootViewCapture;
import combatant.client.features.module.modules.visuals.lootview.LootViewPipelines;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.math.RenderMath;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.profiler.TracyProfiler;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.item.RarityColorUtil;
import combatant.client.util.resources.asset.AssetLoad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@ModuleInfo(id = "lootview", displayName = "LootView", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.lootview.description")
public final class LootView extends Module {
    private static final int MAX_TRACKED = 512;
    private static final int MAX_RENDERED = 128;
    private static final int SIDES = 8;
    private static final float[] COS = new float[SIDES];
    private static final float[] SIN = new float[SIDES];
    static {
        for (int i = 0; i < SIDES; i++) {
            double angle = Math.PI * 2 * i / SIDES;
            COS[i] = (float) Math.cos(angle);
            SIN[i] = (float) Math.sin(angle);
        }
    }

    private enum Density { LOW, MEDIUM, HIGH }

    private final NumberValue<Integer> distance = numCommon("lootViewDistance", "max_distance",
            CommonSettingSchemas.ESP_MAX_DISTANCE, 32, 8, 64);
    private final NumberValue<Float> needleHeight = num("lootViewNeedleHeight", "needle_height", 1f, 0.4f, 1.6f);
    private final NumberValue<Float> scale = numCommon("lootViewScale", "scale",
            CommonSettingSchemas.RENDER_SCALE, 1f, 0.5f, 1.5f);
    private final EnumValue<Density> density = enumSetting("lootViewDensity", "density", Density.MEDIUM);
    private final BooleanValue depthTest = boolCommon("lootViewDepthTest", "depth_test",
            CommonSettingSchemas.RENDER_DEPTH_TEST, true);

    private final Minecraft mc = Minecraft.getInstance();
    private final LootShapeCache shapeCache = new LootShapeCache();
    private final Map<Integer, Entry> entries = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, LootView.Entry> eldest) {
            return size() > MAX_TRACKED;
        }
    };
    private final ArrayList<Entry> visible = new ArrayList<>(MAX_TRACKED);
    private ClientLevel world;

    @Override
    public WorldPhase getWorldPhase() {
        return WorldPhase.END_MAIN;
    }

    public boolean shouldCapture(double x, double y, double z) {
        if (mc.level == null || mc.player == null || mc.gameRenderer == null) return false;
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        double range = distance.get() + 2.0;
        double dx = camera.x - x, dy = camera.y - y, dz = camera.z - z;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    public void capture(LootViewCapture.Source source, Set<TextureAtlasSprite> sprites) {
        if (!isEnabled() || mc.level == null) return;
        syncWorld();
        if (sprites.isEmpty()) {
            entries.remove(source.id());
            return;
        }
        Entry entry = entries.get(source.id());
        if (entry != null && entry.uuid.equals(source.uuid()) && entry.item == source.item()
                && entry.sprites.equals(sprites)) return;
        try (TracyProfiler.Scope ignored = TracyProfiler.beginZone("lootview:shape_capture")) {
            entries.put(source.id(), new Entry(source.id(), source.uuid(), source.item(),
                    Set.copyOf(sprites), shapeCache.get(sprites)));
        }
    }

    @Override
    public void onTick() {
        syncWorld();
        if (world == null) return;
        entries.values().removeIf(entry -> !(world.getEntity(entry.id) instanceof ItemEntity item)
                || item.isRemoved() || !entry.uuid.equals(item.getUUID()));
    }

    @Override
    public void onDisable() {
        clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clear();
    }

    @AssetLoad
    public static void onResourceReload() {
        LootView module = Modules.get(LootView.class);
        if (module != null) module.clear();
    }

    private void syncWorld() {
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
    }

    private void clear() {
        visible.clear();
        entries.clear();
        shapeCache.clear();
        world = null;
    }

    @Override
    public void onRenderWorldEngine(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        syncWorld();
        if (entries.isEmpty()) return;
        boolean useDepth = depthTest.get();
        Renderer3D target = useDepth ? depthRenderer : renderer;
        if (target == null) return;
        Vec3 camera = RenderState.cameraPos;
        float range = distance.get();
        float height = needleHeight.get();
        float silhouetteScale = scale.get();
        int densityIndex = density.get().ordinal();
        visible.clear();
        try {
            for (Entry entry : entries.values()) {
                if (!(world.getEntity(entry.id) instanceof ItemEntity item) || item.isRemoved()
                        || !entry.uuid.equals(item.getUUID()) || item.getItem().isEmpty()
                        || entry.item != item.getItem().getItem()) continue;
                if (entry.shapes.at(densityIndex).size() == 0) continue;
                Vec3 pos = RenderMath.getLerpedPos(item, tickDelta);
                double distanceSquared = camera.distanceToSqr(pos);
                if (distanceSquared >= range * range) continue;
                double radius = 0.55 * silhouetteScale + Math.sqrt(distanceSquared) * 0.004;
                if (!Renderer3D.Culling.isInFrustum(new AABB(pos.x - radius, pos.y - 0.05, pos.z - radius,
                        pos.x + radius, pos.y + height * 2.0 + 0.1, pos.z + radius))) continue;
                entry.position = pos;
                entry.distanceSquared = distanceSquared;
                visible.add(entry);
            }
            if (visible.isEmpty()) return;
            visible.sort(Comparator.comparingDouble(e -> e.distanceSquared));
            int count = Math.min(visible.size(), MAX_RENDERED);
            MeshBuilder mesh = useDepth
                    ? target.batch(WorldRenderPipelines.WORLD_COLORED_ADDITIVE_DEPTH, Renderer3D.DepthMode.MAIN)
                    : target.batch(LootViewPipelines.ADDITIVE_NO_DEPTH, Renderer3D.DepthMode.NONE);
            if (mesh == null) return;
            WorldTweaks tweaks = Modules.get(WorldTweaks.class);
            boolean itemPhysics = tweaks != null && tweaks.isItemPhysicsEnabled();
            double time = (world.getGameTime() + (double) tickDelta) * 0.05;
            for (int i = count - 1; i >= 0; i--) {
                Entry entry = visible.get(i);
                if (!(world.getEntity(entry.id) instanceof ItemEntity item)) continue;
                float fade = Mth.clamp((range - (float) Math.sqrt(entry.distanceSquared)) / (range * 0.2f), 0f, 1f);
                float appear = LootSilhouette.appearance(item.tickCount + tickDelta);
                if (fade <= 0f || appear <= 0f) continue;
                float[] color = RarityColorUtil.INSTANCE.getRarityColor(item.getItem());
                renderNeedles(mesh, entry.shapes.at(densityIndex), entry.position, entry.id, time,
                        height * 1.2f * appear, silhouetteScale * (0.4f + 0.6f * appear),
                        fade, (float) Math.sqrt(entry.distanceSquared), itemPhysics && item.onGround(), color);
            }
        } finally {
            visible.clear();
        }
    }

    private static void renderNeedles(MeshBuilder mesh, LootSilhouette shape, Vec3 pos, int seed,
                                      double time, float height, float scale, float fade, float distance,
                                      boolean itemPhysics, float[] color) {
        double y = pos.y + (itemPhysics ? 0.05 : 0.02);
        float width = Math.max(0.01275f * (1f + Math.min(distance / 16f, 4f) * 0.045f), distance * 0.0012f);
        for (int i = 0; i < shape.size(); i++) {
            LootSilhouette.Point point = shape.point(i);
            double period = 1.1 + 0.5 * LootSilhouette.noise(seed, i, 0);
            double phase = time / period + LootSilhouette.noise(seed, i, 1) * 4.0;
            double cycleStart = Math.floor(phase);
            int cycle = (int) (long) cycleStart;
            float pulse = LootSilhouette.pulse((float) (phase - cycleStart));
            if (pulse <= 0.015f) continue;
            double x = pos.x + point.x() * scale + (LootSilhouette.noise(seed ^ 0x127B, i, cycle) - 0.5f) * 0.175;
            double z = pos.z + point.z() * scale + (LootSilhouette.noise(seed ^ 0x354D, i, cycle) - 0.5f) * 0.175;
            float needleHeight = height * point.height() * (0.7f + 0.6f * LootSilhouette.noise(seed ^ 0x42FC, i, cycle)) * pulse;
            if (needleHeight <= 0.01f) continue;
            float alpha = 0.9f * pulse * fade * color[3];
            float baseRadius = 0.0414f * (0.4f + 0.6f * pulse);
            float spikeRadius = width * (0.5f + 0.5f * pulse);
            disc(mesh, x, y + 0.004, z, baseRadius, color, Math.min(1f, alpha * 1.25f), alpha * 0.3f);
            cone(mesh, x, y, z, spikeRadius, needleHeight, color, alpha, alpha * 0.2f, 0.45f);
            cone(mesh, x, y, z, spikeRadius * 2.8f, needleHeight * 0.92f, color, alpha * 0.16f, 0f, 0f);
        }
    }

    private static void disc(MeshBuilder mesh, double x, double y, double z, float radius,
                             float[] rgb, float centerAlpha, float edgeAlpha) {
        mesh.ensureCapacity(SIDES + 1, SIDES * 3);
        int center = vertex(mesh, x, y, z, rgb, centerAlpha, 0f);
        int first = mesh.vec3(x + radius * COS[0], y, z + radius * SIN[0])
                .color(rgb[0], rgb[1], rgb[2], edgeAlpha).next();
        int last = first;
        for (int i = 1; i < SIDES; i++) {
            int next = vertex(mesh, x + radius * COS[i], y, z + radius * SIN[i], rgb, edgeAlpha, 0f);
            mesh.triangle(center, last, next);
            last = next;
        }
        mesh.triangle(center, last, first);
    }

    private static void cone(MeshBuilder mesh, double x, double y, double z, float radius, float height,
                             float[] rgb, float baseAlpha, float tipAlpha, float tipWhite) {
        mesh.ensureCapacity(SIDES + 1, SIDES * 3);
        int tip = vertex(mesh, x, y + height, z, rgb, tipAlpha, tipWhite);
        int first = vertex(mesh, x + radius * COS[0], y, z + radius * SIN[0], rgb, baseAlpha, 0f);
        int last = first;
        for (int i = 1; i < SIDES; i++) {
            int next = vertex(mesh, x + radius * COS[i], y, z + radius * SIN[i], rgb, baseAlpha, 0f);
            mesh.triangle(last, next, tip);
            last = next;
        }
        mesh.triangle(last, first, tip);
    }

    private static int vertex(MeshBuilder mesh, double x, double y, double z, float[] rgb, float alpha, float white) {
        return mesh.vec3(x, y, z).color(rgb[0] + (1f - rgb[0]) * white,
                rgb[1] + (1f - rgb[1]) * white, rgb[2] + (1f - rgb[2]) * white, alpha).next();
    }

    private static final class Entry {
        private final int id;
        private final UUID uuid;
        private final Item item;
        private final Set<TextureAtlasSprite> sprites;
        private final LootShapeCache.Shapes shapes;
        private Vec3 position;
        private double distanceSquared;

        private Entry(int id, UUID uuid, Item item, Set<TextureAtlasSprite> sprites, LootShapeCache.Shapes shapes) {
            this.id = id;
            this.uuid = uuid;
            this.item = item;
            this.sprites = sprites;
            this.shapes = shapes;
        }
    }
}
