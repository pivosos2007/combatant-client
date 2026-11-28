/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;

public final class UiItemRendererBridge {
    public void render(UiNode node, UiBounds rawBounds, UiRenderContext context) {
        if (node == null || rawBounds == null || context == null || context.commands() == null) return;
        ItemStack stack = stack(node);
        if (stack.isEmpty()) return;
        UiBounds logicalBounds = new UiBounds(
                node.props().number("renderX", rawBounds.x()),
                node.props().number("renderY", rawBounds.y()),
                Math.max(0.0f, node.props().number("renderWidth", rawBounds.width())),
                Math.max(0.0f, node.props().number("renderHeight", rawBounds.height()))
        );
        UiBounds bounds = context.renderBounds(logicalBounds);
        float scale = Math.max(0.01f, Math.min(bounds.width(), bounds.height()) / 16.0f);
        boolean overlay = node.props().bool("overlay", true);
        String overlayMode = node.props().string("overlayMode", "all");
        int flags = overlay ? overlayFlags(overlayMode) : UiItemComponent.ITEM_OVERLAY_NONE;
        int durabilityThreshold = Math.max(0, Math.min(100, Math.round(node.props().number("durabilityThreshold", 100.0f))));
        int durabilityColorThreshold = Math.max(0, Math.min(100, Math.round(node.props().number("durabilityColorThreshold", 70.0f))));
        int seed = Math.round(node.props().number("seed", 0.0f));
        UiItemComponent component = UiItemComponent.at(
                stack,
                bounds.x(),
                bounds.y(),
                scale,
                seed,
                flags,
                node.props().string("countText", null),
                durabilityThreshold,
                durabilityColorThreshold
        );
        if (node.props().values().containsKey("alpha")) {
            component = component.opacity(Math.clamp(node.props().number("alpha", 1.0f), 0f, 1f));
        }
        context.commands().submit(component);
    }

    private static int overlayFlags(String mode) {
        if (mode == null || mode.isBlank()) return UiItemComponent.ITEM_OVERLAY_ALL;
        return switch (mode.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "none" -> UiItemComponent.ITEM_OVERLAY_NONE;
            case "count" -> UiItemComponent.ITEM_OVERLAY_COUNT;
            case "durability" -> UiItemComponent.ITEM_OVERLAY_DURABILITY;
            case "durability-text", "durability_text", "text" -> UiItemComponent.ITEM_OVERLAY_DURABILITY_TEXT;
            case "durability+count", "durability-count" -> UiItemComponent.ITEM_OVERLAY_DURABILITY | UiItemComponent.ITEM_OVERLAY_COUNT;
            case "durability-text+count", "durability-text-count" -> UiItemComponent.ITEM_OVERLAY_DURABILITY_TEXT | UiItemComponent.ITEM_OVERLAY_COUNT;
            default -> UiItemComponent.ITEM_OVERLAY_ALL;
        };
    }

    private ItemStack stack(UiNode node) {
        Object direct = node.props().get("stack");
        if (direct instanceof ItemStack itemStack) return itemStack;
        String id = node.props().string("item", node.props().string("id", ""));
        if (id.isBlank()) return ItemStack.EMPTY;
        try {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
            int count = Math.max(1, Math.round(node.props().number("count", 1.0f)));
            ItemStack stack = new ItemStack(item, count);
            int damage = Math.max(0, Math.round(node.props().number("damage", 0.0f)));
            int maxDamage = Math.max(0, Math.round(node.props().number("maxDamage", 0.0f)));
            if (damage > 0 && maxDamage > 0 && stack.isDamageableItem()) {
                stack.setDamageValue(Math.min(damage, stack.getMaxDamage()));
            }
            return stack;
        } catch (Exception ignored) {
            return ItemStack.EMPTY;
        }
    }
}
