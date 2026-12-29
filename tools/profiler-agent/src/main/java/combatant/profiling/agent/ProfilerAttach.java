/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import com.sun.tools.attach.VirtualMachine;

import java.nio.file.Path;

/** The Attach API requires a separate JVM. Only the launching dev client is a target. */
public final class ProfilerAttach {
    private ProfilerAttach() {}

    public static void main(String[] args) throws Exception {
        var parent = ProcessHandle.current().parent().orElseThrow();
        Path agent = Path.of(ProfilerAttach.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var vm = VirtualMachine.attach(Long.toString(parent.pid()));
        try {
            vm.loadAgent(agent.toString());
        } finally {
            vm.detach();
        }
    }
}
