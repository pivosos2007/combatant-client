/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.SoundObservedEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.MatteHudStyle;
import combatant.client.render.helpers.ScreenProjection;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(id = "soundesp", displayName = "SoundESP", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.soundesp.description")
@HudPlacement(HudAnchor.FIRST)
public class SoundESP extends Module implements HudRenderContributions.Contributor {
    private static final String SETTING_NAME_MODE = "name_mode";
    private static final String SETTING_MAX_DISTANCE = "max_distance";
    private static final String SETTING_LIFETIME_MS = "lifetime_ms";
    private static final String SETTING_COLOR = "color";
    private static final double PAD_X = 3.25;
    private static final double PAD_Y = 1.15;
    private static final double LABEL_Y_OFFSET = 4.25;
    private static final double TEXT_SCALE = 0.74;
    private static final int MAX_SOUNDS = 256;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_NAME_MODE) private final ModeValue nameMode = new ModeValue("soundEspNameMode", "Technical", "Technical", "Localized");
    @SettingId(SETTING_MAX_DISTANCE) private final NumberValue<Integer> maxDistance =
            new NumberValue<Integer>("soundEspMaxDistance", 64, 4, 256);
    @SettingId(SETTING_LIFETIME_MS) private final NumberValue<Integer> lifetimeMs =
            new NumberValue<Integer>("soundEspLifetimeMs", 2000, 200, 10000);
    @SettingId(SETTING_COLOR) private final RGBAColorValue color =
            new RGBAColorValue("soundEspColor", "#FFFFFFFF");

    private final List<SoundPing> sounds = new ArrayList<>();
    private final Object soundLock = new Object();
    private final List<SoundPing> snapshotScratch = new ArrayList<>();
    private final List<SoundLabel> labelsScratch = new ArrayList<>();
    private final double[] screenScratch = new double[3];
    private final RenderColor labelColorScratch = new RenderColor(0xFFFFFFFF);

    static final class Alpha {
        private static final long FADE_IN_MS = 160L;
        private static final long FADE_OUT_MS = 360L;

        private Alpha() {
        }

        static float compute(long ageMs, int lifetimeMs) {
            float in = FADE_IN_MS <= 0L ? 1.0f : clamp01(ageMs / (float) FADE_IN_MS);
            float out = FADE_OUT_MS <= 0L ? 1.0f : clamp01((lifetimeMs - ageMs) / (float) FADE_OUT_MS);
            return easeOutCubic(Math.min(in, out));
        }

        private static float easeOutCubic(float t) {
            float p = clamp01(t);
            float inv = 1.0f - p;
            return 1.0f - inv * inv * inv;
        }

        private static float clamp01(float value) {
            if (value < 0.0f) return 0.0f;
            if (value > 1.0f) return 1.0f;
            return value;
        }
    }

    @EventHandler
    private void onSoundObserved(SoundObservedEvent event) {
        handleSound(event.getSoundId(), event.getPosition());
    }

    public void handleSound(Identifier id, Vec3 pos) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        if (id == null || pos == null) return;
        long now = System.currentTimeMillis();
        int lifetime = Math.max(1, lifetimeMs.get());
        synchronized (soundLock) {
            pruneExpiredLocked(now, lifetime);
            if (sounds.size() >= MAX_SOUNDS) {
                sounds.subList(0, sounds.size() - MAX_SOUNDS + 1).clear();
            }
            sounds.add(new SoundPing(id, pos, now));
        }
    }

    private void pruneExpiredLocked(long now, int lifetime) {
        int size = sounds.size();
        int write = 0;
        for (int i = 0; i < size; i++) {
            SoundPing ping = sounds.get(i);
            long age = now - ping.timestampMs();
            if (age > lifetime) continue;
            if (write != i) sounds.set(write, ping);
            write++;
        }
        while (sounds.size() > write) {
            sounds.remove(sounds.size() - 1);
        }
    }

    @Override
    public void onEnable() {
        clearSounds();
    }

    @Override
    public void onDisable() {
        clearSounds();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        // Pings are world positions; never carry them into a new level or server.
        clearSounds();
    }

    private void clearSounds() {
        synchronized (soundLock) {
            sounds.clear();
        }
        clearRenderScratch();
    }

    private void clearRenderScratch() {
        snapshotScratch.clear();
        // Labels are filled from index zero and released after every draw, including early exits.
        for (int i = 0; i < labelsScratch.size(); i++) {
            SoundLabel label = labelsScratch.get(i);
            if (label.text == null) break;
            label.text = null;
        }
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        try {
            renderSounds(renderer, textRenderer);
        } finally {
            clearRenderScratch();
        }
    }

    private void renderSounds(UiDrawContext renderer, TextRenderer textRenderer) {
        long now = System.currentTimeMillis();
        int lifetime = Math.max(1, lifetimeMs.get());
        List<SoundPing> snapshot = snapshotScratch;
        double maxDistSq = (double) maxDistance.get() * maxDistance.get();

        synchronized (soundLock) {
            if (sounds.isEmpty()) return;
            if (mc.gameRenderer == null || mc.gameRenderer.mainCamera() == null) return;
            Vec3 camPos = mc.gameRenderer.mainCamera().position();
            pruneExpiredLocked(now, lifetime);
            for (int i = sounds.size() - 1; i >= 0; i--) {
                SoundPing ping = sounds.get(i);
                if (camPos.distanceToSqr(ping.pos()) > maxDistSq) {
                    continue;
                }
                snapshot.add(ping);
            }
        }
        if (snapshot.isEmpty()) return;

        boolean measureStarted = false;
        if (!textRenderer.isBuilding()) {
            textRenderer.begin(TEXT_SCALE, true, false);
            measureStarted = true;
        }

        List<SoundLabel> labels = labelsScratch;
        int labelCount = 0;
        try {
            double textHeight = Math.max(0.0, textRenderer.getHeight(false));
            for (SoundPing ping : snapshot) {
                if (!ScreenProjection.project(ping.pos().x, ping.pos().y, ping.pos().z, screenScratch)) continue;

                String text = RuntimeTextLayout.singleLine(resolveName(ping));
                if (text.isBlank()) continue;

                long age = now - ping.timestampMs();
                float alpha = Alpha.compute(age, lifetime);
                if (alpha <= 0.001f) continue;

                double textWidth = Math.max(0.0, textRenderer.getWidth(text, false));
                double width = textWidth + PAD_X * 2.0;
                double height = textHeight + PAD_Y * 2.0;
                double x = Math.floor(screenScratch[0] - width * 0.5 + 0.5);
                double y = Math.floor(screenScratch[1] - height - LABEL_Y_OFFSET + 0.5);
                double textX = x + PAD_X;
                double textY = y + (height - textHeight) * 0.5;
                if (labelCount < labels.size()) {
                    labels.get(labelCount).set(text, x, y, width, height, textX, textY, alpha);
                } else {
                    labels.add(new SoundLabel(text, x, y, width, height, textX, textY, alpha));
                }
                labelCount++;
            }
        } finally {
            if (measureStarted) {
                textRenderer.end();
            }
        }
        if (labelCount == 0) return;

        int baseTextColor = color.getArgb();
        for (int i = 0; i < labelCount; i++) {
            SoundLabel label = labels.get(i);
            MatteHudStyle.drawEspMattePlate(
                    renderer,
                    label.x,
                    label.y,
                    label.width,
                    label.height,
                    3.6f,
                    label.alpha
            );
        }

        boolean renderStarted = false;
        if (!textRenderer.isBuilding()) {
            textRenderer.begin(TEXT_SCALE);
            renderStarted = true;
        }
        try {
            RenderColor labelColor = labelColorScratch;
            for (int i = 0; i < labelCount; i++) {
                SoundLabel label = labels.get(i);
                int argb = MatteHudStyle.scaleAlpha(baseTextColor, label.alpha);
                labelColor.r = (argb >>> 16) & 0xFF;
                labelColor.g = (argb >>> 8) & 0xFF;
                labelColor.b = argb & 0xFF;
                labelColor.a = (argb >>> 24) & 0xFF;
                textRenderer.render(label.text, label.textX, label.textY, labelColor, false);
            }
        } finally {
            if (renderStarted) {
                textRenderer.end();
            }
        }
    }

    private String resolveName(SoundPing ping) {
        Identifier id = ping.id();
        if (id == null) return "";
        if ("Localized".equals(nameMode.get())) {
            String key = ping.localizedKey();
            String translated = I18n.get(key);
            if (!translated.equals(key)) return translated;
        }
        return ping.technicalName();
    }

    private static final class SoundPing {
        private final Identifier id;
        private final Vec3 pos;
        private final long timestampMs;
        private String localizedKey;
        private String technicalName;

        private SoundPing(Identifier id, Vec3 pos, long timestampMs) {
            this.id = id;
            this.pos = pos;
            this.timestampMs = timestampMs;
        }

        Identifier id() {
            return id;
        }

        Vec3 pos() {
            return pos;
        }

        long timestampMs() {
            return timestampMs;
        }

        String localizedKey() {
            if (localizedKey == null) {
                localizedKey = "subtitles." + id.getPath();
            }
            return localizedKey;
        }

        String technicalName() {
            if (technicalName == null) {
                technicalName = id.toString();
            }
            return technicalName;
        }
    }

    private static final class SoundLabel {
        private String text;
        private double x;
        private double y;
        private double width;
        private double height;
        private double textX;
        private double textY;
        private float alpha;

        private SoundLabel(String text, double x, double y, double width, double height,
                           double textX, double textY, float alpha) {
            set(text, x, y, width, height, textX, textY, alpha);
        }

        private void set(String text, double x, double y, double width, double height,
                         double textX, double textY, float alpha) {
            this.text = text;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.textX = textX;
            this.textY = textY;
            this.alpha = alpha;
        }
    }
}
