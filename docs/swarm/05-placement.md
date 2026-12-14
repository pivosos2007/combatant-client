# PLC — placement slice (worker W5Placement)

## PLC-01 — AirPlace click cursor now lies on the named UP face, gated by visibility and reach

- Files: src/main/java/combatant/client/features/module/modules/player/AirPlace.java:35-36, AirPlace.java:208-218
- Problem: tryPlaceBlock built the hit cursor at cell center (lastPos.y + 0.5) while naming Direction.UP, whose plane is lastPos.y + 1.0 — cursor 0.5 below the named face. No face-plane check existed: sending when both eyes are below lastPos.y + 1 means naming a hidden UP face by FaceVisibility's own rule (FaceVisibility.java:54). No reach check: updateTarget ray length is the distance setting (3–6, default 5, AirPlace.java:48-49) while vanilla blockInteractionRange is 4.5, so cells beyond reach were clicked.
- Change: cursor y set to lastPos.y + 1.0; send gated on FaceVisibility.isVisible(player, lastPos, UP) and BlockInteractionPipeline.pointWithinReach(player, hitVec, player.blockInteractionRange()).
- Why this way: reuses the two existing gates other placement paths use (e.g. AutoAnchorInteractionUtil.java:186-192). Rejected switching to mc.gameMode.useItemOn: it routes through BlockPlacementInputEvent and client place prediction, changing feature semantics unverified in-game; see Needs coordinator for the sequence issue that path would also solve.
- Risk: placements at settings distance > 4.5 or with eyes below the face plane no longer send (previously sent and strict servers reject them). Verified statically: isVisible(LocalPlayer, BlockPos, Direction) exists at FaceVisibility.java:54; pointWithinReach at BlockInteractionPipeline.java (point overload); blockInteractionRange() used elsewhere (Scaffold.java traceScaffoldTarget).
- Verification: read FaceVisibility and Pipeline signatures; read AutoAnchor gates as precedent; traced tryPlaceBlock callers (handleTick edge on use key, AirPlace.java:144-146).

## PLC-02 — Edge-point scoring measured distance in the wrong coordinate frame

- Files: src/main/java/combatant/client/util/block/scaffold/ScaffoldFacePositionFactory.java:371-376
- Problem: edgeDistanceScore subtracted blockPosition from player position (a local offset near origin, e.g. (0.3, 0.0, -0.2)) and measured world-space face points (e.g. x≈1000) against it. The max-distance pick in chooseEdgePoint therefore maximized distance from world origin area, not from the player — at large coordinates the player-relative differences (≤1 block) vanish under the ~1000-block offset squared.
- Change: score against the factory's world-space eyePos field (ScaffoldFacePositionFactory.java:32,54), the same reference the rest of the class uses for aiming.
- Why this way: eyePos is already the placement eye (callers pass placementEyePos); rejected fixing the subtraction to world feet position, which would ignore the passed placement eye.
- Risk: EDGE_POINT mode picks a different (now genuinely farthest-from-player) edge point. Static check: eyePos field and all internal uses confirmed by grep; null-player guard retained.
- Verification: read chooseEdgePoint/edgeDistanceScore and constructor; grep eyePos uses.

## PLC-03 — Target plan face-plane test now uses the support shape bounds, not the unit cube

- Files: src/main/java/combatant/client/util/block/scaffold/ScaffoldTargetFinder.java:202-214, ScaffoldTargetFinder.java:310-320
- Problem: findBestTargetPlan tested eye visibility against centerOfFace(unit cube) and scored angle to the cube face center, ignoring the actual support shape that findTargetPointOnFace later uses. Bottom slab (shape maxY = pos.y + 0.5): eye at pos.y + 0.9 is in front of the real UP face but behind the cube plane pos.y + 1.0, so UP was wrongly skipped. Inset post shapes had the converse error on side faces.
- Change: fetch support shape bounds in findBestTargetPlan, test ScaffoldPlacementGeometry.outwardDistance(eyePos, direction, bounds), and score angle to the bounds face center. Empty shapes skip the direction (mirrors the existing empty check in findTarget). Removed now-unused pointsAwayFromPlayer and the BlockPos centerOfFace.
- Why this way: bounds union matches the convention Scaffold.supportShape already uses for strict geometry. Rejected per-sub-box testing: plan selection picks one direction before point search; union bounds are the same approximation ScaffoldPlacementGeometry uses, and findTargetPointOnFace still chooses the exact point per sub-box.
- Risk: multi-box shapes (stairs) keep cube-like union planes for some faces — no worse than before. Directions with empty shape (e.g. replaceable tall grass in REPLACE_EXISTING_BLOCK) now skip earlier; findTarget already continued on empty shape after plan selection, so outcome is unchanged. Static check: outwardDistance(Vec3, Direction, AABB) verified at ScaffoldPlacementGeometry.java:54-63; AABB/CollisionContext imports already present in ScaffoldTargetFinder.
- Verification: read findBestTargetPlan, findTarget empty-shape continue, outwardDistance body; grep removed helpers had no other callers in file.

## PLC-04 — Press ledger reset no longer re-registers an already-queued press as fresh

- Files: src/main/java/combatant/client/features/module/modules/player/AccuratePlacementPressLedger.java:13-31
- Problem: reset() zeroed observed. clearAccuratePlacement (NoDelay.java, calls accuratePresses.reset()) runs inside processAccurateTarget after observe() already returned fresh for the current press (level-change path: clear then continue processing with those clicks). The next observe — startUseItem snapshot of the same queued press — then computed fresh = count − 0 again, double-registering one physical press (freshPress resets controller backfill/attempted sites, enabling a second placement attempt).
- Change: reset() sets baselinePending; next observe() adopts the count as baseline and returns 0 once.
- Why this way: discarded alternative (keep observed unchanged) would count presses queued before a reset (e.g. pressed while accurate placement unavailable, then world change) as fresh on re-enable. Baseline semantics guarantee no re-registration after any clear path.
- Risk: a genuinely new press arriving between reset and the next observe is swallowed once (returns 0); vanilla startUse still places it, and held-key auto placement via controller select on new targets is unaffected. Static check: all reset callers go through clearAccuratePlacement in NoDelay (grep); ledger has no other state.
- Verification: traced NoDelay observe/process/clear call paths (onCrosshairTarget pick observe, onAccurateInput startUse observe, clearAccuratePlacement reset); confirmed MinecraftMixin snapshot semantics (useClickCount set before consume in handleKeybinds path).

## Unverified

- AirPlace prediction sequence: AirPlace keeps a private sequence++ counter duplicating vanilla MultiPlayerGameMode's pending sequence namespace (ack correlation by sequence, cf. PlacementTracker capturedSequence). Proper fix needs a pendingSequence accessor in mixins/accessors/MultiPlayerGameModeAccessor.java (not owned) or routing through mc.gameMode.useItemOn (changes prediction/event routing). Not runtime-verified either way.
- FaceVisibility.serverEyePosition uses current eye height with last-sent feet; if pose (eye height) changed since the last movement packet, the server-eye estimate is off. Pose-in-move-packet semantics in 26.3 not verified from repo; left unchanged.
- ScaffoldPlacementGeometry.isSafe checks eyeNow only. At Scaffold's tick-head callback current position should equal last-sent, but this timing was reasoned from comments, not runtime-traced. No change made.
- ScaffoldMovementPrediction.collectCollisionBoundingBoxes scans y only up to unionBox.minY: reads as intentional support-only search; intent unverified, left unchanged.
- ScaffoldFacePositionFactory.Face.random inverts t for y vs x/z: caller passes uniform randomRange(-1,1) per call (Scaffold.java:2030,2055), so distribution is uniform either way; correlation across axes judged cosmetic, left unchanged.
- MiningSurfaceSamples WEST/EAST axis order checked against BlockAimResolver tangent computation: u maps z, v maps y on both sides; consistent, no defect found.

## Needs coordinator

- AirPlace sequence namespace (above): add pendingSequence accessor to MultiPlayerGameModeAccessor and have AirPlace send ++sequence via it, or approve routing AirPlace through mc.gameMode.useItemOn.
- AutoAnchorInteractionUtil allowAirPlace path (combat/autoanchor/, not owned): getInteractResult routes allowAirPlace=true to clicking the anchor cell itself (AutoAnchorInteractionUtil.java:57-62) even when no anchor block exists there; comment acknowledges GrimAC AirLiquidPlace rejection. Cursor/visibility/reach gates on that path are otherwise correct (lines 186-220 pattern). Decide whether air-place should be removed or kept as explicit opt-in.
- Scaffold.java (player/, not owned) traceScaffoldTarget uses Math.max(player.blockInteractionRange(), player.entityInteractionRange()) for its placement ray (Scaffold.java:1380s), exceeding BlockInteractionPipeline.trace ranges used elsewhere; verify intent (possible FarPlace exposure beyond block reach).
- Dead code the available tools cannot delete: ScaffoldInteractionTarget.java and ScaffoldInteractionTargetFinder.java have zero callers in src (grep) — delete both files. ScaffoldFacePositionFactory.Face.samplePoints() (line ~488) is private and never called — delete the method.
