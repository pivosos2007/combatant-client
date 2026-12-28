/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventoryMover;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.StringJoiner;

@ModuleInfo(id = "inventorypresets", displayName = "InventoryPresets", aliases = {"Loadouts", "HotbarPresets"},
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.inventorypresets.description")
public final class InventoryPresets extends Module {
    @SettingId("preset") private final NumberValue<Integer> selected = new NumberValue<>("preset", 1, 1, 3);
    @BindSetting @SettingId("save") private final ActionBind saveKey =
            new ActionBind(new KeyBindValue("savePreset", "NONE"), BindMode.PRESS);
    @BindSetting @SettingId("apply") private final ActionBind applyKey =
            new ActionBind(new KeyBindValue("applyPreset", "NONE"), BindMode.PRESS);
    @SettingId("first") private final StringValue first = new StringValue("first", "").visibleWhen(() -> false);
    @SettingId("second") private final StringValue second = new StringValue("second", "").visibleWhen(() -> false);
    @SettingId("third") private final StringValue third = new StringValue("third", "").visibleWhen(() -> false);

    private record Request(LocalPlayer player, HotbarPreset pattern, int number, long revision) {}
    private Request pending;
    private int ticksLeft;
    private int nextMove;
    private int moves;

    public int selectedPreset() {
        return selected.get();
    }

    private StringValue storage(int number) {
        return switch (number) {
            case 1 -> first;
            case 2 -> second;
            case 3 -> third;
            default -> throw new IllegalArgumentException("Invalid preset " + number);
        };
    }

    public void savePreset(int number) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || pending != null) {
            CommandOutput.warning(I18n.get("command.loadout.busy"));
            return;
        }
        HotbarPreset preset = HotbarPreset.capture(snapshot(player, 9));
        if (preset == null || storage(number).set(preset.encode()).isRejected()) {
            CommandOutput.error(I18n.get("command.loadout.save_failed"));
            return;
        }
        saveConfig();
        CommandOutput.success(I18n.get("command.loadout.saved", number));
        showPreset(number);
    }

    public void showPreset(int number) {
        HotbarPreset preset = read(number);
        if (preset == null) return;
        StringJoiner line = new StringJoiner("  ");
        for (int i = 0; i < preset.slots().size(); i++) {
            String key = preset.slots().get(i);
            line.add((i + 1) + " " + (key.isEmpty() ? "-" : key.replace("minecraft:", "").replace('#', '/')));
        }
        CommandOutput.send(I18n.get("command.loadout.preview", number, line.toString()));
    }

    private HotbarPreset read(int number) {
        HotbarPreset preset = HotbarPreset.decode(storage(number).get());
        if (preset == null) CommandOutput.warning(I18n.get("command.loadout.empty", number));
        return preset;
    }

    public void applyPreset(int number) {
        if (!isEnabled()) {
            CommandOutput.warning(I18n.get("command.loadout.disabled"));
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (pending != null || player == null || player.isSpectator() || player.containerMenu != player.inventoryMenu
                || !player.inventoryMenu.getCarried().isEmpty()) {
            CommandOutput.warning(I18n.get("command.loadout.busy"));
            return;
        }
        HotbarPreset preset = read(number);
        if (preset == null) return;
        pending = new Request(player, preset, number, InventorySwap.INSTANCE.manualInputRevision());
        ticksLeft = 100;
        moves = nextMove = 0;
        CommandOutput.send(I18n.get("command.loadout.started", number));
    }

    @Override
    public void onTick() {
        // Drain both edges so a simultaneous save cannot overwrite a preset next tick.
        boolean apply = applyKey.isPressedOnce();
        boolean save = saveKey.isPressedOnce();
        if (apply) {
            if (pending != null) cancelPreset();
            else applyPreset(selected.get());
        } else if (save) {
            savePreset(selected.get());
        }
        Request request = pending;
        if (request == null) return;
        if (--ticksLeft <= 0 || !current(request)) {
            cancelPreset();
            return;
        }
        if (nextMove > 0) {
            nextMove--;
            return;
        }
        if (InventorySwap.INSTANCE.hasQueuedInventoryAction(this, InventoryActionKind.INVENTORY_CLICK)) return;
        LocalPlayer player = request.player();
        if (player.isUsingItem() || !PacketWindow.INSTANCE.stationaryForClick()) return;

        String[] items = snapshot(player, 36);
        HotbarPreset.Move move = request.pattern().next(items);
        if (move == null) {
            int missing = request.pattern().missing(items);
            reset();
            if (missing == 0) CommandOutput.success(I18n.get("command.loadout.done", request.number()));
            else CommandOutput.warning(I18n.get("command.loadout.missing", request.number(), missing));
            return;
        }
        // A stable inventory needs at most nine swaps. Stop if another action keeps undoing them.
        if (moves >= 9) {
            cancelPreset();
            return;
        }
        int source = move.source(), target = move.target();
        InventoryMover.toHotbarSlot(this, source, target, false,
                stack -> current(request) && !player.isUsingItem() && PacketWindow.INSTANCE.stationaryForClick()
                        && items[source].equals(itemKey(stack))
                        && items[target].equals(itemKey(player.getInventory().getItem(target))),
                () -> {
                    moves++;
                    nextMove = 2;
                });
    }

    private boolean current(Request request) {
        LocalPlayer player = request.player();
        return pending == request && isEnabled() && Minecraft.getInstance().player == player
                && player.isAlive() && !player.isSpectator() && ClientScreen.current() == null
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()
                && InventorySwap.INSTANCE.manualInputRevision() == request.revision();
    }

    private static String[] snapshot(LocalPlayer player, int count) {
        String[] keys = new String[count];
        for (int i = 0; i < count; i++) keys[i] = itemKey(player.getInventory().getItem(i));
        return keys;
    }

    static String itemKey(ItemStack stack) {
        if (stack.isEmpty()) return "";
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return item;
        return contents.potion().flatMap(holder -> holder.unwrapKey())
                .map(key -> item + "#" + key.identifier()).orElse(item);
    }

    public void cancelPreset() {
        if (pending == null) return;
        reset();
        CommandOutput.warning(I18n.get("command.loadout.cancelled"));
    }

    private void reset() {
        pending = null;
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
    }

    @Override public void onDisable() { reset(); }
    @EventHandler private void onWorldChange(WorldChangeEvent event) { reset(); }
}
