/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.projectile.FishingHook;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventPushOutOfBlocks;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.LinkedHashMap;

@ModuleInfo(
        id = "nopush",
        displayName = "NoPush",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.nopush.description")
public class NoPush extends Module {

    private static final String SETTING_TOGGLES = "toggles";
    private static final BooleanGroupValue.Member OPTION_PLAYERS = BooleanGroupValue.Member.of("players", true);
    private static final BooleanGroupValue.Member OPTION_BLOCKS = BooleanGroupValue.Member.of("blocks", true);
    private static final BooleanGroupValue.Member OPTION_LIQUIDS = BooleanGroupValue.Member.of("liquids", true);
    private static final BooleanGroupValue.Member OPTION_FISHING_HOOK = BooleanGroupValue.Member.of("fishing_hook", true);
    private static final BooleanGroupValue.Member OPTION_PEARL_PHASE = BooleanGroupValue.Member.of("pearl_phase", true);
    @SettingId(SETTING_TOGGLES) private final BooleanGroupValue toggles = new BooleanGroupValue("nopush_toggles", List.of(OPTION_PLAYERS, OPTION_BLOCKS, OPTION_LIQUIDS, OPTION_FISHING_HOOK, OPTION_PEARL_PHASE));

    private boolean off(BooleanGroupValue.Member key) {
        return isEnabled() && toggles.get(key);
    }

    public boolean blocksEnabled() {
        return off(OPTION_BLOCKS);
    }

    public boolean playersEnabled() {
        return off(OPTION_PLAYERS);
    }

    public boolean liquidsEnabled() {
        return off(OPTION_LIQUIDS);
    }

    public boolean fishingHookEnabled() {
        return off(OPTION_FISHING_HOOK);
    }

    public boolean pearlPhaseEnabled() {
        return off(OPTION_PEARL_PHASE);
    }

    @EventHandler
    public void onPushOutOfBlocks(EventPushOutOfBlocks e) {
        if (!blocksEnabled()) return;
        e.cancel();
    }

    @EventHandler
    public void onPacketReceive(PacketEvent.Receive e) {
        if (!fishingHookEnabled()) return;
        if (!(e.getPacket() instanceof ClientboundEntityEventPacket pac)) return;
        if (pac.getEventId() != 31) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return;
        if (pac.getEntity(mc.level) instanceof FishingHook hook && hook.getHookedIn() == mc.player) {
            e.cancel();
        }
    }
}
