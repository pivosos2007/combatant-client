/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;

@ModuleInfo(
        id = "autoreconnect",
        displayName = "AutoReconnect",
        aliases = {"AutoRejoin"},
        category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.UTILITY,
        description = "module.autoreconnect.description")
public final class AutoReconnect extends Module implements ModuleManager.MenuTick {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("delay_seconds") private final NumberValue<Integer> delaySeconds =
            new NumberValue<Integer>("autoReconnectDelaySeconds", 5, 1, 60);
    @SettingId("max_attempts") private final NumberValue<Integer> maxAttempts =
            new NumberValue<Integer>("autoReconnectMaxAttempts", 3, 1, 20);

    private ServerData lastServer;
    private final ReconnectSchedule schedule = new ReconnectSchedule();
    private boolean retrying;

    @Override
    public void onTick() {
        // A connection attempt alone must never reset the retry budget.
        if (mc.level == null) return;
        lastServer = mc.getCurrentServer();
        schedule.reset();
        retrying = false;
    }

    @Override
    public void onMenuTick() {
        if (lastServer == null) return;
        var screen = ClientScreen.current();
        if (!(screen instanceof DisconnectedScreen)) {
            // Leaving the disconnect screen manually cancels the previous destination.
            if (!(retrying && screen instanceof ConnectScreen)) clearTarget();
            return;
        }

        if (!schedule.disconnected(delaySeconds.get() * 20, maxAttempts.get())) return;
        String addressText = lastServer.ip;
        if (addressText == null || !ServerAddress.isValidAddress(addressText)) {
            clearTarget();
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoReconnect.class, NotificationMessage.Severity.WARNING, I18n.get("notification.autoreconnect.invalid_address")));
            return;
        }

        retrying = true;
        ServerAddress address = ServerAddress.parseString(addressText);
        ConnectScreen.startConnecting(new TitleScreen(false), mc, address, lastServer, false, null);
    }

    @Override
    public void onDisable() {
        clearTarget();
    }

    private void clearTarget() {
        lastServer = null;
        retrying = false;
        schedule.reset();
    }
}
