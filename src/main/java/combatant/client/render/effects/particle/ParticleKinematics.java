/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

/**
 * Mutable linear and angular kinematics for client particle systems. Primitive fields keep
 * integration and interpolation free of per-tick and per-frame vector allocations while matching
 * vanilla double-precision vector arithmetic.
 */
public final class ParticleKinematics {
    private double x, y, z;
    private double previousX, previousY, previousZ;
    private double velocityX, velocityY, velocityZ;
    private double rotationX, rotationY, rotationZ;
    private double previousRotationX, previousRotationY, previousRotationZ;
    private double angularVelocityX, angularVelocityY, angularVelocityZ;

    public void resetPosition(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.previousX = x;
        this.previousY = y;
        this.previousZ = z;
    }

    public void resetRotation(double x, double y, double z) {
        this.rotationX = x;
        this.rotationY = y;
        this.rotationZ = z;
        this.previousRotationX = x;
        this.previousRotationY = y;
        this.previousRotationZ = z;
    }

    public void setPosition(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void setVelocity(double x, double y, double z) {
        this.velocityX = x;
        this.velocityY = y;
        this.velocityZ = z;
    }

    public void setRotation(double x, double y, double z) {
        this.rotationX = x;
        this.rotationY = y;
        this.rotationZ = z;
    }

    public void setAngularVelocity(double x, double y, double z) {
        this.angularVelocityX = x;
        this.angularVelocityY = y;
        this.angularVelocityZ = z;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public double previousX() {
        return previousX;
    }

    public double previousY() {
        return previousY;
    }

    public double previousZ() {
        return previousZ;
    }

    public double velocityX() {
        return velocityX;
    }

    public double velocityY() {
        return velocityY;
    }

    public double velocityZ() {
        return velocityZ;
    }

    public double rotationX() {
        return rotationX;
    }

    public double rotationY() {
        return rotationY;
    }

    public double rotationZ() {
        return rotationZ;
    }

    public double previousRotationX() {
        return previousRotationX;
    }

    public double previousRotationY() {
        return previousRotationY;
    }

    public double previousRotationZ() {
        return previousRotationZ;
    }

    public double angularVelocityX() {
        return angularVelocityX;
    }

    public double angularVelocityY() {
        return angularVelocityY;
    }

    public double angularVelocityZ() {
        return angularVelocityZ;
    }

    public void savePrevious() {
        previousX = x;
        previousY = y;
        previousZ = z;
        previousRotationX = rotationX;
        previousRotationY = rotationY;
        previousRotationZ = rotationZ;
    }

    public void addVelocity() {
        x += velocityX;
        y += velocityY;
        z += velocityZ;
    }

    public void addAngularVelocity() {
        rotationX += angularVelocityX;
        rotationY += angularVelocityY;
        rotationZ += angularVelocityZ;
    }

    public void advance(double linearDrag, double angularDrag) {
        savePrevious();
        addVelocity();
        addAngularVelocity();
        velocityX *= linearDrag;
        velocityY *= linearDrag;
        velocityZ *= linearDrag;
        angularVelocityX *= angularDrag;
        angularVelocityY *= angularDrag;
        angularVelocityZ *= angularDrag;
    }

    /** Advances translation for constant-velocity paths while preserving the previous position. */
    public void advancePosition() {
        savePrevious();
        addVelocity();
    }

    public double interpolatedX(float delta) {
        return previousX + (x - previousX) * delta;
    }

    public double interpolatedY(float delta) {
        return previousY + (y - previousY) * delta;
    }

    public double interpolatedZ(float delta) {
        return previousZ + (z - previousZ) * delta;
    }

    public double interpolatedRotationX(float delta) {
        return previousRotationX + (rotationX - previousRotationX) * delta;
    }

    public double interpolatedRotationY(float delta) {
        return previousRotationY + (rotationY - previousRotationY) * delta;
    }

    public double interpolatedRotationZ(float delta) {
        return previousRotationZ + (rotationZ - previousRotationZ) * delta;
    }

    public double distanceSquaredTo(double targetX, double targetY, double targetZ) {
        double dx = x - targetX;
        double dy = y - targetY;
        double dz = z - targetZ;
        return dx * dx + dy * dy + dz * dz;
    }
}
