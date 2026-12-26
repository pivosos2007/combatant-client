/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * This file belongs to Combatant's MediaPlayerInfo integration, based on
 * https://github.com/Redstonecrafter0/MediaPlayerInfo.
 * Copyright (c) Redstonecrafter0 and contributors.
 *
 * Licensed under the GNU Affero General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.media;

import combatant.client.runtime.distribution.DistributionCapabilities;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.media.impl.DummyMediaPlayerInfo;

import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Locale;

/**
 * Modified Java port for Combatant by combatant.client.
 * Based on Redstonecrafter0/MediaPlayerInfo.
 */
public interface MediaPlayerInfo extends AutoCloseable {
    /**
     * Opens a fresh platform backend. Each successful call transfers ownership to the caller,
     * which must close it; an unavailable or incompatible platform falls back to the shared no-op backend.
     */
    static MediaPlayerInfo openSystem() {
        if (!DistributionCapabilities.isMediaSessionAvailable()) {
            return DummyMediaPlayerInfo.INSTANCE;
        }

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            return openBackend("combatant.client.util.media.impl.win.WindowsMediaPlayerInfo");
        }
        if (os.contains("linux")) {
            return openBackend("combatant.client.util.media.impl.linux.LinuxMediaPlayerInfo");
        }
        return DummyMediaPlayerInfo.INSTANCE;
    }

    private static MediaPlayerInfo openBackend(String className) {
        try {
            Class<?> type = Class.forName(className, false, MediaPlayerInfo.class.getClassLoader());
            if (!MediaPlayerInfo.class.isAssignableFrom(type)) {
                DebugLog.warnOnce("media-backend-type:" + className,
                        "[Media] Optional media backend %s does not implement MediaPlayerInfo", className);
                return DummyMediaPlayerInfo.INSTANCE;
            }
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object value = constructor.newInstance();
            if (value instanceof MediaPlayerInfo backend) {
                return backend;
            }
            return DummyMediaPlayerInfo.INSTANCE;
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError vmError) throw vmError;
            if (failure instanceof ThreadDeath threadDeath) throw threadDeath;
            Throwable cause = failure instanceof java.lang.reflect.InvocationTargetException invocation
                    && invocation.getCause() != null ? invocation.getCause() : failure;
            if (cause instanceof VirtualMachineError vmError) throw vmError;
            if (cause instanceof ThreadDeath threadDeath) throw threadDeath;
            DebugLog.warnOnce("media-backend:" + className,
                    "[Media] Optional media backend %s is unavailable; using the no-op fallback", className);
            DebugLog.errorOnce("media-backend-error:" + className,
                    "[Media] Media backend %s failed to initialize", cause, className);
            return DummyMediaPlayerInfo.INSTANCE;
        }
    }

    List<IMediaSession> getMediaSessions();

    @Override
    default void close() {
    }
}
