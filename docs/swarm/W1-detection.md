# W1 detection slice (coordinator-taken after 3 worker 401 failures)

## DET-1 - Ping rate must not dilute over idle time after last ping
- Files: src/main/java/combatant/client/features/module/modules/misc/serverutil/AntiCheatFingerprint.java:82-86, src/test/java/combatant/client/features/module/modules/misc/serverutil/AntiCheatFingerprintTest.java:71-81
- Problem: verdict(nowMs) computed rate over (now-start), including idle tail after last ping. Identical evidence flipped RANDOM_ID_PINGS to UNKNOWN as evaluation time advanced.
- Change: rate window ends at lastMs when total > 0; nowMs only bounds silence window when total == 0. Regression test idleTimeAfterLastPingDoesNotDiluteRate.
- Why this way: rate describes observed ping cadence; silence detection already owns the zero-sample case. Alternative (decay counters) rejected: larger state change, same user-visible defect.
- Risk: verdict before any ping unchanged (total==0 path). Existing tests assert kinds at flow times; none asserted diluted rates.
- Verification: pending coordinator build (single gradle run after wave joins).

## Unverified
- No in-game run; classifier is pure statistics over ClientboundPingPacket ids, unit test is the evidence.
