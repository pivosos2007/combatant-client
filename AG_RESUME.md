# diff stat
 .../features/module/modules/movement/Timer.java    |  26 +++--
 .../client/util/aiming/RequestHandler.java         |  14 ++-
 .../client/util/aiming/RotationManager.java        |  28 ++++-
 .../combatant/client/util/aiming/RotationUtil.java |  25 ++++-
 .../client/util/aiming/data/Rotation.java          |  58 +++++++---
 .../client/util/combat/ExplosionDamageRules.java   |  34 +++++-
 .../client/util/combat/SprintController.java       |  89 +++++++++++----
 .../client/util/network/BacktrackController.java   |  67 +++++++----
 .../client/util/network/BlinkManager.java          |  84 ++++++++++++--
 .../client/util/network/FakeLagController.java     |  56 ++++++++--
 .../combatant/client/util/player/MovementUtil.java |  51 ++++++---
 .../client/util/target/TargetingUtil.java          | 104 +++++++++++++----
 .../client/util/time/TimerController.java          |  23 +++-
 .../client/util/world/ExplosionDamageUtil.java     | 123 +++++++++++++++------
 14 files changed, 609 insertions(+), 173 deletions(-)

# diff
diff --git a/src/main/java/combatant/client/features/module/modules/movement/Timer.java b/src/main/java/combatant/client/features/module/modules/movement/Timer.java
index e4bea930..2b8b51a0 100644
--- a/src/main/java/combatant/client/features/module/modules/movement/Timer.java
+++ b/src/main/java/combatant/client/features/module/modules/movement/Timer.java
@@ -28,6 +28,7 @@ import combatant.client.features.module.ModuleSubcategory;
 import combatant.client.input.CombatantInput;
 import combatant.client.input.InputScope;
 import combatant.client.util.player.MovementUtil;
+import combatant.client.runtime.RuntimeGate;
 
 @ModuleInfo(
         id = "timer",
@@ -81,10 +82,17 @@ public class Timer extends Module {
         return Mth.clamp(energy, 0f, 1f);
     }
 
+    public static float sanitizeTimerSpeed(float speed) {
+        return Float.isFinite(speed) ? Mth.clamp(speed, 0.1f, 20.0f) : 1.0f;
+    }
+
     public static float getTickTimer() {
-        float controllerTimer = TimerController.getTimerSpeed();
-        if (tickTimer != 1f) return tickTimer;
-        return externalTickTimer == 1f ? controllerTimer : externalTickTimer;
+        if (!RuntimeGate.canRunClientLogic()) {
+            return 1f;
+        }
+        float controllerTimer = sanitizeTimerSpeed(TimerController.getTimerSpeed());
+        if (tickTimer != 1f) return sanitizeTimerSpeed(tickTimer);
+        return externalTickTimer == 1f ? controllerTimer : sanitizeTimerSpeed(externalTickTimer);
     }
 
     public static void setExternalTickTimer(float timer) {
@@ -129,6 +137,10 @@ public class Timer extends Module {
     @Override
     public void onDisable() {
         GaugeRegistry.removeOwner("timer");
+        CombatantInput.bindings().unbind(boostBindingName());
+        lastBoostCombo = "NONE";
+        lastSetbackTime = 0L;
+        cancelTime = 0L;
         lastGaugeFill = Float.NaN;
         lastGaugeMode = null;
         lastGaugeChangeNanos = 0L;
@@ -200,14 +212,14 @@ public class Timer extends Module {
         ensureBoostBind();
 
         switch (mode.get()) {
-            case NORMAL -> tickTimer = speed.get().floatValue();
+            case NORMAL -> tickTimer = sanitizeTimerSpeed(speed.get().floatValue());
             case MATRIX -> {
                 if (!MovementUtil.isMoving()) {
                     tickTimer = 1f;
                     return;
                 }
 
-                tickTimer = Math.max(speed.get().floatValue(), 1f);
+                tickTimer = sanitizeTimerSpeed(Math.max(speed.get().floatValue(), 1f));
 
                 float drain = timerEnergyCost(Mode.MATRIX);
                 if (energy > 0f && energy >= drain) {
@@ -223,7 +235,7 @@ public class Timer extends Module {
                     return;
                 }
 
-                tickTimer = Math.max(speed.get().floatValue(), 1f);
+                tickTimer = sanitizeTimerSpeed(Math.max(speed.get().floatValue(), 1f));
                 energy = Mth.clamp(energy - drain, 0f, 1f);
             }
             case SHIFT -> tickTimer = 1f;
@@ -239,7 +251,7 @@ public class Timer extends Module {
                 boolean canBoost = held && !setbackRecent && kMax > 0 && vulcanFastCount < kMax;
 
                 if (canBoost) {
-                    tickTimer = Math.max(s, 1f);
+                    tickTimer = sanitizeTimerSpeed(Math.max(s, 1f));
                     vulcanEvalWindow(true);
                 } else {
                     tickTimer = 1f;
diff --git a/src/main/java/combatant/client/util/aiming/RequestHandler.java b/src/main/java/combatant/client/util/aiming/RequestHandler.java
index 9de3aeee..7587628b 100644
--- a/src/main/java/combatant/client/util/aiming/RequestHandler.java
+++ b/src/main/java/combatant/client/util/aiming/RequestHandler.java
@@ -27,7 +27,7 @@ public final class RequestHandler<T> {
 
     private final PriorityBlockingQueue<Request<T>> activeRequests =
             new PriorityBlockingQueue<>(11, Comparator.comparingInt((Request<T> req) -> req.priority).reversed());
-    private int currentTick = 0;
+    private long currentTick = 0L;
 
     private static boolean isProviderRunning(Object provider) {
         return !(provider instanceof Module module) || module.isEnabled();
@@ -46,7 +46,9 @@ public final class RequestHandler<T> {
         if (request == null) return;
 
         activeRequests.removeIf(existing -> existing.provider == request.provider);
-        request.expiresIn += currentTick;
+        long duration = Math.max(0L, request.expiresIn);
+        request.expiresAt = (currentTick > Long.MAX_VALUE - duration)
+                ? Long.MAX_VALUE : currentTick + duration;
         activeRequests.add(request);
     }
 
@@ -56,7 +58,7 @@ public final class RequestHandler<T> {
      */
     public Request<T> getActiveRequest() {
         Request<T> top = activeRequests.peek();
-        while (top != null && (top.expiresIn <= currentTick || !isProviderRunning(top.provider))) {
+        while (top != null && (top.expiresAt <= currentTick || !isProviderRunning(top.provider))) {
             activeRequests.poll();
             top = activeRequests.peek();
         }
@@ -75,7 +77,7 @@ public final class RequestHandler<T> {
 
     public void clear() {
         activeRequests.clear();
-        currentTick = 0;
+        currentTick = 0L;
     }
 
     public boolean clear(Object provider) {
@@ -89,10 +91,12 @@ public final class RequestHandler<T> {
         private final int priority;
         private final Object provider;
         private final T value;
-        private int expiresIn;
+        private final int expiresIn;
+        private long expiresAt;
 
         public Request(int expiresIn, int priority, Object provider, T value) {
             this.expiresIn = expiresIn;
+            this.expiresAt = expiresIn;
             this.priority = priority;
             this.provider = provider;
             this.value = value;
diff --git a/src/main/java/combatant/client/util/aiming/RotationManager.java b/src/main/java/combatant/client/util/aiming/RotationManager.java
index b7d3b74f..e2ca61bb 100644
--- a/src/main/java/combatant/client/util/aiming/RotationManager.java
+++ b/src/main/java/combatant/client/util/aiming/RotationManager.java
@@ -32,6 +32,7 @@ import combatant.client.mixininterface.ILocalPlayer;
 import combatant.client.mixins.accessors.EntityInvoker;
 import combatant.client.util.aiming.data.Rotation;
 import combatant.client.util.aiming.features.MovementCorrection;
+import combatant.client.runtime.RuntimeGate;
 
 /**
  * Rotation manager adapted from LiquidBounce.
@@ -53,6 +54,7 @@ public final class RotationManager {
     private Rotation actualServerRotation = Rotation.ZERO;
     private Rotation theoreticalServerRotation = Rotation.ZERO;
     private int lastLifecycleAge = Integer.MIN_VALUE;
+    private Object lastLifecyclePlayer;
 
     private RotationManager() {
     }
@@ -303,6 +305,8 @@ public final class RotationManager {
         previousRotation = null;
         smoothReturnActive = false;
         smoothReturnTicks = 0;
+        lastLifecycleAge = Integer.MIN_VALUE;
+        lastLifecyclePlayer = null;
     }
 
     public void clear(Object provider) {
@@ -357,6 +361,7 @@ public final class RotationManager {
 
     @EventHandler
     public void onSync(EventSync e) {
+        if (!RuntimeGate.canRunClientLogic()) return;
         RotationTarget activeRotationTarget = getActiveRotationTarget();
         if (activeRotationTarget == null || currentRotation == null) return;
 
@@ -365,6 +370,7 @@ public final class RotationManager {
 
     @EventHandler(priority = 100)
     public void onVelocityStrafe(PlayerVelocityStrafe event) {
+        if (!RuntimeGate.canRunClientLogic()) return;
         RotationTarget active = getActiveRotationTarget();
         if (active == null) return;
         if (active.movementCorrection == MovementCorrection.OFF) {
@@ -410,12 +416,32 @@ public final class RotationManager {
         actualServerRotation = rot;
     }
 
+    void syncLifecyclePlayer(Object playerIdentity, float playerYaw, float playerPitch) {
+        if (playerIdentity == null) {
+            lastLifecycleAge = Integer.MIN_VALUE;
+            lastLifecyclePlayer = null;
+            return;
+        }
+        if (playerIdentity != lastLifecyclePlayer) {
+            clear();
+            Rotation reset = new Rotation(
+                    Float.isFinite(playerYaw) ? playerYaw : 0.0f,
+                    Float.isFinite(playerPitch) ? Mth.clamp(playerPitch, -90.0f, 90.0f) : 0.0f,
+                    true
+            );
+            actualServerRotation = reset;
+            theoreticalServerRotation = reset;
+            lastLifecyclePlayer = playerIdentity;
+        }
+    }
+
     public void runTickLifecycle() {
         LocalPlayer player = player();
         if (player == null) {
-            lastLifecycleAge = Integer.MIN_VALUE;
+            syncLifecyclePlayer(null, 0.0f, 0.0f);
             return;
         }
+        syncLifecyclePlayer(player, player.getYRot(), player.getXRot());
 
         if (player.tickCount == lastLifecycleAge) {
             return;
diff --git a/src/main/java/combatant/client/util/aiming/RotationUtil.java b/src/main/java/combatant/client/util/aiming/RotationUtil.java
index 1e77feef..a45aea29 100644
--- a/src/main/java/combatant/client/util/aiming/RotationUtil.java
+++ b/src/main/java/combatant/client/util/aiming/RotationUtil.java
@@ -31,13 +31,18 @@ public enum RotationUtil {
      */
     public static double gcd() {
         Minecraft mc = Minecraft.getInstance();
-        if (mc == null) return 0.0;
+        if (mc == null || mc.options == null || mc.options.sensitivity() == null) return 0.0;
         double sens = mc.options.sensitivity().get();
         double f = sens * 0.6 + 0.2;
         return f * f * f * 8.0 * 0.15;
     }
 
     public static float[] getRotations(Vec3 from, Vec3 to) {
+        if (from == null || to == null
+                || !Double.isFinite(from.x) || !Double.isFinite(from.y) || !Double.isFinite(from.z)
+                || !Double.isFinite(to.x) || !Double.isFinite(to.y) || !Double.isFinite(to.z)) {
+            return new float[]{0.0f, 0.0f};
+        }
         double dx = to.x - from.x;
         double dy = to.y - from.y;
         double dz = to.z - from.z;
@@ -45,6 +50,9 @@ public enum RotationUtil {
 
         float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
         float pitch = (float) (-Math.toDegrees(Math.atan2(dy, distXZ)));
+        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
+            return new float[]{0.0f, 0.0f};
+        }
         return new float[]{wrapDegrees(yaw), Mth.clamp(wrapDegrees(pitch), -90.0f, 90.0f)};
     }
 
@@ -73,11 +81,22 @@ public enum RotationUtil {
     public static int estimateTicksToReach(float currentYaw, float currentPitch,
                                            float targetYaw, float targetPitch,
                                            float maxTurnPerTick) {
-        if (maxTurnPerTick <= 0.0f) return 1;
+        if (!Float.isFinite(maxTurnPerTick) || maxTurnPerTick <= 0.0f
+                || !Float.isFinite(currentYaw) || !Float.isFinite(currentPitch)
+                || !Float.isFinite(targetYaw) || !Float.isFinite(targetPitch)) {
+            return 1;
+        }
         float yawDiff = Math.abs(angleDifference(currentYaw, targetYaw));
         float pitchDiff = Math.abs(angleDifference(currentPitch, targetPitch));
         float maxDiff = Math.max(yawDiff, pitchDiff);
-        return Math.max(1, (int) Math.ceil(maxDiff / maxTurnPerTick));
+        if (!Float.isFinite(maxDiff)) {
+            return 1;
+        }
+        double ticks = Math.ceil(maxDiff / maxTurnPerTick);
+        if (!Double.isFinite(ticks) || ticks >= Integer.MAX_VALUE) {
+            return Integer.MAX_VALUE;
+        }
+        return Math.max(1, (int) ticks);
     }
 
     public static Vec3 getRotationVector(float pitch, float yaw) {
diff --git a/src/main/java/combatant/client/util/aiming/data/Rotation.java b/src/main/java/combatant/client/util/aiming/data/Rotation.java
index 36b442b0..e5568ac2 100644
--- a/src/main/java/combatant/client/util/aiming/data/Rotation.java
+++ b/src/main/java/combatant/client/util/aiming/data/Rotation.java
@@ -33,17 +33,29 @@ public record Rotation(float yaw, float pitch, boolean isNormalized) {
     }
 
     public static Rotation lookingAt(Vec3 point, Vec3 from) {
+        if (point == null || from == null) {
+            return Rotation.ZERO;
+        }
         return fromRotationVec(point.subtract(from));
     }
 
     public static Rotation fromRotationVec(Vec3 lookVec) {
+        if (lookVec == null) {
+            return Rotation.ZERO;
+        }
         return fromRotationVec(lookVec.x, lookVec.y, lookVec.z);
     }
 
     public static Rotation fromRotationVec(double diffX, double diffY, double diffZ) {
+        if (!Double.isFinite(diffX) || !Double.isFinite(diffY) || !Double.isFinite(diffZ)) {
+            return Rotation.ZERO;
+        }
         float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0f);
         float pitch = Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(diffY, Math.hypot(diffX, diffZ))));
-        return new Rotation(yaw, pitch, false);
+        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
+            return Rotation.ZERO;
+        }
+        return new Rotation(yaw, Mth.clamp(pitch, -90.0f, 90.0f), false);
     }
 
     private static float clamp(float v, float low, float high) {
@@ -76,13 +88,9 @@ public record Rotation(float yaw, float pitch, boolean isNormalized) {
      * Fixes GCD and modulo 360 at yaw.
      */
     public Rotation normalize() {
-        if (isNormalized) return this;
-
-        double gcd = RotationUtil.gcd();
-        if (gcd <= 0.0) {
-            float ny = yaw;
-            float np = pitch;
-            return new Rotation(ny, Mth.clamp(np, -90.0f, 90.0f), true);
+        if (isNormalized && Float.isFinite(yaw) && Float.isFinite(pitch)
+                && pitch >= -90.0f && pitch <= 90.0f) {
+            return this;
         }
 
         Rotation base = RotationManager.INSTANCE.getServerRotation();
@@ -94,20 +102,33 @@ public record Rotation(float yaw, float pitch, boolean isNormalized) {
                 base = Rotation.ZERO;
             }
         }
+        float baseYaw = Float.isFinite(base.yaw) ? base.yaw : 0.0f;
+        float basePitch = Float.isFinite(base.pitch) ? Mth.clamp(base.pitch, -90.0f, 90.0f) : 0.0f;
+        Rotation safeBase = (baseYaw == base.yaw && basePitch == base.pitch)
+                ? base : new Rotation(baseYaw, basePitch, true);
 
-        RotationDelta diff = base.rotationDeltaTo(this);
+        float targetYaw = Float.isFinite(yaw) ? yaw : baseYaw;
+        float targetPitch = Float.isFinite(pitch) ? Mth.clamp(pitch, -90.0f, 90.0f) : basePitch;
+
+        double gcd = RotationUtil.gcd();
+        if (gcd <= 0.0 || !Double.isFinite(gcd)) {
+            return new Rotation(targetYaw, targetPitch, true);
+        }
+
+        RotationDelta diff = safeBase.rotationDeltaTo(new Rotation(targetYaw, targetPitch, false));
         float g1 = quantizeDelta(diff.deltaYaw(), (float) gcd);
         float g2 = quantizeDelta(diff.deltaPitch(), (float) gcd);
         // Avoid exact 0-pitch delta during large horizontal snaps (Vulcan Aim D / G) while staying on the GCD grid.
-        if (Math.abs(g1) > 2.75f && g2 == 0.0f && Math.abs(base.pitch) < 85.0f) {
+        if (Math.abs(g1) > 2.75f && g2 == 0.0f && Math.abs(safeBase.pitch) < 85.0f) {
             g2 = (diff.deltaPitch() >= 0.0f ? 1.0f : -1.0f) * (float) gcd;
         }
         // Vulcan Aim B: yaw delta that is a multiple of 0.5 (mod 0.25 and mod 0.1 both zero) is flagged; nudge one gcd step.
         if (Math.abs(g1) > 0.0f && Math.abs(Math.IEEEremainder(g1, 0.5f)) < 1.0e-4f) {
             g1 += (g1 >= 0.0f ? 1.0f : -1.0f) * (float) gcd;
         }
-        float ny = base.yaw + g1;
-        float np = Mth.clamp(base.pitch + g2, -90.0f, 90.0f);
+        float ny = Float.isFinite(safeBase.yaw + g1) ? safeBase.yaw + g1 : targetYaw;
+        float rawPitch = safeBase.pitch + g2;
+        float np = Float.isFinite(rawPitch) ? Mth.clamp(rawPitch, -90.0f, 90.0f) : targetPitch;
         return new Rotation(ny, np, true);
     }
 
@@ -123,14 +144,21 @@ public record Rotation(float yaw, float pitch, boolean isNormalized) {
     }
 
     public Rotation towardsLinear(Rotation other, float horizontalFactor, float verticalFactor) {
+        if (other == null || !Float.isFinite(this.yaw) || !Float.isFinite(this.pitch)
+                || !Float.isFinite(other.yaw) || !Float.isFinite(other.pitch)) {
+            return this;
+        }
+        float safeHorizontal = Float.isFinite(horizontalFactor) ? Math.max(0.0f, horizontalFactor) : 0.0f;
+        float safeVertical = Float.isFinite(verticalFactor) ? Math.max(0.0f, verticalFactor) : 0.0f;
+
         RotationDelta diff = rotationDeltaTo(other);
         float rotationDifference = diff.length();
-        if (rotationDifference <= 0.0f) {
+        if (!Float.isFinite(rotationDifference) || rotationDifference <= 0.0f) {
             return this;
         }
 
-        float straightLineYaw = Math.abs(diff.deltaYaw() / rotationDifference) * horizontalFactor;
-        float straightLinePitch = Math.abs(diff.deltaPitch() / rotationDifference) * verticalFactor;
+        float straightLineYaw = Math.abs(diff.deltaYaw() / rotationDifference) * safeHorizontal;
+        float straightLinePitch = Math.abs(diff.deltaPitch() / rotationDifference) * safeVertical;
 
         return new Rotation(
                 this.yaw + clamp(diff.deltaYaw(), -straightLineYaw, straightLineYaw),
diff --git a/src/main/java/combatant/client/util/combat/ExplosionDamageRules.java b/src/main/java/combatant/client/util/combat/ExplosionDamageRules.java
index 35e6ce57..e7b3684b 100644
--- a/src/main/java/combatant/client/util/combat/ExplosionDamageRules.java
+++ b/src/main/java/combatant/client/util/combat/ExplosionDamageRules.java
@@ -17,7 +17,9 @@ public final class ExplosionDamageRules {
     }
 
     public static boolean shouldOverrideMinDamage(LivingEntity target, float damage, float faceplaceHealth) {
-        if (target == null) return false;
+        if (target == null || !Float.isFinite(damage) || !Float.isFinite(faceplaceHealth) || damage < 0.0f) {
+            return false;
+        }
         float health = health(target);
         return health <= faceplaceHealth || damage >= health - 0.5f;
     }
@@ -27,7 +29,11 @@ public final class ExplosionDamageRules {
                                                       float damage,
                                                       float selfDamage,
                                                       float maxSelfDamage) {
-        if (player == null || target == null || selfDamage <= maxSelfDamage) return false;
+        if (player == null || target == null
+                || !Float.isFinite(damage) || !Float.isFinite(selfDamage) || !Float.isFinite(maxSelfDamage)
+                || damage < 0.0f || selfDamage <= maxSelfDamage) {
+            return false;
+        }
 
         boolean targetSafe = holdsTotem(target);
         boolean playerSafe = holdsTotem(player);
@@ -43,17 +49,27 @@ public final class ExplosionDamageRules {
     }
 
     public static boolean isSafe(Player player, float selfDamage, boolean overrideDamage) {
-        return player != null && (overrideDamage || selfDamage + 0.5f <= health(player));
+        if (player == null || !Float.isFinite(selfDamage) || selfDamage < 0.0f) {
+            return false;
+        }
+        return overrideDamage || selfDamage + 0.5f <= health(player);
     }
 
     public static <T extends ExplosionDamageCandidate> T selectBest(Iterable<T> candidates,
                                                                     LivingEntity target,
                                                                     float minDamage,
                                                                     float faceplaceHealth) {
+        if (candidates == null || !Float.isFinite(minDamage) || !Float.isFinite(faceplaceHealth)) {
+            return null;
+        }
         T best = null;
         float bestDamage = 0.0f;
         for (T data : candidates) {
-            if (data == null) continue;
+            if (data == null
+                    || !Float.isFinite(data.damage()) || !Float.isFinite(data.selfDamage())
+                    || data.damage() <= 0.0f || data.selfDamage() < 0.0f) {
+                continue;
+            }
             if (!(shouldOverrideMinDamage(target, data.damage(), faceplaceHealth) || data.damage() > minDamage)) continue;
 
             if (best != null
@@ -72,7 +88,15 @@ public final class ExplosionDamageRules {
     }
 
     public static float health(LivingEntity entity) {
-        return entity == null ? 0.0f : entity.getHealth() + entity.getAbsorptionAmount();
+        if (entity == null) {
+            return 0.0f;
+        }
+        float base = entity.getHealth();
+        float abs = entity.getAbsorptionAmount();
+        float safeBase = Float.isFinite(base) && base > 0.0f ? base : 0.0f;
+        float safeAbs = Float.isFinite(abs) && abs > 0.0f ? abs : 0.0f;
+        float total = safeBase + safeAbs;
+        return Float.isFinite(total) ? total : Float.MAX_VALUE;
     }
 
     public static boolean holdsTotem(LivingEntity entity) {
diff --git a/src/main/java/combatant/client/util/combat/SprintController.java b/src/main/java/combatant/client/util/combat/SprintController.java
index dfcd0420..2168e339 100644
--- a/src/main/java/combatant/client/util/combat/SprintController.java
+++ b/src/main/java/combatant/client/util/combat/SprintController.java
@@ -17,6 +17,7 @@ import combatant.client.events.impl.SprintControlEvent;
 import combatant.client.features.module.Modules;
 import combatant.client.features.module.modules.movement.Sprint;
 import combatant.client.mixins.accessors.LocalPlayerAccessor;
+import combatant.client.runtime.RuntimeGate;
 
 /**
  * Shared sprint state/controller layer.
@@ -32,14 +33,67 @@ public final class SprintController {
     private boolean serverSprinting;
     private int blockSprintUntilAge = Integer.MIN_VALUE;
     private int requestedSprintInputUntilAge = Integer.MIN_VALUE;
+    private Object trackedPlayer;
+    private int lastObservedTick = Integer.MIN_VALUE;
 
     private SprintController() {
     }
 
+    void reset() {
+        serverSprinting = false;
+        blockSprintUntilAge = Integer.MIN_VALUE;
+        requestedSprintInputUntilAge = Integer.MIN_VALUE;
+        trackedPlayer = null;
+        lastObservedTick = Integer.MIN_VALUE;
+    }
+
+    void syncPlayerSession(Object playerIdentity, int tickCount) {
+        if (playerIdentity == null) {
+            reset();
+            return;
+        }
+        if (playerIdentity != trackedPlayer || tickCount < lastObservedTick) {
+            reset();
+        }
+        trackedPlayer = playerIdentity;
+        lastObservedTick = tickCount;
+    }
+
+    void seedSprintBlockForTest(Object player, int tickCount, int blockTicks) {
+        if (player == null) return;
+        syncPlayerSession(player, tickCount);
+        int safeBlockTicks = Math.max(1, Math.min(MAX_LEGIT_BLOCK_TICKS, blockTicks));
+        serverSprinting = true;
+        blockSprintUntilAge = Math.max(blockSprintUntilAge, tickCount + safeBlockTicks);
+        requestedSprintInputUntilAge = tickCount + 1;
+    }
+
+    boolean isBlockActiveForSession(Object player, int tickCount) {
+        syncPlayerSession(player, tickCount);
+        return player != null && tickCount < blockSprintUntilAge;
+    }
+
+    boolean isInputRequestedForSession(Object player, int tickCount) {
+        syncPlayerSession(player, tickCount);
+        if (player == null || requestedSprintInputUntilAge == Integer.MIN_VALUE) {
+            return false;
+        }
+        if (tickCount > requestedSprintInputUntilAge) {
+            requestedSprintInputUntilAge = Integer.MIN_VALUE;
+            return false;
+        }
+        return true;
+    }
+
+    boolean isServerSprintingFlag() {
+        return serverSprinting;
+    }
+
     public void requestLegitStop(Minecraft mc, LocalPlayer player, int blockTicks) {
         if (mc == null || player == null) {
             return;
         }
+        syncPlayerSession(player, player.tickCount);
 
         int safeBlockTicks = Math.max(1, Math.min(MAX_LEGIT_BLOCK_TICKS, blockTicks));
 
@@ -107,6 +161,7 @@ public final class SprintController {
         if (mc == null || player == null || !hasForwardMotion) {
             return false;
         }
+        syncPlayerSession(player, player.tickCount);
 
         if (shouldBlockSprint()) {
             return false;
@@ -131,6 +186,7 @@ public final class SprintController {
         if (mc == null || player == null || !hasForwardMotion) {
             return false;
         }
+        syncPlayerSession(player, player.tickCount);
 
         if (shouldBlockSprint() || shouldStopSprintingForControl(player)) {
             return false;
@@ -147,6 +203,9 @@ public final class SprintController {
 
     @EventHandler
     private void onSprintControl(SprintControlEvent event) {
+        if (!RuntimeGate.canRunClientLogic()) {
+            return;
+        }
         Minecraft mc = Minecraft.getInstance();
         LocalPlayer player = mc.player;
 
@@ -196,17 +255,7 @@ public final class SprintController {
             requestedSprintInputUntilAge = Integer.MIN_VALUE;
             return false;
         }
-
-        if (requestedSprintInputUntilAge == Integer.MIN_VALUE) {
-            return false;
-        }
-
-        if (player.tickCount > requestedSprintInputUntilAge) {
-            requestedSprintInputUntilAge = Integer.MIN_VALUE;
-            return false;
-        }
-
-        return true;
+        return isInputRequestedForSession(player, player.tickCount);
     }
 
     public boolean shouldStopSprintingForControl(LocalPlayer player) {
@@ -236,6 +285,9 @@ public final class SprintController {
 
     @EventHandler(priority = 3000)
     private void onPacketSend(PacketEvent.Send event) {
+        if (!RuntimeGate.canRunClientLogic()) {
+            return;
+        }
         if (!(event.getPacket() instanceof ServerboundPlayerCommandPacket command)) {
             return;
         }
@@ -265,24 +317,23 @@ public final class SprintController {
     @EventHandler
     private void onGameTick(GameTickEvent event) {
         Minecraft mc = Minecraft.getInstance();
-
-        if (mc.player != null && mc.level != null) {
+        LocalPlayer player = mc != null ? mc.player : null;
+        if (player == null || mc.level == null) {
+            reset();
             return;
         }
-
-        serverSprinting = false;
-        clearSprintBlock();
-        requestedSprintInputUntilAge = Integer.MIN_VALUE;
+        syncPlayerSession(player, player.tickCount);
     }
 
     private boolean shouldBlockSprint() {
         Minecraft mc = Minecraft.getInstance();
-        LocalPlayer player = mc.player;
+        LocalPlayer player = mc != null ? mc.player : null;
 
         if (player == null) {
+            syncPlayerSession(null, Integer.MIN_VALUE);
             return true;
         }
 
-        return player.tickCount < blockSprintUntilAge;
+        return isBlockActiveForSession(player, player.tickCount);
     }
 }
diff --git a/src/main/java/combatant/client/util/network/BacktrackController.java b/src/main/java/combatant/client/util/network/BacktrackController.java
index 1740cf7e..d7cb0782 100644
--- a/src/main/java/combatant/client/util/network/BacktrackController.java
+++ b/src/main/java/combatant/client/util/network/BacktrackController.java
@@ -87,12 +87,16 @@ public final class BacktrackController {
     }
 
     private static LivingEntity findEnemy(Minecraft mc, double minRange, double maxRange) {
-        if (mc == null || mc.level == null || mc.player == null) {
+        if (mc == null || mc.level == null || mc.player == null
+                || !Double.isFinite(minRange) || !Double.isFinite(maxRange)) {
             return null;
         }
 
         double safeMin = Math.max(0.0, Math.min(minRange, maxRange));
         double safeMax = Math.max(safeMin, Math.max(minRange, maxRange));
+        if (!TargetingUtil.isValidRange(safeMax)) {
+            return null;
+        }
         AABB searchBox = mc.player.getBoundingBox().inflate(safeMax);
         double minRangeSq = safeMin * safeMin;
         double maxRangeSq = safeMax * safeMax;
@@ -101,7 +105,7 @@ public final class BacktrackController {
         double bestDist = Double.MAX_VALUE;
         for (Entity entity : mc.level.getEntities(mc.player, searchBox, e -> e instanceof LivingEntity)) {
             LivingEntity living = (LivingEntity) entity;
-            if (!TargetingUtil.isValidCombatTarget(living)) {
+            if (!TargetingUtil.isHostileCombatCandidate(living)) {
                 continue;
             }
 
@@ -119,15 +123,21 @@ public final class BacktrackController {
         if (mc == null || mc.player == null || entity == null || position == null) {
             return Double.MAX_VALUE;
         }
+        Vec3 entityPos = entity.position();
+        if (entityPos == null
+                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
+                || !Double.isFinite(entityPos.x) || !Double.isFinite(entityPos.y) || !Double.isFinite(entityPos.z)) {
+            return Double.MAX_VALUE;
+        }
 
-        AABB movedBox = entity.getBoundingBox().move(position.subtract(entity.position()));
+        AABB movedBox = entity.getBoundingBox().move(position.subtract(entityPos));
         return TargetingUtil.distanceToBoxSq(mc.player.getEyePosition(), movedBox);
     }
 
-    private static int randomBetween(int a, int b) {
-        int min = Math.max(0, Math.min(a, b));
-        int max = Math.max(min, Math.max(a, b));
-        return ThreadLocalRandom.current().nextInt(min, max + 1);
+    static int randomBetween(int a, int b) {
+        long min = Math.max(0L, Math.min((long) a, (long) b));
+        long max = Math.max(min, Math.max((long) a, (long) b));
+        return (int) Math.min(Integer.MAX_VALUE, ThreadLocalRandom.current().nextLong(min, max + 1L));
     }
 
     public boolean isEnabled() {
@@ -231,6 +241,14 @@ public final class BacktrackController {
             } else if (target != null || hasQueuedIncoming()) {
                 clear(true);
             }
+        } else if (target != null) {
+            if (!(target instanceof LivingEntity living)
+                    || target.isRemoved()
+                    || !living.isAlive()
+                    || living.level() != mc.level
+                    || !TargetingUtil.isHostileCombatCandidate(living)) {
+                clear(true);
+            }
         }
 
         boolean hadQueuedIncoming = hasQueuedIncoming();
@@ -287,7 +305,7 @@ public final class BacktrackController {
             return;
         }
 
-        Vec3 nextTargetPos = getPacketTargetPosition(packet, currentTarget);
+        Vec3 nextTargetPos = peekPacketTargetPosition(packet, currentTarget);
         if (nextTargetPos == null) {
             event.setAction(BlinkManager.Action.PASS);
             return;
@@ -298,6 +316,7 @@ public final class BacktrackController {
             return;
         }
 
+        delayedPosition.setBase(nextTargetPos);
         event.setAction(BlinkManager.Action.QUEUE);
     }
 
@@ -346,13 +365,25 @@ public final class BacktrackController {
 
     private boolean shouldBacktrack(LivingEntity entity) {
         Minecraft mc = Minecraft.getInstance();
-        if (mc == null || mc.player == null || !TargetingUtil.isValidCombatTarget(entity)) {
+        if (mc == null || mc.player == null || !TargetingUtil.isHostileCombatCandidate(entity)) {
+            return false;
+        }
+        double minRange = config.minRange();
+        double maxRange = config.maxRange();
+        if (!Double.isFinite(minRange) || !Double.isFinite(maxRange)) {
+            return false;
+        }
+        double safeMin = Math.max(0.0, Math.min(minRange, maxRange));
+        double safeMax = Math.max(safeMin, Math.max(minRange, maxRange));
+        if (!TargetingUtil.isValidRange(safeMax)) {
             return false;
         }
 
         long now = System.currentTimeMillis();
-        boolean inRange = boxedDistanceSq(entity, entity.position()) >= config.minRange() * config.minRange()
-                && boxedDistanceSq(entity, entity.position()) <= config.maxRange() * config.maxRange();
+        double distSq = boxedDistanceSq(entity, entity.position());
+        boolean inRange = Double.isFinite(distSq)
+                && distSq >= safeMin * safeMin
+                && distSq <= safeMax * safeMax;
         if (inRange) {
             trackingBufferUntilMs = now + config.trackingBufferMs();
         }
@@ -376,16 +407,14 @@ public final class BacktrackController {
         return BlinkManager.INSTANCE.getPacketQueue().stream().anyMatch(snapshot -> snapshot.origin() == TransferOrigin.INCOMING);
     }
 
-    private Vec3 getPacketTargetPosition(Packet<?> packet, Entity target) {
+    private Vec3 peekPacketTargetPosition(Packet<?> packet, Entity target) {
         Minecraft mc = Minecraft.getInstance();
         if (target == null || mc == null || mc.level == null) {
             return null;
         }
 
         if (packet instanceof ClientboundMoveEntityPacket entityPacket && isTargetEntityPacket(entityPacket, target, mc) && entityPacket.hasPosition()) {
-            Vec3 pos = entityPacket.getPositionDelta().decode(delayedPosition).endPosition();
-            delayedPosition.setBase(pos);
-            return pos;
+            return entityPacket.getPositionDelta().decode(delayedPosition).endPosition();
         }
         if (packet instanceof ClientboundTeleportEntityPacket positionPacket && positionPacket.id() == target.getId()) {
             PositionMoveRotation current = new PositionMoveRotation(
@@ -394,14 +423,10 @@ public final class BacktrackController {
                     target.getYRot(),
                     target.getXRot()
             );
-            Vec3 pos = PositionMoveRotation.calculateAbsolute(current, positionPacket.change(), positionPacket.relatives()).position();
-            delayedPosition.setBase(pos);
-            return pos;
+            return PositionMoveRotation.calculateAbsolute(current, positionPacket.change(), positionPacket.relatives()).position();
         }
         if (packet instanceof ClientboundEntityPositionSyncPacket syncPacket && syncPacket.id() == target.getId()) {
-            Vec3 pos = syncPacket.position().endPosition();
-            delayedPosition.setBase(pos);
-            return pos;
+            return syncPacket.position().endPosition();
         }
         return null;
     }
diff --git a/src/main/java/combatant/client/util/network/BlinkManager.java b/src/main/java/combatant/client/util/network/BlinkManager.java
index 34cc9b30..036ee03a 100644
--- a/src/main/java/combatant/client/util/network/BlinkManager.java
+++ b/src/main/java/combatant/client/util/network/BlinkManager.java
@@ -41,6 +41,7 @@ import java.util.List;
 import java.util.concurrent.ConcurrentLinkedQueue;
 import java.util.function.Consumer;
 import java.util.function.Predicate;
+import combatant.client.runtime.RuntimeGate;
 
 /**
  * Arbitrates packet deferral for Blink, backtrack and fake-lag consumers.
@@ -54,8 +55,14 @@ public final class BlinkManager {
     private static final ThreadLocal<Boolean> SILENT_PACKET_HANDLING = ThreadLocal.withInitial(() -> false);
 
     private final ConcurrentLinkedQueue<PacketSnapshot> packetQueue = new ConcurrentLinkedQueue<>();
+    private final Consumer<PacketSnapshot> testReplayer;
 
     private BlinkManager() {
+        this.testReplayer = null;
+    }
+
+    BlinkManager(Consumer<PacketSnapshot> testReplayer) {
+        this.testReplayer = testReplayer;
     }
 
     public static boolean isSilentlyHandlingPackets() {
@@ -212,6 +219,14 @@ public final class BlinkManager {
                 || !(event instanceof PacketEvent.Send || event instanceof PacketEvent.Receive)) {
             return;
         }
+        if (!hasOpenConnection()) {
+            if (!packetQueue.isEmpty()) packetQueue.clear();
+            return;
+        }
+        if (!RuntimeGate.canRunClientLogic()) {
+            flush(snapshot -> true);
+            return;
+        }
 
         TransferOrigin origin = event.getOrigin();
         if (origin == null) {
@@ -267,17 +282,26 @@ public final class BlinkManager {
             return;
         }
 
-        packetQueue.removeIf(snapshot -> {
-            if (!flushWhen.test(snapshot)) {
-                return false;
+        List<PacketSnapshot> toReplay = new ArrayList<>();
+        var iterator = packetQueue.iterator();
+        while (iterator.hasNext()) {
+            PacketSnapshot snapshot = iterator.next();
+            if (flushWhen.test(snapshot)) {
+                iterator.remove();
+                toReplay.add(snapshot);
             }
-            flushSnapshot(snapshot);
-            return true;
-        });
+        }
+        for (PacketSnapshot snapshot : toReplay) {
+            replaySnapshot(snapshot);
+        }
     }
 
     public void flushMovePackets(int movePacketCount) {
+        if (movePacketCount <= 0) {
+            return;
+        }
         int counter = 0;
+        List<PacketSnapshot> toReplay = new ArrayList<>();
         var iterator = packetQueue.iterator();
         while (iterator.hasNext()) {
             PacketSnapshot snapshot = iterator.next();
@@ -287,29 +311,36 @@ public final class BlinkManager {
                 counter++;
             }
 
-            flushSnapshot(snapshot);
             iterator.remove();
+            toReplay.add(snapshot);
 
             if (counter >= movePacketCount) {
                 break;
             }
         }
+        for (PacketSnapshot snapshot : toReplay) {
+            replaySnapshot(snapshot);
+        }
     }
 
     public void cancelOutgoingMovement() {
         Minecraft mc = Minecraft.getInstance();
         List<Vec3> positions = getQueuedMovePositions();
-        if (mc.player != null && !positions.isEmpty()) {
+        if (mc != null && mc.player != null && !positions.isEmpty()) {
             mc.player.setPos(positions.get(0));
         }
 
-        for (PacketSnapshot snapshot : packetQueue) {
+        List<PacketSnapshot> toReplay = new ArrayList<>();
+        PacketSnapshot snapshot;
+        while ((snapshot = packetQueue.poll()) != null) {
             if (snapshot.origin() == TransferOrigin.OUTGOING && snapshot.packet() instanceof ServerboundMovePlayerPacket) {
                 continue;
             }
-            flushSnapshot(snapshot);
+            toReplay.add(snapshot);
+        }
+        for (PacketSnapshot replay : toReplay) {
+            replaySnapshot(replay);
         }
-        packetQueue.clear();
     }
 
     /**
@@ -323,6 +354,37 @@ public final class BlinkManager {
         return first != null && System.currentTimeMillis() - first.timestamp() >= delayMs;
     }
 
+    public boolean isAboveTime(long delayMs, TransferOrigin origin) {
+        if (origin == null) {
+            return isAboveTime(delayMs);
+        }
+        long now = System.currentTimeMillis();
+        for (PacketSnapshot snapshot : packetQueue) {
+            if (snapshot.origin() == origin) {
+                return now - snapshot.timestamp() >= delayMs;
+            }
+        }
+        return false;
+    }
+
+    void enqueueForTest(PacketSnapshot snapshot) {
+        if (snapshot != null) {
+            packetQueue.add(snapshot);
+        }
+    }
+
+    int queueSizeForTest() {
+        return packetQueue.size();
+    }
+
+    private void replaySnapshot(PacketSnapshot snapshot) {
+        if (testReplayer != null) {
+            testReplayer.accept(snapshot);
+            return;
+        }
+        flushSnapshot(snapshot);
+    }
+
     public <T extends Packet<?>> void rewrite(Class<T> packetClass, Consumer<T> action) {
         if (packetClass == null || action == null) {
             return;
diff --git a/src/main/java/combatant/client/util/network/FakeLagController.java b/src/main/java/combatant/client/util/network/FakeLagController.java
index dbcf7735..93f9f8f1 100644
--- a/src/main/java/combatant/client/util/network/FakeLagController.java
+++ b/src/main/java/combatant/client/util/network/FakeLagController.java
@@ -49,33 +49,44 @@ public final class FakeLagController {
     private long recoilUntilMs;
     private boolean enemyNearby;
 
-    private FakeLagController() {
+    FakeLagController() {
     }
 
-    private static boolean shouldPassOnSafetyPacket(Packet<?> packet, LocalPlayer player) {
+    static boolean shouldPassOnSafetyPacket(Packet<?> packet, Integer localPlayerId) {
+        if (packet == null) {
+            return false;
+        }
         if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ServerboundResourcePackPacket) {
             return true;
         }
         if (packet instanceof ClientboundSetEntityMotionPacket(int id, Vec3 movement)) {
-            return id == player.getId() && movement != Vec3.ZERO;
+            return localPlayerId != null && id == localPlayerId && movement != null && movement.lengthSqr() > 0.0;
         }
         if (packet instanceof ClientboundExplodePacket explosion) {
-            return explosion.playerKnockback().isPresent() && explosion.playerKnockback().get() != Vec3.ZERO;
+            return explosion.playerKnockback().map(v -> v.lengthSqr() > 0.0).orElse(false);
         }
         return packet instanceof ClientboundSetHealthPacket;
     }
 
+    private static boolean shouldPassOnSafetyPacket(Packet<?> packet, LocalPlayer player) {
+        return shouldPassOnSafetyPacket(packet, player != null ? player.getId() : null);
+    }
+
     private static boolean isConsumable(ItemStack stack) {
         return stack != null && !stack.isEmpty()
                 && (FoodUtil.isFood(stack) || stack.get(DataComponents.CONSUMABLE) != null);
     }
 
     private static LivingEntity findEnemy(Minecraft mc, double minRange, double maxRange) {
-        if (mc == null || mc.level == null || mc.player == null) {
+        if (mc == null || mc.level == null || mc.player == null
+                || !Double.isFinite(minRange) || !Double.isFinite(maxRange)) {
             return null;
         }
         double safeMin = Math.max(0.0, Math.min(minRange, maxRange));
         double safeMax = Math.max(safeMin, Math.max(minRange, maxRange));
+        if (!TargetingUtil.isValidRange(safeMax)) {
+            return null;
+        }
         AABB box = mc.player.getBoundingBox().inflate(safeMax);
         double minRangeSq = safeMin * safeMin;
         double maxRangeSq = safeMax * safeMax;
@@ -83,7 +94,7 @@ public final class FakeLagController {
         double bestDist = Double.MAX_VALUE;
         for (Entity entity : mc.level.getEntities(mc.player, box, e -> e instanceof LivingEntity)) {
             LivingEntity living = (LivingEntity) entity;
-            if (!TargetingUtil.isValidCombatTarget(living)) {
+            if (!TargetingUtil.isHostileCombatCandidate(living)) {
                 continue;
             }
             double dist = TargetingUtil.distanceToEntityBoxSq(mc.player.getEyePosition(), living);
@@ -95,10 +106,10 @@ public final class FakeLagController {
         return best;
     }
 
-    private static long randomDelay(Config config) {
+    static long randomDelay(Config config) {
         int min = Math.max(0, Math.min(config.minDelayMs(), config.maxDelayMs()));
         int max = Math.max(min, Math.max(config.minDelayMs(), config.maxDelayMs()));
-        return ThreadLocalRandom.current().nextInt(min, max + 1);
+        return ThreadLocalRandom.current().nextLong(min, (long) max + 1L);
     }
 
     public boolean isEnabled() {
@@ -145,9 +156,22 @@ public final class FakeLagController {
         enemyNearby = findEnemy(mc, config.minRange(), config.maxRange()) != null;
     }
 
+    long recoilUntilMsForTest() {
+        return recoilUntilMs;
+    }
+
+    boolean handleIncomingSafetyPacket(Packet<?> packet, Integer localPlayerId, BlinkManager blinkManager, long nowMs) {
+        if (shouldPassOnSafetyPacket(packet, localPlayerId)) {
+            recoilUntilMs = nowMs + Math.max(0L, config.recoilTimeMs());
+            blinkManager.flush(TransferOrigin.OUTGOING);
+            return true;
+        }
+        return false;
+    }
+
     @EventHandler
     public void onBlinkPacket(BlinkPacketEvent event) {
-        if (!enabled || event.getOrigin() != TransferOrigin.OUTGOING) {
+        if (!enabled || event == null) {
             return;
         }
 
@@ -158,18 +182,26 @@ public final class FakeLagController {
         }
 
         long now = System.currentTimeMillis();
+        Packet<?> packet = event.getPacket();
+        if (event.getOrigin() == TransferOrigin.INCOMING) {
+            handleIncomingSafetyPacket(packet, player.getId(), BlinkManager.INSTANCE, now);
+            return;
+        }
+        if (event.getOrigin() != TransferOrigin.OUTGOING) {
+            return;
+        }
+
         if (now < recoilUntilMs) {
             return;
         }
 
-        if (BlinkManager.INSTANCE.isAboveTime(nextDelayMs)) {
+        if (BlinkManager.INSTANCE.isAboveTime(nextDelayMs, TransferOrigin.OUTGOING)) {
             nextDelayMs = randomDelay(config);
             return;
         }
 
-        Packet<?> packet = event.getPacket();
         if (config.flushOn().stream().anyMatch(flushOn -> flushOn.test(packet)) || shouldPassOnSafetyPacket(packet, player)) {
-            recoilUntilMs = now + config.recoilTimeMs();
+            recoilUntilMs = now + Math.max(0L, config.recoilTimeMs());
             return;
         }
 
diff --git a/src/main/java/combatant/client/util/player/MovementUtil.java b/src/main/java/combatant/client/util/player/MovementUtil.java
index f8416a85..5396bb6b 100644
--- a/src/main/java/combatant/client/util/player/MovementUtil.java
+++ b/src/main/java/combatant/client/util/player/MovementUtil.java
@@ -103,10 +103,27 @@ public enum MovementUtil {
      * the existing vertical velocity is retained. Rotation uses the supplied yaw
      * rather than the player's visible camera yaw.
      */
+    private static boolean isFiniteVec3(Vec3 v) {
+        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
+    }
+
+    private static Vec3 sanitizeVelocity(Vec3 v) {
+        if (v == null) return Vec3.ZERO;
+        return new Vec3(
+                Double.isFinite(v.x) ? v.x : 0.0,
+                Double.isFinite(v.y) ? v.y : 0.0,
+                Double.isFinite(v.z) ? v.z : 0.0
+        );
+    }
+
     public static Vec3 withStrafe(Vec3 currentVelocity, Vec3 movementInput, float yaw, double speed, double strength) {
-        if (currentVelocity == null) currentVelocity = Vec3.ZERO;
-        if (movementInput == null || movementInput.lengthSqr() < 1.0E-7) {
-            return new Vec3(0.0, currentVelocity.y, 0.0);
+        Vec3 safeVel = sanitizeVelocity(currentVelocity);
+        if (!isFiniteVec3(movementInput)
+                || !Float.isFinite(yaw)
+                || !Double.isFinite(speed)
+                || !Double.isFinite(strength)
+                || movementInput.lengthSqr() < 1.0E-7) {
+            return new Vec3(0.0, safeVel.y, 0.0);
         }
 
         if (strength < 0.0) strength = 0.0;
@@ -118,8 +135,8 @@ public enum MovementUtil {
             input = input.normalize();
         }
 
-        double prevX = currentVelocity.x * (1.0 - strength);
-        double prevZ = currentVelocity.z * (1.0 - strength);
+        double prevX = safeVel.x * (1.0 - strength);
+        double prevZ = safeVel.z * (1.0 - strength);
         double useSpeed = speed * strength;
 
         double rad = Math.toRadians(yaw);
@@ -128,7 +145,10 @@ public enum MovementUtil {
         double x = (input.x * cos - input.z * sin) * useSpeed + prevX;
         double z = (input.z * cos + input.x * sin) * useSpeed + prevZ;
 
-        return new Vec3(x, currentVelocity.y, z);
+        if (!Double.isFinite(x) || !Double.isFinite(z)) {
+            return new Vec3(0.0, safeVel.y, 0.0);
+        }
+        return new Vec3(x, safeVel.y, z);
     }
 
     /**
@@ -137,13 +157,13 @@ public enum MovementUtil {
      * velocity is preserved.
      */
     public static Vec3 withStrafeDirection(Vec3 currentVelocity, Vec3 direction, double speed, double strength) {
-        if (currentVelocity == null) currentVelocity = Vec3.ZERO;
-        if (direction == null) {
-            return new Vec3(0.0, currentVelocity.y, 0.0);
+        Vec3 safeVel = sanitizeVelocity(currentVelocity);
+        if (!isFiniteVec3(direction) || !Double.isFinite(speed) || !Double.isFinite(strength)) {
+            return new Vec3(0.0, safeVel.y, 0.0);
         }
         double dirLen = Math.hypot(direction.x, direction.z);
-        if (dirLen < 1.0E-7) {
-            return new Vec3(0.0, currentVelocity.y, 0.0);
+        if (!Double.isFinite(dirLen) || dirLen < 1.0E-7) {
+            return new Vec3(0.0, safeVel.y, 0.0);
         }
 
         if (strength < 0.0) strength = 0.0;
@@ -152,12 +172,15 @@ public enum MovementUtil {
         double dirX = direction.x / dirLen;
         double dirZ = direction.z / dirLen;
 
-        double prevX = currentVelocity.x * (1.0 - strength);
-        double prevZ = currentVelocity.z * (1.0 - strength);
+        double prevX = safeVel.x * (1.0 - strength);
+        double prevZ = safeVel.z * (1.0 - strength);
         double useSpeed = speed * strength;
 
         double x = dirX * useSpeed + prevX;
         double z = dirZ * useSpeed + prevZ;
-        return new Vec3(x, currentVelocity.y, z);
+        if (!Double.isFinite(x) || !Double.isFinite(z)) {
+            return new Vec3(0.0, safeVel.y, 0.0);
+        }
+        return new Vec3(x, safeVel.y, z);
     }
 }
diff --git a/src/main/java/combatant/client/util/target/TargetingUtil.java b/src/main/java/combatant/client/util/target/TargetingUtil.java
index 11ad2d9f..b0fd29f0 100644
--- a/src/main/java/combatant/client/util/target/TargetingUtil.java
+++ b/src/main/java/combatant/client/util/target/TargetingUtil.java
@@ -33,7 +33,9 @@ import combatant.client.util.player.PlayerHealthResolver;
 
 import java.util.ArrayList;
 import java.util.Comparator;
+import java.util.IdentityHashMap;
 import java.util.List;
+import java.util.Map;
 import java.util.function.Predicate;
 
 /**
@@ -70,12 +72,58 @@ public enum TargetingUtil {
         return target;
     }
 
+    public static boolean isValidRange(double range) {
+        return Double.isFinite(range) && range > 0.0;
+    }
+
+    public static boolean isWithinFov(double angleDegrees, float fovDegrees) {
+        if (!Double.isFinite(angleDegrees) || !Float.isFinite(fovDegrees) || fovDegrees <= 0f) {
+            return false;
+        }
+        if (fovDegrees >= 180f) {
+            return true;
+        }
+        return angleDegrees <= fovDegrees * 0.5;
+    }
+
+    public static double sanitizeSortKey(double key) {
+        return Double.isFinite(key) ? key : Double.POSITIVE_INFINITY;
+    }
+
+    public static boolean isHostilePlayerCategory(CategoryType category) {
+        return category != null
+                && category != CategoryType.FRIEND
+                && category != CategoryType.STAFF
+                && category != CategoryType.BEDWARS_SELF;
+    }
+
+    public static boolean isHostileCombatCandidate(LivingEntity living) {
+        if (!isValidCombatTarget(living) || AntiBot.shouldIgnore(living)) {
+            return false;
+        }
+        if (living instanceof Player player) {
+            return isHostilePlayerCategory(CategoryRules.determine(player.getGameProfile().name()));
+        }
+        Minecraft mc = Minecraft.getInstance();
+        if (mc != null && mc.player != null) {
+            return disposition(living, mc.player) != TargetFilters.Disposition.FRIENDLY;
+        }
+        return true;
+    }
+
     public static List<LivingEntity> findTargets(Minecraft mc, TargetingSettings settings) {
         if (mc == null || mc.level == null || mc.player == null || mc.getConnection() == null || settings == null) return List.of();
         if (!mc.player.isAlive() || mc.player.isRemoved() || mc.player.isSpectator()) return List.of();
 
         double range = settings.range();
+        if (!isValidRange(range)) return List.of();
         Vec3 center = mc.player.position();
+        Vec3 eyes = mc.player.getEyePosition();
+        if (center == null || eyes == null
+                || !Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)
+                || !Double.isFinite(eyes.x) || !Double.isFinite(eyes.y) || !Double.isFinite(eyes.z)) {
+            return List.of();
+        }
         AABB search = new AABB(
                 center.x - range, center.y - range, center.z - range,
                 center.x + range, center.y + range, center.z + range
@@ -83,25 +131,26 @@ public enum TargetingUtil {
 
         List<Entity> entities = mc.level.getEntities(mc.player, search, e -> e instanceof LivingEntity);
         List<LivingEntity> out = new ArrayList<>();
+        double maxDistSq = range * range;
+        float fov = settings.fov();
 
         for (Entity e : entities) {
             LivingEntity living = (LivingEntity) e;
             if (!matchesFilters(mc, living, settings.filters())) continue;
             if (settings.visibleOnly() && !mc.player.hasLineOfSight(living)) continue;
 
-            double distSq = distanceToEntityBoxSq(mc.player.getEyePosition(), living);
-            if (distSq > range * range) continue;
+            double distSq = distanceToEntityBoxSq(eyes, living);
+            if (!Double.isFinite(distSq) || distSq > maxDistSq) continue;
 
-            float fov = settings.fov();
-            if (fov < 180f) {
+            if (fov < 180f || !Float.isFinite(fov) || fov <= 0f) {
                 float angle = RotationUtil.directionAngleTo(mc.player, living);
-                if (angle > fov * 0.5f) continue;
+                if (!isWithinFov(angle, fov)) continue;
             }
 
             out.add(living);
         }
 
-        out.sort(buildComparator(settings.priority(), mc));
+        sortTargets(out, settings.priority(), mc);
         return out;
     }
 
@@ -152,24 +201,30 @@ public enum TargetingUtil {
                 && player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
     }
 
-    private static Comparator<LivingEntity> buildComparator(TargetPriority priority, Minecraft mc) {
-        if (priority == null) priority = TargetPriority.DISTANCE;
-        switch (priority) {
-            case HEALTH:
-                return Comparator.comparingDouble(PlayerHealthResolver::totalHealth);
-            case HURT_TIME:
-                return Comparator.comparingInt(e -> e.hurtTime);
-            case ANGLE:
-                return Comparator.comparingDouble(e -> RotationUtil.directionAngleTo(mc.player, e));
-            case AGE:
-                return Comparator.comparingInt(e -> -e.tickCount);
-            case DISTANCE:
-            default:
-                return Comparator.comparingDouble(e -> distanceToEntityBoxSq(mc.player.getEyePosition(), e));
+    static void sortTargets(List<LivingEntity> targets, TargetPriority priority, Minecraft mc) {
+        if (targets == null || targets.size() <= 1) {
+            return;
+        }
+        TargetPriority resolved = priority != null ? priority : TargetPriority.DISTANCE;
+        Map<LivingEntity, Double> keys = new IdentityHashMap<>(targets.size());
+        Vec3 eyes = mc != null && mc.player != null ? mc.player.getEyePosition() : null;
+        for (LivingEntity target : targets) {
+            double rawKey = switch (resolved) {
+                case HEALTH -> PlayerHealthResolver.totalHealth(target);
+                case HURT_TIME -> target.hurtTime;
+                case ANGLE -> mc != null && mc.player != null ? RotationUtil.directionAngleTo(mc.player, target) : Double.POSITIVE_INFINITY;
+                case AGE -> -(double) target.tickCount;
+                case DISTANCE -> eyes != null ? distanceToEntityBoxSq(eyes, target) : Double.POSITIVE_INFINITY;
+            };
+            keys.put(target, sanitizeSortKey(rawKey));
         }
+        targets.sort(Comparator.comparingDouble(entity -> keys.getOrDefault(entity, Double.POSITIVE_INFINITY)));
     }
 
     public static double distanceToEntityBoxSq(Vec3 from, Entity e) {
+        if (from == null || e == null) {
+            return Double.MAX_VALUE;
+        }
         AABB box = e.getBoundingBox();
         return boxDistanceSq(box, from);
     }
@@ -179,6 +234,12 @@ public enum TargetingUtil {
     }
 
     private static double boxDistanceSq(AABB box, Vec3 p) {
+        if (box == null || p == null
+                || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)
+                || !Double.isFinite(box.minX) || !Double.isFinite(box.minY) || !Double.isFinite(box.minZ)
+                || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY) || !Double.isFinite(box.maxZ)) {
+            return Double.MAX_VALUE;
+        }
         double dx = 0.0;
         if (p.x < box.minX) dx = box.minX - p.x;
         else if (p.x > box.maxX) dx = p.x - box.maxX;
@@ -191,7 +252,8 @@ public enum TargetingUtil {
         if (p.z < box.minZ) dz = box.minZ - p.z;
         else if (p.z > box.maxZ) dz = p.z - box.maxZ;
 
-        return dx * dx + dy * dy + dz * dz;
+        double distSq = dx * dx + dy * dy + dz * dz;
+        return Double.isFinite(distSq) ? distSq : Double.MAX_VALUE;
     }
 
     public enum TargetPriority implements EnumValue.IdProvider {
diff --git a/src/main/java/combatant/client/util/time/TimerController.java b/src/main/java/combatant/client/util/time/TimerController.java
index 9efaea72..8df1940a 100644
--- a/src/main/java/combatant/client/util/time/TimerController.java
+++ b/src/main/java/combatant/client/util/time/TimerController.java
@@ -16,6 +16,8 @@ package combatant.client.util.time;
 import net.minecraft.util.Mth;
 import combatant.client.events.EventHandler;
 import combatant.client.events.impl.GameTickEvent;
+import combatant.client.features.module.Module;
+import combatant.client.runtime.RuntimeGate;
 
 import java.util.Iterator;
 import java.util.LinkedHashMap;
@@ -59,6 +61,10 @@ public final class TimerController {
         return Mth.clamp(timerSpeed, 0.1f, 20.0f);
     }
 
+    private static boolean isProviderActive(Object provider) {
+        return !(provider instanceof Module module) || module.isEnabled();
+    }
+
     @EventHandler(priority = 10000)
     public void onTick(GameTickEvent event) {
         tick();
@@ -67,7 +73,7 @@ public final class TimerController {
     public synchronized void request(Object provider, float timerSpeed, int priority, int resetAfterTicks) {
         Object key = provider != null ? provider : TimerController.class;
         float speed = sanitize(timerSpeed);
-        int ticks = Math.max(0, resetAfterTicks) + 1;
+        int ticks = resetAfterTicks >= Integer.MAX_VALUE - 1 ? Integer.MAX_VALUE : Math.max(0, resetAfterTicks) + 1;
         requests.put(key, new Request(speed, priority, ticks, ++sequence));
     }
 
@@ -82,8 +88,15 @@ public final class TimerController {
     }
 
     public synchronized float activeTimerSpeed() {
+        if (!RuntimeGate.canRunClientLogic()) {
+            return 1.0f;
+        }
         Request best = null;
-        for (Request request : requests.values()) {
+        for (Map.Entry<Object, Request> entry : requests.entrySet()) {
+            if (!isProviderActive(entry.getKey())) {
+                continue;
+            }
+            Request request = entry.getValue();
             if (best == null
                     || request.priority > best.priority
                     || (request.priority == best.priority && request.sequence > best.sequence)) {
@@ -93,10 +106,14 @@ public final class TimerController {
         return best != null ? best.timerSpeed : 1.0f;
     }
 
-    private synchronized void tick() {
+    synchronized void tick() {
         Iterator<Map.Entry<Object, Request>> iterator = requests.entrySet().iterator();
         while (iterator.hasNext()) {
             Map.Entry<Object, Request> entry = iterator.next();
+            if (!isProviderActive(entry.getKey())) {
+                iterator.remove();
+                continue;
+            }
             Request request = entry.getValue();
             request.remainingTicks--;
             if (request.remainingTicks <= 0) {
diff --git a/src/main/java/combatant/client/util/world/ExplosionDamageUtil.java b/src/main/java/combatant/client/util/world/ExplosionDamageUtil.java
index 7aba6c52..63251100 100644
--- a/src/main/java/combatant/client/util/world/ExplosionDamageUtil.java
+++ b/src/main/java/combatant/client/util/world/ExplosionDamageUtil.java
@@ -72,7 +72,7 @@ public enum ExplosionDamageUtil {
                                                  Vec3 explosionPos,
                                                  int predictedTicks,
                                                  boolean ignoreTerrain) {
-        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, null);
+        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, null, null);
     }
 
     public static DamageDebug debugCrystalDamage(LivingEntity entity,
@@ -80,7 +80,7 @@ public enum ExplosionDamageUtil {
                                                  int predictedTicks,
                                                  boolean ignoreTerrain,
                                                  BlockPos ghostObsidianPos) {
-        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, ghostObsidianPos);
+        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, ghostObsidianPos, null);
     }
 
     public static float getExplosionDamage(LivingEntity entity,
@@ -88,7 +88,7 @@ public enum ExplosionDamageUtil {
                                            float power,
                                            int predictedTicks,
                                            boolean ignoreTerrain) {
-        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, null).finalDamage();
+        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, null, null).finalDamage();
     }
 
     public static float getExplosionDamage(LivingEntity entity,
@@ -97,7 +97,7 @@ public enum ExplosionDamageUtil {
                                            int predictedTicks,
                                            boolean ignoreTerrain,
                                            BlockPos ghostObsidianPos) {
-        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, ghostObsidianPos).finalDamage();
+        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, ghostObsidianPos, null).finalDamage();
     }
 
     /** Client-thread batch for one observation; do not retain across ticks or entity mutations. */
@@ -118,9 +118,9 @@ public enum ExplosionDamageUtil {
         public float damageWithCutoff(Vec3 explosionPos, double minimumDamage) {
             Minecraft mc = Minecraft.getInstance();
             if (mc.level == null || entity.level() != mc.level || entity.isInvulnerable()
-                    || explosionPos == null) return 0.0f;
+                    || explosionPos == null || !isFiniteVec3(explosionPos)) return 0.0f;
             return calculatePreparedDamage(entity, explosionPos, CRYSTAL_POWER, box,
-                    distanceOrigin.distanceToSqr(explosionPos), ignoreTerrain, null, minimumDamage, false).finalDamage();
+                    distanceOrigin.distanceToSqr(explosionPos), ignoreTerrain, null, null, minimumDamage, false).finalDamage();
         }
     }
 
@@ -133,22 +133,32 @@ public enum ExplosionDamageUtil {
                                                         float power,
                                                         int predictedTicks,
                                                         boolean ignoreTerrain,
-                                                        BlockPos ghostObsidianPos) {
+                                                        BlockPos ghostObsidianPos,
+                                                        BlockPos clearedCell) {
         Minecraft mc = Minecraft.getInstance();
         if (mc == null || mc.level == null || entity == null || explosionPos == null)
             return emptyDebug("null", null, 0.0);
         if (entity.isInvulnerable()) return emptyDebug("invulnerable", entity.getBoundingBox(), 0.0);
+        if (!Float.isFinite(power) || power <= 0.0f || !isFiniteVec3(explosionPos)) {
+            return emptyDebug("invalid", entity.getBoundingBox(), 0.0);
+        }
 
         AABB box = getPredictedBox(entity, predictedTicks);
         return calculatePreparedDamage(entity, explosionPos, power, box,
                 getExposureDistanceSq(entity, box, explosionPos, predictedTicks), ignoreTerrain,
-                ghostObsidianPos, 0.0, true);
+                ghostObsidianPos, clearedCell, 0.0, true);
     }
 
     private static DamageDebug calculatePreparedDamage(LivingEntity entity, Vec3 explosionPos,
                                                         float power, AABB box, double distanceToExplosionSq,
                                                         boolean ignoreTerrain, BlockPos ghostObsidianPos,
+                                                        BlockPos clearedCell,
                                                         double minimumDamage, boolean debug) {
+        if (!Float.isFinite(power) || power <= 0.0f
+                || !isFiniteVec3(explosionPos) || !isFiniteBox(box)
+                || !Double.isFinite(distanceToExplosionSq) || distanceToExplosionSq < 0.0) {
+            return emptyDebug("invalid", box, Double.isFinite(distanceToExplosionSq) ? distanceToExplosionSq : 0.0);
+        }
         if (!intersectsExplosionRange(explosionPos, box, power)) {
             return emptyDebug("range_box", box, entity.distanceToSqr(explosionPos));
         }
@@ -159,7 +169,10 @@ public enum ExplosionDamageUtil {
         }
 
         double distanceDecay = 1.0 - (Math.sqrt(distanceToExplosionSq) / explosionDiameter);
-        if (minimumDamage > 0.0) {
+        if (!Double.isFinite(distanceDecay) || distanceDecay <= 0.0) {
+            return emptyDebug("distance", box, distanceToExplosionSq);
+        }
+        if (minimumDamage > 0.0 && Double.isFinite(minimumDamage)) {
             // The cutoff must remain an upper bound even for nonstandard effect amplifiers.
             var resistance = StatusEffectAccess.get(entity, MobEffects.RESISTANCE);
             if (entity.getArmorValue() >= 0 && (resistance == null
@@ -168,10 +181,10 @@ public enum ExplosionDamageUtil {
                 return emptyDebug("below_threshold", box, distanceToExplosionSq);
             }
         }
-        ExposureDebug exposureDebug = getExposure(entity, explosionPos, box, ignoreTerrain, ghostObsidianPos, debug);
+        ExposureDebug exposureDebug = getExposure(entity, explosionPos, box, ignoreTerrain, ghostObsidianPos, clearedCell, debug);
         float exposure = exposureDebug.exposure();
         double impact = exposure * distanceDecay;
-        if (impact <= 0.0) {
+        if (!Double.isFinite(impact) || impact <= 0.0) {
             return new DamageDebug(
                     "impact",
                     exposure,
@@ -219,11 +232,28 @@ public enum ExplosionDamageUtil {
         );
     }
 
-    private static float rawDamage(double impact, double diameter) {
-        return impact <= 0.0 ? 0.0f : (float) (((impact * impact + impact) / 2.0) * 7.0 * diameter + 1.0);
+    static float rawDamage(double impact, double diameter) {
+        if (!Double.isFinite(impact) || !Double.isFinite(diameter) || impact <= 0.0 || diameter <= 0.0) {
+            return 0.0f;
+        }
+        double raw = ((impact * impact + impact) / 2.0) * 7.0 * diameter + 1.0;
+        return Double.isFinite(raw) ? (float) raw : 0.0f;
+    }
+
+    private static boolean isFiniteVec3(Vec3 v) {
+        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
+    }
+
+    private static boolean isFiniteBox(AABB box) {
+        return box != null
+                && Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
+                && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ);
     }
 
     private static boolean intersectsExplosionRange(Vec3 explosionPos, AABB box, float power) {
+        if (!isFiniteVec3(explosionPos) || !isFiniteBox(box) || !Float.isFinite(power) || power <= 0.0f) {
+            return false;
+        }
         double maxDist = power * 2.0;
         return new AABB(
                 Mth.floor(explosionPos.x - maxDist - 1.0),
@@ -275,28 +305,36 @@ public enum ExplosionDamageUtil {
         return new DamageDebug(reason, 0.0f, 0.0, 0.0, 0.0f, 0.0f, 0.0f, 0.0f, distanceSq, box, 0, 0, null, null, null, false, false);
     }
 
-    private static ExposureDebug getExposure(LivingEntity entity, Vec3 source, AABB box, boolean ignoreTerrain, BlockPos ghostObsidianPos, boolean debug) {
-        return getExposureToExplosion(entity, source, box, ignoreTerrain ? 600.0f : null, ghostObsidianPos, debug);
+    private static ExposureDebug getExposure(LivingEntity entity, Vec3 source, AABB box, boolean ignoreTerrain, BlockPos ghostObsidianPos, BlockPos clearedCell, boolean debug) {
+        return getExposureToExplosion(entity, source, box, ignoreTerrain ? 600.0f : null, ghostObsidianPos, clearedCell, debug);
     }
 
-    private static ExposureDebug getExposureToExplosion(LivingEntity entity, Vec3 source, AABB box, Float maxBlastResistance, BlockPos ghostObsidianPos, boolean debug) {
+    private static ExposureDebug getExposureToExplosion(LivingEntity entity, Vec3 source, AABB box, Float maxBlastResistance, BlockPos ghostObsidianPos, BlockPos clearedCell, boolean debug) {
+        if (!isFiniteVec3(source) || !isFiniteBox(box)) {
+            return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
+        }
         double sizeX = box.maxX - box.minX;
         double sizeY = box.maxY - box.minY;
         double sizeZ = box.maxZ - box.minZ;
+        if (!Double.isFinite(sizeX) || !Double.isFinite(sizeY) || !Double.isFinite(sizeZ)
+                || sizeX < 0.0 || sizeY < 0.0 || sizeZ < 0.0) {
+            return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
+        }
         double stepX = 1.0 / (sizeX * 2.0 + 1.0);
         double stepY = 1.0 / (sizeY * 2.0 + 1.0);
         double stepZ = 1.0 / (sizeZ * 2.0 + 1.0);
         double offsetX = (1.0 - Math.floor(1.0 / stepX) * stepX) / 2.0;
         double offsetZ = (1.0 - Math.floor(1.0 / stepZ) * stepZ) / 2.0;
 
-        if (stepX < 0.0 || stepY < 0.0 || stepZ < 0.0) {
+        if (!Double.isFinite(stepX) || !Double.isFinite(stepY) || !Double.isFinite(stepZ)
+                || stepX <= 0.0 || stepY <= 0.0 || stepZ <= 0.0) {
             return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
         }
 
         int sampleCountX = estimateSampleCount(sizeX);
         int sampleCountY = estimateSampleCount(sizeY);
         int sampleCountZ = estimateSampleCount(sizeZ);
-        long estimatedTotalSamples = (long) sampleCountX * sampleCountY * sampleCountZ;
+        long estimatedTotalSamples = estimateTotalSamples(sampleCountX, sampleCountY, sampleCountZ);
 
         if (estimatedTotalSamples > MAX_EXPOSURE_TOTAL_SAMPLES) {
             return getExposureToExplosionCapped(
@@ -308,7 +346,7 @@ public enum ExplosionDamageUtil {
                     sampleCountY,
                     sampleCountZ,
                     estimatedTotalSamples,
-                    ghostObsidianPos, debug
+                    ghostObsidianPos, clearedCell, debug
             );
         }
 
@@ -334,7 +372,7 @@ public enum ExplosionDamageUtil {
                             ClipContext.Block.COLLIDER,
                             ClipContext.Fluid.NONE,
                             shapeContext
-                    ), maxBlastResistance, ghostObsidianPos);
+                    ), maxBlastResistance, ghostObsidianPos, clearedCell);
                     if (hitResult.getType() == HitResult.Type.MISS) {
                         hits++;
                     } else if (debug && firstBlockedPos == null) {
@@ -369,17 +407,17 @@ public enum ExplosionDamageUtil {
                                                               int baseCountY,
                                                               int baseCountZ,
                                                               long estimatedTotalSamples,
-                                                              BlockPos ghostObsidianPos, boolean debug) {
+                                                              BlockPos ghostObsidianPos, BlockPos clearedCell, boolean debug) {
         int sampleCountX = baseCountX;
         int sampleCountY = baseCountY;
         int sampleCountZ = baseCountZ;
 
-        double scale = Math.cbrt((double) MAX_EXPOSURE_TOTAL_SAMPLES / (double) estimatedTotalSamples);
+        double scale = Math.cbrt((double) MAX_EXPOSURE_TOTAL_SAMPLES / (double) Math.max(1L, estimatedTotalSamples));
         sampleCountX = clampSampleCount((int) Math.round(sampleCountX * scale), baseCountX);
         sampleCountY = clampSampleCount((int) Math.round(sampleCountY * scale), baseCountY);
         sampleCountZ = clampSampleCount((int) Math.round(sampleCountZ * scale), baseCountZ);
 
-        while ((long) sampleCountX * sampleCountY * sampleCountZ > MAX_EXPOSURE_TOTAL_SAMPLES) {
+        while (estimateTotalSamples(sampleCountX, sampleCountY, sampleCountZ) > MAX_EXPOSURE_TOTAL_SAMPLES) {
             if (sampleCountX >= sampleCountY && sampleCountX >= sampleCountZ && sampleCountX > MIN_CAPPED_SAMPLES_PER_AXIS) {
                 sampleCountX--;
             } else if (sampleCountY >= sampleCountZ && sampleCountY > MIN_CAPPED_SAMPLES_PER_AXIS) {
@@ -415,7 +453,7 @@ public enum ExplosionDamageUtil {
                             ClipContext.Block.COLLIDER,
                             ClipContext.Fluid.NONE,
                             shapeContext
-                    ), maxBlastResistance, ghostObsidianPos);
+                    ), maxBlastResistance, ghostObsidianPos, clearedCell);
                     if (hitResult.getType() == HitResult.Type.MISS) {
                         hits++;
                     } else if (debug && firstBlockedPos == null) {
@@ -442,8 +480,29 @@ public enum ExplosionDamageUtil {
         );
     }
 
-    private static int estimateSampleCount(double size) {
-        return Math.max(2, (int) Math.floor(size * 2.0 + 1.0) + 1);
+    static int estimateSampleCount(double size) {
+        if (!Double.isFinite(size) || size <= 0.0) {
+            return 2;
+        }
+        double samples = Math.floor(size * 2.0 + 1.0) + 1.0;
+        if (!Double.isFinite(samples) || samples >= Integer.MAX_VALUE) {
+            return Integer.MAX_VALUE;
+        }
+        return Math.max(2, (int) samples);
+    }
+
+    static long estimateTotalSamples(int countX, int countY, int countZ) {
+        if (countX <= 0 || countY <= 0 || countZ <= 0) {
+            return 0L;
+        }
+        if (countX > Long.MAX_VALUE / countY) {
+            return Long.MAX_VALUE;
+        }
+        long xy = (long) countX * countY;
+        if (xy > Long.MAX_VALUE / countZ) {
+            return Long.MAX_VALUE;
+        }
+        return xy * countZ;
     }
 
     private static int clampSampleCount(int proposed, int original) {
@@ -458,9 +517,6 @@ public enum ExplosionDamageUtil {
         return Mth.lerp(t, min, max);
     }
 
-    /** Cell treated as air by {@link #raycast}; set only around {@link #getExplosionDamageThroughClearedCell}. */
-    private static BlockPos clearedCell;
-
     /**
      * Explosion damage as if the block at {@code clearedCell} were already gone (a respawn anchor removes itself
      * before it explodes, so it never shields anyone from its own blast).
@@ -470,15 +526,10 @@ public enum ExplosionDamageUtil {
                                                              float power,
                                                              int predictedTicks,
                                                              BlockPos cleared) {
-        clearedCell = cleared;
-        try {
-            return getExplosionDamage(entity, explosionPos, power, predictedTicks, false);
-        } finally {
-            clearedCell = null;
-        }
+        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, false, null, cleared).finalDamage();
     }
 
-    private static BlockHitResult raycast(ClipContext context, Float maxBlastResistance, BlockPos ghostObsidianPos) {
+    private static BlockHitResult raycast(ClipContext context, Float maxBlastResistance, BlockPos ghostObsidianPos, BlockPos clearedCell) {
         Minecraft mc = Minecraft.getInstance();
         if (mc == null || mc.level == null) {
             return BlockHitResult.miss(context.getTo(), Direction.getApproximateNearest(0.0, 0.0, 1.0), BlockPos.containing(context.getTo()));
