/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.server.CoordFormatter;
import combatant.client.util.server.CoordFormatter.Format;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.ServerChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;

/**
 * Snaps your current coordinates on a keybind: copies them to the clipboard, prints them in your own chat and
 * optionally says them to the server, in the format you pick.
 */
@ModuleInfo(
        id = "cordsnapper",
        displayName = "CordSnapper",
        aliases = {"CoordSnapper", "CopyCoords"},
        category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.UTILITY,
        description = "module.cordsnapper.description")
public final class CordSnapper extends Module {

    private static final String ACTION_SNAP = "snap";

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("format") private final EnumValue<Format> format =
            new EnumValue<>("cordSnapperFormat", Format.SPACES, Format.values());
    @SettingId("decimals") private final NumberValue<Integer> decimals = new NumberValue<Integer>("cordSnapperDecimals", 0, 0, 3);
    @SettingId("include_dimension") private final BooleanValue includeDimension = new BooleanValue("cordSnapperIncludeDimension", false);
    @SettingId("copy_to_clipboard") private final BooleanValue copy = new BooleanValue("cordSnapperCopy", true);
    @SettingId("echo_in_chat") private final BooleanValue echo = new BooleanValue("cordSnapperEcho", true);
    @SettingId("send_to_server_chat") private final BooleanValue say = new BooleanValue("cordSnapperSay", false);
    @SettingId("say_prefix") private final StringValue sayPrefix = new StringValue("cordSnapperSayPrefix", "").visibleWhen(say::get);

    @SettingId(ACTION_SNAP) @BindSetting private final combatant.client.config.values.ActionBind snapBind =
            new ActionBind(new KeyBindValue(ACTION_SNAP, "NONE"), BindMode.PRESS);

    public CordSnapper() {
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (!snapBind.isPressedOnce()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || combatant.client.util.screen.ClientScreen.current() != null) return;

        String dimension = includeDimension.get() ? mc.level.dimension().identifier().getPath() : null;
        String text = CoordFormatter.format(format.get(), player.getX(), player.getY(), player.getZ(),
                decimals.get(), dimension);

        if (copy.get()) {
            ClipboardUtil.copy(text);
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(CordSnapper.class, NotificationMessage.Severity.SUCCESS, I18n.get("notification.cordsnapper.copied", text)));
        }
        if (echo.get()) CommandOutput.send(text);
        if (say.get()) {
            String prefix = sayPrefix.get().strip();
            ServerChat.chat(prefix.isEmpty() ? text : prefix + " " + text);
        }
    }
}
