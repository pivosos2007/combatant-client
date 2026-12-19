/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.anticheat.profiles.IntaveProfile;
import combatant.client.anticheat.profiles.MatrixProfile;
import combatant.client.anticheat.profiles.NcpProfile;
import combatant.client.anticheat.profiles.PolarProfile;
import combatant.client.anticheat.profiles.VerusAndSpartanProfile;
import combatant.client.anticheat.profiles.VulcanProfile;
import combatant.client.anticheat.profiles.WatchdogProfile;

import java.util.List;
import java.util.function.Consumer;

/**
 * Orchestrates running one or more {@link AntiCheatProfile}s over a deterministic scenario.
 */
public final class AntiCheatSuite {
    private final List<AntiCheatProfile> profiles;

    private AntiCheatSuite(List<AntiCheatProfile> profiles) {
        this.profiles = List.copyOf(profiles);
    }

    public static AntiCheatSuite allProfiles() {
        return new AntiCheatSuite(List.of(
                new GrimAcProfile(),
                new VulcanProfile(),
                new PolarProfile(),
                new IntaveProfile(),
                new MatrixProfile(),
                new NcpProfile(),
                new WatchdogProfile(),
                new VerusAndSpartanProfile()
        ));
    }

    public static AntiCheatSuite of(AntiCheatProfile... profiles) {
        return new AntiCheatSuite(List.of(profiles));
    }

    public AuditReport run(Consumer<HeadlessSession> scenario) {
        HeadlessSession session = new HeadlessSession(profiles);
        scenario.accept(session);
        return session.toReport();
    }
}
