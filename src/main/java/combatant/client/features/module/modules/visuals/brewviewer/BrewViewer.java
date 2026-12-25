/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.brewviewer;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.theme.Theme;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.render.engine.text.WorldTextRenderer;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.engine.world.WorldBillboardRenderer;
import combatant.client.render.engine.world.WorldUiPresentationService;
import combatant.client.util.item.RarityColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

@ModuleInfo(id = "brewviewer", displayName = "BrewViewer", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.ESP, description = "module.brewviewer.description")
public final class BrewViewer extends Module implements WorldRenderContributions.Billboard {
    private static final double TAU = Math.PI * 2.0;
    private static final double RADIUS = 1.05;
    private static final WorldUiPresentationService.Policy PRESENTATION = WorldUiPresentationService.Policy.defaults();
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId private final NumberValue<Integer> maxDistance = new NumberValue<Integer>("max_distance", 6, 2, 12);
    @SettingId private final BooleanValue showResult = new BooleanValue("show_result", true);
    private final BrewStandCache cache = new BrewStandCache();
    private ClientLevel level;
    private LocalPlayer player;
    private BlockPos pendingPos;
    private BlockEntity pendingOwner;
    private long pendingAt;
    private boolean pendingAmbiguous;
    private BlockPos menuPos;
    private BlockEntity menuOwner;
    private BrewingStandMenu menu;
    private boolean contentReceived;
    private int dataMask;
    private BlockPos displayed;
    private BlockEntity displayedOwner;
    private float visibility;
    private float hold;
    private double orbit;

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @EventHandler
    private void onSend(PacketEvent.SendPost event) {
        if (!(event.getPacket() instanceof ServerboundUseItemOnPacket use)
                || !mc.isSameThread() || !syncContext() || mc.gui.screen() != null) return;
        BlockPos pos = use.hitResult().getBlockPos();
        BlockEntity owner = standAt(pos);
        if (owner == null || !pos.equals(aimedStand())) {
            if (pendingPos != null) pendingAmbiguous = true;
            return;
        }
        long now = System.nanoTime();
        if (pendingPos != null && BrewTiming.withinOpenWindow(pendingAt, now)) {
            if (!pos.equals(pendingPos) || owner != pendingOwner) pendingAmbiguous = true;
        } else {
            pendingPos = pos.immutable();
            pendingOwner = owner;
            pendingAmbiguous = false;
        }
        pendingAt = now;
    }

    @EventHandler
    private void onReceive(PacketEvent.ReceivePost event) {
        if (!syncContext()) return;
        if (event.getPacket() instanceof ClientboundOpenScreenPacket open) {
            clearMenu();
            if (!pendingAmbiguous && pendingPos != null && BrewTiming.withinOpenWindow(pendingAt, System.nanoTime())
                    && standAt(pendingPos) == pendingOwner && player.containerMenu instanceof BrewingStandMenu brewing
                    && brewing.containerId == open.getContainerId() && mc.gui.screen() instanceof BrewingStandScreen) {
                menu = brewing;
                menuPos = pendingPos;
                menuOwner = pendingOwner;
            }
            clearPending();
        } else if (event.getPacket() instanceof ClientboundContainerSetContentPacket content && liveMenu()
                && content.containerId() == menu.containerId && content.items().size() >= 5) {
            contentReceived = true;
            capture();
        } else if (event.getPacket() instanceof ClientboundContainerSetDataPacket data && liveMenu()
                && data.getContainerId() == menu.containerId) {
            if (data.getId() >= 0 && data.getId() < 4) dataMask |= 1 << data.getId();
            capture();
        } else if (event.getPacket() instanceof ClientboundContainerSetSlotPacket slot && liveMenu()
                && slot.getContainerId() == menu.containerId && slot.getSlot() >= 0 && slot.getSlot() < 5) {
            capture();
        } else if (event.getPacket() instanceof ClientboundUpdateRecipesPacket) {
            cache.invalidatePreviews();
        }
    }

    @Override
    public void onTick() {
        if (!syncContext()) return;
        if (pendingPos != null && !BrewTiming.withinOpenWindow(pendingAt, System.nanoTime())) clearPending();
        if (liveMenu()) capture();
        else clearMenu();
        cache.prune(level.getGameTime(), (pos, entry) -> standAt(pos) == entry.owner
                && (pos.equals(menuPos) || matchesBottles(level.getBlockState(pos), entry)));
    }

    private boolean liveMenu() {
        return menu != null && player.containerMenu == menu && mc.gui.screen() instanceof BrewingStandScreen
                && standAt(menuPos) == menuOwner;
    }

    private boolean readyMenu() {
        return liveMenu() && BrewTiming.ready(contentReceived, dataMask,
                menu.getBrewingTicks(), menu.getTotalBrewingTicks());
    }

    private void capture() {
        if (!readyMenu()) return;
        BrewStandCache.Entry entry = cache.observe(menuPos, menuOwner, menu, level.getGameTime());
        if (showResult.get() && entry.remaining > 0 && !entry.slots[3].isEmpty()) requestPreview(entry);
    }

    private void requestPreview(BrewStandCache.Entry entry) {
        var server = mc.getSingleplayerServer();
        if (entry.previewRequested || server == null) return;
        entry.previewRequested = true;
        long revision = entry.previewRevision;
        ClientLevel sourceLevel = level;
        BlockPos pos = menuPos;
        var dimension = level.dimension();
        ItemStack ingredient = entry.slots[3].copy();
        ItemStack[] bottles = {entry.slots[0].copy(), entry.slots[1].copy(), entry.slots[2].copy()};
        // The integrated recipe manager is confined to the server thread.
        server.execute(() -> {
            var serverLevel = server.getLevel(dimension);
            if (serverLevel == null) return;
            ItemStack[] results = new ItemStack[3];
            for (int i = 0; i < results.length; i++) {
                BrewingInput input = new BrewingInput(bottles[i], ingredient);
                results[i] = bottles[i].isEmpty() ? ItemStack.EMPTY : serverLevel.recipeAccess()
                        .getRecipeFor(RecipeType.BREWING, input, serverLevel)
                        .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
            }
            mc.execute(() -> {
                if (isEnabled() && mc.level == sourceLevel && level == sourceLevel
                        && mc.getSingleplayerServer() == server && cache.get(pos, entry.owner) == entry
                        && entry.previewRevision == revision) entry.preview = results;
            });
        });
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (renderer == null || !syncContext()) return;
        float dt = Math.max(0f, Math.min(0.1f, FastFps.frameTiming().visualDeltaSeconds(VisualSource.MONOTONIC)));
        BlockPos wanted = liveMenu() ? menuPos : mc.gui.screen() == null ? aimedStand() : null;
        if (wanted != null && Vec3.atCenterOf(wanted).distanceToSqr(mc.gameRenderer.mainCamera().position())
                > (double) maxDistance.get() * maxDistance.get()) wanted = null;
        if (displayed != null && standAt(displayed) != displayedOwner) {
            displayed = null;
            displayedOwner = null;
            visibility = 0f;
            hold = 0f;
        }
        if (wanted != null && wanted.equals(displayed)) hold = 0.25f;
        else hold = Math.max(0f, hold - dt);
        if (displayed == null || visibility <= 0f) {
            displayed = wanted;
            displayedOwner = wanted == null ? null : standAt(wanted);
            if (displayedOwner != null) hold = 0.25f;
        }
        boolean active = displayed != null && (displayed.equals(wanted) || (wanted == null && hold > 0f));
        visibility = ScalarInterpolation.clampUnitIeee(visibility + dt / (active ? 0.24f : -0.18f));
        if (displayed == null || visibility <= 0f) return;
        orbit = (orbit + dt * 0.7) % TAU;
        draw(renderer, displayed, Easing.SMOOTHSTEP.applyClampedIeee(visibility), tickDelta);
    }

    private void draw(Renderer3D renderer, BlockPos pos, float alpha, float tickDelta) {
        BlockState block = level.getBlockState(pos);
        if (!(block.getBlock() instanceof BrewingStandBlock)) return;
        boolean live = readyMenu() && pos.equals(menuPos);
        BrewStandCache.Entry entry = cache.get(pos, displayedOwner);
        long now = level.getGameTime();
        boolean known = entry != null && BrewTiming.fresh(entry.observedTick, now)
                && BrewTiming.valid(entry.remaining, entry.total) && (live || matchesBottles(block, entry));
        double remaining = known ? BrewTiming.remaining(entry.remaining, now - entry.observedTick, live,
                level.tickRateManager().isFrozen() ? 0f : tickDelta) : 0.0;
        boolean expired = known && !live && entry.remaining > 0 && remaining <= 0.0;
        if (expired) known = false;
        boolean brewing = known && remaining > 0.0;
        double progress = brewing ? BrewTiming.progress(remaining, entry.total) : 0.0;
        boolean preview = brewing && showResult.get() && entry.preview != null;
        ItemStack[] icons = new ItemStack[8];
        for (int i = 0; i < icons.length; i++) icons[i] = ItemStack.EMPTY;
        if (known) System.arraycopy(entry.slots, 0, icons, 0, entry.slots.length);
        if (preview) System.arraycopy(entry.preview, 0, icons, 5, 3);
        WorldBillboardRenderer.Basis basis = WorldBillboardRenderer.currentBasis();
        ItemBatchRenderer.WorldItemSprite[] sprites = ItemBatchRenderer.resolveWorldItemSprites(
                List.of(new ItemBatchRenderer.WorldItemRow(null, icons, pos.hashCode()))).get(0);
        var theme = Theme.theme();
        int accent = theme.accent();
        int background = theme.windowBg();
        Vec3 base = new Vec3(pos.getX() + 0.5, pos.getY() + 0.45, pos.getZ() + 0.5);
        Vec3 ingredient = base.add(0, 1.2 + Math.sin(orbit * 2) * 0.035, 0);
        double distance = mc.gameRenderer.mainCamera().position().distanceTo(base);
        double scale = WorldUiPresentationService.resolveWorldScale(PRESENTATION.physicalWorldUnitsPerPixel(), distance,
                PRESENTATION.referenceDistance(), PRESENTATION.maximumCompensation(), 0.85, false, 0.0);
        for (int i = 1; i <= 3; i++) {
            double angle = i * Math.PI / 8.0;
            ring(renderer, base.add(0, RADIUS * Math.sin(angle), 0), RADIUS * Math.cos(angle) * alpha,
                    1.0, color(accent, alpha * 0.16f), 36);
        }
        ring(renderer, base, RADIUS * alpha, 1.0, color(accent, alpha * 0.25f), 48);
        if (brewing) ring(renderer, base.add(0, 0.005, 0), RADIUS * alpha, progress, color(accent, alpha), 48);
        TextRenderer font = BuiltinFontCatalog.INTER_MEDIUM.renderer();
        for (int i = 0; i < 3; i++) {
            double a = orbit + i * TAU / 3.0;
            Vec3 at = base.add(Math.cos(a) * 0.8 * alpha, 0.5, Math.sin(a) * 0.8 * alpha);
            boolean occupied = block.getValue(BrewingStandBlock.HAS_BOTTLE[i]);
            if (brewing && !icons[i].isEmpty()) thread(renderer, ingredient, at, accent, alpha);
            slot(renderer, basis, font, at, icons[i], sprites[i], !known && occupied, alpha, scale, accent, background);
            if (preview && !icons[5 + i].isEmpty()) {
                label(renderer, basis, font, at, ">", -9, 10, 8, scale, theme.textPrimary(), alpha);
                if (sprites[5 + i] != null) {
                    WorldBillboardRenderer.item(renderer, basis, at, sprites[5 + i], -3, 10, 12, scale, alpha);
                } else {
                    label(renderer, basis, font, at, "?", 3, 11, 8, scale, theme.textPrimary(), alpha);
                }
            }
        }
        slot(renderer, basis, font, ingredient, icons[3], sprites[3], !known, alpha, scale, accent, background);
        if (known && (!icons[4].isEmpty() || entry.fuel > 0)) {
            Vec3 fuel = ingredient.add(basis.right().scale(0.39));
            slot(renderer, basis, font, fuel, icons[4], sprites[4], false, alpha * 0.85f, scale, accent, background);
            if (entry.totalFuel > 0 && entry.fuel >= 0 && entry.fuel <= entry.totalFuel) {
                label(renderer, basis, font, fuel, entry.fuel + "/" + entry.totalFuel, 0, 11, 8, scale, theme.textPrimary(), alpha);
            }
        }
        String status;
        if (!known) status = I18n.get(expired ? "module.brewviewer.awaiting_sync" : "module.brewviewer.unknown");
        else if (brewing) {
            double seconds = BrewTiming.seconds(remaining, level.tickRateManager().tickrate());
            status = (live ? "" : "~") + I18n.get("module.brewviewer.seconds", String.format(Locale.ROOT, "%.1f", seconds));
        } else status = I18n.get(live ? "module.brewviewer.idle" : "module.brewviewer.last_seen");
        Vec3 title = ingredient.add(0, 0.37, 0);
        label(renderer, basis, font, title, status, 0, -7, 10, scale, theme.textPrimary(), alpha);
        if (known && !live && brewing) {
            label(renderer, basis, font, title, I18n.get("module.brewviewer.last_seen"), 0, -17, 8, scale, theme.textPrimary(), alpha * 0.8f);
        }
        if (brewing && showResult.get()) {
            label(renderer, basis, font, title, I18n.get(preview ? "module.brewviewer.preview" : "module.brewviewer.preview_unknown"),
                    0, 4, 8, scale, theme.textPrimary(), alpha * 0.8f);
        }
    }

    private static boolean matchesBottles(BlockState block, BrewStandCache.Entry entry) {
        for (int i = 0; i < 3; i++) {
            if (block.getValue(BrewingStandBlock.HAS_BOTTLE[i]) == entry.slots[i].isEmpty()) return false;
        }
        return true;
    }

    private static void slot(Renderer3D renderer, WorldBillboardRenderer.Basis basis, TextRenderer font,
                             Vec3 at, ItemStack stack, ItemBatchRenderer.WorldItemSprite sprite,
                             boolean unknown, float alpha, double scale, int accent, int background) {
        float opacity = stack.isEmpty() && !unknown ? alpha * 0.38f : alpha;
        int rgb = accent;
        if (!stack.isEmpty()) {
            float[] rarity = RarityColorUtil.INSTANCE.getRarityColor(stack);
            rgb = Math.round(rarity[0] * 255) << 16 | Math.round(rarity[1] * 255) << 8 | Math.round(rarity[2] * 255);
        }
        WorldBillboardRenderer.roundedRect(renderer, basis, at, -10, -10, 20, 20, 10, scale,
                color(background, opacity * 0.84f));
        WorldBillboardRenderer.roundedRectStroke(renderer, basis, at, -10, -10, 20, 20, 10, 0.65, scale,
                color(rgb, opacity * 0.8f));
        if (sprite != null) WorldBillboardRenderer.item(renderer, basis, at, sprite, -8, -8, 16, scale, opacity);
        else if (unknown || !stack.isEmpty()) label(renderer, basis, font, at, "?", 0, -5, 10, scale, rgb, opacity);
    }

    private static void label(Renderer3D renderer, WorldBillboardRenderer.Basis basis, TextRenderer font,
                              Vec3 at, String text, double x, double y, double size, double scale, int rgb, float alpha) {
        if (font.isBuilding()) return;
        double textScale = TextSizing.scaleForSize(size);
        double width = WorldTextRenderer.measure(font, text, textScale, false).width();
        WorldBillboardRenderer.text(renderer, basis, font, text, at, x - width * 0.5, y,
                textScale, scale, 0xFF000000 | rgb, alpha, true);
    }

    private static void ring(Renderer3D renderer, Vec3 center, double radius, double fraction, int argb, int segments) {
        double sweep = TAU * fraction;
        int count = (int) Math.ceil(segments * fraction);
        Vec3 previous = center.add(0, 0, -radius);
        for (int i = 1; i <= count; i++) {
            double angle = -Math.PI * 0.5 + Math.min(sweep, i * TAU / segments);
            Vec3 next = center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            line(renderer, previous, next, argb);
            previous = next;
        }
    }

    private static void thread(Renderer3D renderer, Vec3 from, Vec3 to, int accent, float alpha) {
        Vec3 previous = from;
        for (int i = 1; i <= 8; i++) {
            double t = i / 8.0;
            Vec3 next = from.lerp(to, t).add(0, Math.sin(t * Math.PI) * 0.15, 0);
            line(renderer, previous, next, color(accent, alpha * 0.48f));
            previous = next;
        }
    }

    private static void line(Renderer3D renderer, Vec3 a, Vec3 b, int argb) {
        renderer.lineGradient(a.x, a.y, a.z, b.x, b.y, b.z, argb, argb);
    }

    private static int color(int rgb, float opacity) {
        return Math.round(ScalarInterpolation.clampUnitIeee(opacity) * 255) << 24 | rgb & 0xFFFFFF;
    }

    private BlockPos aimedStand() {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getBlockPos();
        return standAt(pos) != null ? pos : null;
    }

    private BlockEntity standAt(BlockPos pos) {
        if (level == null || pos == null || !level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                || !(level.getBlockState(pos).getBlock() instanceof BrewingStandBlock)) return null;
        return level.getBlockEntity(pos) instanceof BrewingStandBlockEntity stand && !stand.isRemoved() ? stand : null;
    }

    private boolean syncContext() {
        if (level != mc.level || player != mc.player) {
            reset();
            level = mc.level;
            player = mc.player;
        }
        return isEnabled() && level != null && player != null;
    }

    private void clearPending() {
        pendingPos = null;
        pendingOwner = null;
        pendingAt = 0;
        pendingAmbiguous = false;
    }

    private void clearMenu() {
        menu = null;
        menuPos = null;
        menuOwner = null;
        contentReceived = false;
        dataMask = 0;
    }

    private void reset() {
        cache.clear();
        clearPending();
        clearMenu();
        level = null;
        player = null;
        displayed = null;
        displayedOwner = null;
        visibility = 0f;
        hold = 0f;
        orbit = 0.0;
    }
}
