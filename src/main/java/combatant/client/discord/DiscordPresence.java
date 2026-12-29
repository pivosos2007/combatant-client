/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import combatant.client.config.MainConfig;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.RuntimeShutdownContext;
import combatant.client.runtime.RuntimeShutdownParticipant;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Publishes game activity with optional server and profile details.
 * The client thread snapshots permitted fields and a single worker owns the Social SDK client.
 */
public enum DiscordPresence implements RuntimeShutdownParticipant {
    INSTANCE;

    /** Public application identity registered for Combatant Client. */
    static final long APPLICATION_ID = 1583844744294039605L;
    private static final Logger LOG = LoggerFactory.getLogger("Combatant/Discord");
    private static final Pattern HOST = Pattern.compile("[a-zA-Z0-9._:\\[\\]-]{1,112}");
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_]{1,16}");
    /** Latest permitted snapshot, or {@code null} to disconnect. Only the worker owns transport resources. */
    private volatile Activity desired;
    private volatile DiscordUser user;
    /** A stop invalidates the session even when resume replaces the null snapshot before the next poll. */
    private volatile long generation;
    /** Guarded by the singleton monitor until the worker observes a stop request and retires. */
    private Thread worker;
    private boolean shuttingDown;

    /**
     * Immutable disclosure decision for one client tick. Public labels use English
     * independently of the Minecraft interface language.
     * The constructor trusts its inputs. Use {@link #create} for values obtained from a game session.
     *
     * @param details public game label, permitted world name or server line
     * @param name permitted profile name, or {@code null} to omit the state line
     */
    record Activity(String details, String name) {
        /**
         * Filters each field independently. A local world takes precedence over a stale address.
         * The address filter checks characters and length only. It can admit private IP addresses.
         *
         * @param showServer whether world name or address disclosure is enabled
         * @param worldName integrated world's display name, or {@code null} outside a local world
         * @param address candidate host and optional port, or {@code null} outside an eligible session
         * @param showName whether profile disclosure is enabled
         * @param nickname candidate profile name, or {@code null} without a player
         * @return a new snapshot omitting addresses outside the host alphabet or length range (1 to 112)
         *         and names outside 1 to 16 ASCII letters, digits or underscores
         */
        static Activity create(boolean showServer, String worldName, String address,
                               boolean showName, String nickname) {
            String details = "In game";
            if (showServer && worldName != null) {
                details = worldDetails(worldName);
            } else if (showServer && address != null && HOST.matcher(address).matches()) {
                details = "Server: " + address;
            }
            return new Activity(details, showName && nickname != null && NAME.matcher(nickname).matches() ? nickname : null);
        }

        /**
         * Keeps the English label and the original world name on one line.
         * Limits the full field to 128 UTF-8 bytes at a code point boundary.
         *
         * @param name display name from world data, never the save directory
         * @return the mode alone if the display name contains no printable text
         */
        private static String worldDetails(String name) {
            String prefix = "Singleplayer: ";
            var line = new StringBuilder(prefix);
            int remaining = 128 - prefix.length();
            for (int i = 0; i < name.length();) {
                int cp = name.codePointAt(i);
                i += Character.charCount(cp);
                if (Character.isISOControl(cp) || cp == 0x2028 || cp == 0x2029) cp = ' ';
                int bytes = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
                if (bytes > remaining) break;
                remaining -= bytes;
                line.appendCodePoint(cp);
            }
            String title = line.substring(prefix.length()).strip();
            return title.isEmpty() ? "Singleplayer" : prefix + title;
        }
    }

    /**
     * Samples the local session on the client thread at the end of a tick.
     * Disabled or gated clients request disconnection. An enabled client without a player
     * and level advertises only the game. Integrated servers, LAN entries and Realms
     * are ineligible for address disclosure. The next eligible tick resumes publication after panic.
     *
     * @param client client whose live player and server references stay on this thread
     */
    public void tick(Minecraft client) {
        if (!RuntimeGate.canRunClientLogic() || !MainConfig.get().discordEnabled()) {
            if (desired != null) stop();
            return;
        }
        MainConfig config = MainConfig.get();
        boolean playing = client.player != null && client.level != null;
        boolean showSession = playing && config.discordShowServer();
        var local = showSession ? client.getSingleplayerServer() : null;
        String worldName = local == null ? null : Objects.toString(local.getWorldData().getLevelName(), "");
        var server = showSession && local == null ? client.getCurrentServer() : null;
        String address = server != null && !server.isLan() && !server.isRealm() ? server.ip : null;
        String name = playing && config.discordShowName() ? client.player.getGameProfile().name() : null;
        request(Activity.create(showSession, worldName, address,
                config.discordShowName(), name));
    }

    /**
     * Reads the latest desktop RPC snapshot without waiting for Discord.
     *
     * @return empty while disconnected, disabled or awaiting the initial lookup
     */
    public Optional<DiscordUser> currentUser() {
        return Optional.ofNullable(user);
    }

    @Override public String id() { return "discord-presence"; }
    /**
     * Requests asynchronous withdrawal on either panic transition.
     *
     * @param context runtime transition that suspended publication
     */
    @Override public void shutdown(RuntimeShutdownContext context) { stop(); }
    /**
     * Requests withdrawal without waiting for Discord or joining the daemon.
     * A pending write may finish. A rapid resume still requires the worker to
     * close the previous client first. Process exit can interrupt cleanup.
     */
    public void stop() { request(null); }

    /** Only the worker may drop the SDK client. It needs this monitor to retire. */
    public void shutdown() {
        Thread retiring;
        synchronized (this) {
            shuttingDown = true;
            stop();
            retiring = worker;
        }
        if (retiring == null || retiring == Thread.currentThread()) return;
        try {
            retiring.join(1500L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Coalesces equal snapshots under the worker monitor. A changed request wakes the
     * current worker or starts one for the first active snapshot.
     *
     * @param next latest disclosure decision, or {@code null} to retire the connection
     */
    private synchronized void request(Activity next) {
        if (shuttingDown && next != null) return;
        if (Objects.equals(desired, next)) return;
        desired = next;
        if (next == null) {
            generation++;
            user = null;
        }
        if (worker == null && next != null) {
            worker = Thread.ofPlatform().daemon().name("Combatant Discord").start(this::run);
        }
        notifyAll();
    }

    /**
     * Polls SDK callbacks every 100 ms on a single daemon. Observing a stop
     * triggers a best-effort clear before close. SDK failures discard the session and
     * defer reconnection for up to 15 seconds while the original request remains current.
     */
    private void run() {
        DiscordSdk.Api api = desktopSdk();
        if (api == null) {
            synchronized (this) {
                worker = null;
            }
            return;
        }
        boolean reportedFailure = false;
        while (true) {
            Activity initial;
            long sessionGeneration;
            synchronized (this) {
                initial = desired;
                sessionGeneration = generation;
                if (initial == null) {
                    worker = null;
                    return;
                }
            }
            try (var sdk = new DiscordSdkSession(api)) {
                boolean announced = false;
                while (true) {
                    Activity current = desired;
                    if (current == null || sessionGeneration != generation) break;
                    if (sdk.update(current) && !announced) {
                        LOG.info("Discord acknowledged Combatant Client activity via Social SDK");
                        announced = true;
                        reportedFailure = false;
                    }
                    DiscordUser snapshot = sdk.pollUser(System.nanoTime());
                    synchronized (this) {
                        if (sessionGeneration != generation) break;
                        user = snapshot;
                    }
                    pause(current, 100);
                }
            } catch (IOException | RuntimeException | LinkageError unavailable) {
                user = null;
                // Native errors and parser messages can contain private payload fragments.
                if (!reportedFailure) {
                    LOG.debug("Discord activity unavailable ({}), retrying", unavailable.getClass().getSimpleName());
                    reportedFailure = true;
                }
                pause(initial, 15000);
            }
        }
    }

    /** Returns the native binding or null when the distribution lacks a usable desktop SDK. */
    private static DiscordSdk.Api desktopSdk() {
        var image = DiscordSdk.current();
        if (image == null) return null;
        try {
            return image.load();
        } catch (IOException | LinkageError | RuntimeException failure) {
            LOG.warn("Discord Social SDK unavailable ({}), presence disabled", failure.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Waits only if no replacement arrived during I/O. Interruption requests shutdown.
     *
     * @param expected snapshot identity observed before the operation
     * @param millis positive wait interval in milliseconds
     */
    private synchronized void pause(Activity expected, long millis) {
        if (desired != expected) return;
        try {
            wait(millis);
        } catch (InterruptedException interrupted) {
            stop();
        }
    }
}
