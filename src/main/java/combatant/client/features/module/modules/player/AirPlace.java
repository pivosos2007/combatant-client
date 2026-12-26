/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import combatant.client.render.engine.world.WorldRenderContributions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;

@ModuleInfo(
        id = "airplace",
        displayName = "AirPlace",
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.airplace.description")
public class AirPlace extends Module implements WorldRenderContributions.Contributor {

    private static final String SETTING_DISTANCE = "distance";
    private static final String SETTING_FILL_COLOR = "fill_color";
    private static final String SETTING_LINE_COLOR = "line_color";
    private static final String SETTING_LINE_WIDTH = "line_width";
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_DISTANCE) private final NumberValue<Float> distanceValue =
            new NumberValue<Float>("airplace_distance", 5f, 3f, 6f);
    @SettingId(SETTING_FILL_COLOR) private final RGBAColorValue fillColor =
            new RGBAColorValue("airplace_fill_color", "#326432FF");
    @SettingId(SETTING_LINE_COLOR) private final RGBAColorValue lineColor =
            new RGBAColorValue("airplace_line_color", "#966432FF");
    @SettingId(SETTING_LINE_WIDTH) private final NumberValue<Integer> lineWidth =
            new NumberValue<Integer>("airplace_line_width", 2, 1, 5);
    private BlockPos lastPos;
    private boolean lastRayMiss = false;
    private boolean prevUsePressed = false;

    @SettingId("increase_distance") @BindSetting private final combatant.client.config.values.ActionBind increaseDistanceBind =
            new ActionBind(new KeyBindValue("increase_distance", "KP_ADD"), BindMode.PRESS);
    @SettingId("decrease_distance") @BindSetting private final combatant.client.config.values.ActionBind decreaseDistanceBind =
            new ActionBind(new KeyBindValue("decrease_distance", "KP_SUBTRACT"), BindMode.PRESS);

    private static void addFilledBox(Renderer3D renderer, AABB box, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double minX = box.minX;
        double minY = box.minY;
        double minZ = box.minZ;
        double maxX = box.maxX;
        double maxY = box.maxY;
        double maxZ = box.maxZ;

        renderer.quad(minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a);
        renderer.quad(minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, r, g, b, a);
        renderer.quad(minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a);
        renderer.quad(minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ, r, g, b, a);
        renderer.quad(maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ, r, g, b, a);
        renderer.quad(minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a);
    }

    private static void addOutlineBox(Renderer3D renderer, AABB box, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double minX = box.minX;
        double minY = box.minY;
        double minZ = box.minZ;
        double maxX = box.maxX;
        double maxY = box.maxY;
        double maxZ = box.maxZ;

        renderer.line(minX, minY, minZ, maxX, minY, minZ, r, g, b, a);
        renderer.line(maxX, minY, minZ, maxX, minY, maxZ, r, g, b, a);
        renderer.line(maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a);
        renderer.line(minX, minY, maxZ, minX, minY, minZ, r, g, b, a);

        renderer.line(minX, maxY, minZ, maxX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, maxY, minZ, maxX, maxY, maxZ, r, g, b, a);
        renderer.line(maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a);
        renderer.line(minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a);

        renderer.line(minX, minY, minZ, minX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, minY, minZ, maxX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b, a);
        renderer.line(minX, minY, maxZ, minX, maxY, maxZ, r, g, b, a);
    }

    /**
     * Places from the start-of-tick hook. {@code onTick} runs after the tick's last packet, so the placement went
     * out behind it; a vanilla client sends its click first, and Grim's Post check flags the other order.
     */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || mc == null || mc.player == null) return;

        LocalPlayer player = mc.player;
        boolean usePressed = mc.options.keyUse.isDown();

        handleDistanceBinds();
        handleTick(player, usePressed);

        prevUsePressed = usePressed;
    }

    private void handleTick(LocalPlayer player, boolean useKeyPressed) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof BlockItem)) {
            lastPos = null;
            lastRayMiss = false;
            return;
        }

        updateTarget(player, distanceValue.get());

        if (useKeyPressed && !prevUsePressed) {
            if (lastRayMiss && lastPos != null) tryPlaceBlock(player);
        }
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        boolean main = mc.player.getMainHandItem().getItem() instanceof BlockItem;
        boolean off = mc.player.getOffhandItem().getItem() instanceof BlockItem;
        if (!main && !off) return;
        if (!lastRayMiss || lastPos == null) return;
        if (!isPlaceableTarget(lastPos)) return;

        AABB box = new AABB(lastPos);
        int fill = fillColor.getArgb();
        int line = lineColor.getArgb();

        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = Math.max(1.0f, lineWidth.get());
        try {
            addFilledBox(renderer, box, fill);
            addOutlineBox(renderer, box, line);
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private void updateTarget(LocalPlayer player, double distance) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1f).normalize().scale(distance));

        BlockHitResult hit = player.level().clip(new ClipContext(
                eye, end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));

        BlockPos pos;
        if (hit.getType() == BlockHitResult.Type.MISS) {
            pos = new BlockPos(
                    Mth.floor(end.x),
                    Mth.floor(end.y),
                    Mth.floor(end.z)
            );
            lastRayMiss = true;
        } else {
            pos = hit.getBlockPos().relative(hit.getDirection());
            lastRayMiss = false;
        }

        lastPos = isPlaceableTarget(pos) ? pos : null;
    }

    private void tryPlaceBlock(LocalPlayer player) {
        if (lastPos == null) return;

        ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof BlockItem)) return;

        if (mc.getConnection() == null || mc.gameMode == null) return;
        if (!placementWindowAvailable(ClientScreen.current() != null, player.isUsingItem(),
                PacketWindow.INSTANCE.isPostMovement(),
                PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.BLOCK_INTERACT))) return;

        // The named UP face sits at lastPos.y + 1: a cursor inside the cell is off the face,
        // and a face whose plane the eyes are behind at either measured position is hidden.
        if (!FaceVisibility.isVisible(player, lastPos, Direction.UP)) return;

        Vec3 hitVec = new Vec3(
                lastPos.getX() + 0.5,
                lastPos.getY() + 1.0,
                lastPos.getZ() + 0.5
        );

        if (!BlockInteractionPipeline.pointWithinReach(player, hitVec, player.blockInteractionRange())) return;

        BlockHitResult hit = new BlockHitResult(
                hitVec, Direction.UP, lastPos, false
        );

        // Route through the shared placement pipeline: vanilla game mode owns the block-prediction
        // sequence, syncs the carried slot first and swings only when the placement is accepted.
        BlockInteractionPipeline.INSTANCE.useOnBlock(
                this, player, InteractionHand.MAIN_HAND, -1, 0, hit, true);
    }

    static boolean placementWindowAvailable(boolean screenOpen, boolean usingItem,
                                            boolean postMovement, boolean actionAllowed) {
        return !screenOpen && !usingItem && !postMovement && actionAllowed;
    }

    private boolean isPlaceableTarget(BlockPos pos) {
        if (pos == null || mc.level == null) return false;

        var state = mc.level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty();
    }

    private void handleDistanceBinds() {
        double step = 1.0;
        boolean changed = false;

        if (increaseDistanceBind.isPressedOnce()) {
            distanceValue.set(distanceValue.castToType(Math.min(6.0, distanceValue.get() + step)));
            changed = true;
        }
        if (decreaseDistanceBind.isPressedOnce()) {
            distanceValue.set(distanceValue.castToType(Math.max(3.0, distanceValue.get() - step)));
            changed = true;
        }

        if (changed) {
            saveConfig();
        }
    }
}

