/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.features.module.modules.player;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.network.FakeLagController;

import java.util.EnumSet;
import java.util.List;

/**
 * FakeLag module front-end for the shared BlinkManager-backed controller.
 */
@ModuleInfo(
        id = "fakelag",
        displayName = "FakeLag",
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.fakelag.description")
public final class FakeLag extends Module {
    private static final BooleanGroupValue.Member OPTION_ENTITY_INTERACT = BooleanGroupValue.Member.of("entity_interact", false);
    private static final BooleanGroupValue.Member OPTION_BLOCK_INTERACT = BooleanGroupValue.Member.of("block_interact", false);
    private static final BooleanGroupValue.Member OPTION_ACTION = BooleanGroupValue.Member.of("action", false);
    @CommonSetting({"player.fakelag.range_min", "min_range", "range_min"})
    private final NumberValue<Float> minRange = num("fakeLagMinRange", "min_range", 2.0f, 0.0f, 10.0f);

    @CommonSetting({"player.fakelag.range_max", "max_range", "range_max"}) private final NumberValue<Float> maxRange = num("fakeLagMaxRange", "max_range", 5.0f, 0.0f, 10.0f);

    @CommonSetting({"player.fakelag.delay_min", "delay_min"}) private final NumberValue<Integer> minDelay = num("fakeLagMinDelay", "delay_min", 300, 0, 1000);

    @CommonSetting({"player.fakelag.delay_max", "delay_max"}) private final NumberValue<Integer> maxDelay = num("fakeLagMaxDelay", "delay_max", 600, 0, 1000);

    @CommonSetting({"player.fakelag.recoil_time", "recoil_time"}) private final NumberValue<Integer> recoilTime = num("fakeLagRecoilTime", "recoil_time", 250, 0, 1000);

    @CommonSetting("player.fakelag.mode") private final EnumValue<FakeLagController.Mode> mode = enumSetting("fakeLagMode", "mode", FakeLagController.Mode.DYNAMIC);

    @CommonSetting("fakelag.flush_on")
    private final BooleanGroupValue flushOn = group(
            "fakeLagFlushOn",
            "flush_on",
            List.of(OPTION_ENTITY_INTERACT,
                    OPTION_BLOCK_INTERACT,
                    OPTION_ACTION)
    );

    private FakeLagController.Config appliedConfig;

    @Override
    public void onEnable() {
        Blink blink = ModuleManager.get(Blink.class);
        if (blink != null && blink.isEnabled()) {
            blink.setEnabled(false);
        }
        syncControllerConfig();
        FakeLagController.INSTANCE.setEnabled(true);
    }

    @Override
    public void onDisable() {
        FakeLagController.INSTANCE.setEnabled(false);
        appliedConfig = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) {
            return;
        }
        syncControllerConfig();
    }

    private void syncControllerConfig() {
        FakeLagController.Config config = buildConfig();
        if (!config.equals(appliedConfig) || !config.equals(FakeLagController.INSTANCE.getConfig())) {
            FakeLagController.INSTANCE.configure(config);
            appliedConfig = config;
        }
    }

    private FakeLagController.Config buildConfig() {
        float min = minRange.get();
        float max = maxRange.get();
        int minMs = minDelay.get();
        int maxMs = maxDelay.get();
        return new FakeLagController.Config(
                Math.min(min, max),
                Math.max(min, max),
                Math.min(minMs, maxMs),
                Math.max(minMs, maxMs),
                recoilTime.get(),
                mode.get(),
                selectedFlushOn()
        );
    }

    private EnumSet<FakeLagController.FlushOn> selectedFlushOn() {
        EnumSet<FakeLagController.FlushOn> selected = EnumSet.noneOf(FakeLagController.FlushOn.class);
        if (flushOn.get(OPTION_ENTITY_INTERACT)) {
            selected.add(FakeLagController.FlushOn.ENTITY_INTERACT);
        }
        if (flushOn.get(OPTION_BLOCK_INTERACT)) {
            selected.add(FakeLagController.FlushOn.BLOCK_INTERACT);
        }
        if (flushOn.get(OPTION_ACTION)) {
            selected.add(FakeLagController.FlushOn.ACTION);
        }
        return selected;
    }
}
