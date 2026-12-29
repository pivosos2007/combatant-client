/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

/**
 * Screen-space UI warp. Coordinates stay in the same 2D HUD space; only emitted vertices are remapped.
 */
public final class RenderWarp {
    private static final ThreadLocal<float[]> PROJECTED_CORNERS = ThreadLocal.withInitial(() -> new float[8]);

    public static final RenderWarp IDENTITY = new RenderWarp(
            false,
            0.0f, 0.0f, 1.0f, 1.0f,
            0.0f, 0.0f,
            0.0f, 0.0f,
            0.0f, 0.0f,
            0.0f, 0.0f,
            1.0f
    );

    private final boolean active;
    private final float x;
    private final float y;
    private final float width;
    private final float height;
    private final float tlX;
    private final float tlY;
    private final float trX;
    private final float trY;
    private final float brX;
    private final float brY;
    private final float blX;
    private final float blY;
    private final float strength;
    private final float dstTlX;
    private final float dstTlY;
    private final float dstTrX;
    private final float dstTrY;
    private final float dstBrX;
    private final float dstBrY;
    private final float dstBlX;
    private final float dstBlY;
    private final double h00;
    private final double h01;
    private final double h02;
    private final double h10;
    private final double h11;
    private final double h12;
    private final double h20;
    private final double h21;
    private final boolean affine;
    private final double a00, a01, a02, a10, a11, a12;
    private final double b00, b01, b02;

    private RenderWarp(boolean active,
                       float x,
                       float y,
                       float width,
                       float height,
                       float tlX,
                       float tlY,
                       float trX,
                       float trY,
                       float brX,
                       float brY,
                       float blX,
                       float blY,
                       float strength) {
        this.active = active;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.tlX = tlX;
        this.tlY = tlY;
        this.trX = trX;
        this.trY = trY;
        this.brX = brX;
        this.brY = brY;
        this.blX = blX;
        this.blY = blY;
        this.strength = strength;
        this.dstTlX = x + tlX * strength;
        this.dstTlY = y + tlY * strength;
        this.dstTrX = x + width + trX * strength;
        this.dstTrY = y + trY * strength;
        this.dstBrX = x + width + brX * strength;
        this.dstBrY = y + height + brY * strength;
        this.dstBlX = x + blX * strength;
        this.dstBlY = y + height + blY * strength;

        double dx1 = dstTrX - dstBrX;
        double dy1 = dstTrY - dstBrY;
        double dx2 = dstBlX - dstBrX;
        double dy2 = dstBlY - dstBrY;
        double dx3 = dstTlX - dstTrX + dstBrX - dstBlX;
        double dy3 = dstTlY - dstTrY + dstBrY - dstBlY;
        double det = dx1 * dy2 - dx2 * dy1;
        double g = 0.0;
        double h = 0.0;
        if (Math.abs(det) > 0.000001) {
            g = (dx3 * dy2 - dx2 * dy3) / det;
            h = (dx1 * dy3 - dx3 * dy1) / det;
        }
        this.h00 = dstTrX - dstTlX + g * dstTrX;
        this.h01 = dstBlX - dstTlX + h * dstBlX;
        this.h02 = dstTlX;
        this.h10 = dstTrY - dstTlY + g * dstTrY;
        this.h11 = dstBlY - dstTlY + h * dstBlY;
        this.h12 = dstTlY;
        this.h20 = g;
        this.h21 = h;
        this.affine = g == 0.0 && h == 0.0;
        double invW = width != 0.0f ? 1.0 / width : 0.0;
        double invH = height != 0.0f ? 1.0 / height : 0.0;
        this.a00 = this.h00 * invW;
        this.a01 = this.h01 * invH;
        this.a02 = this.h02 - this.h00 * x * invW - this.h01 * y * invH;
        this.a10 = this.h10 * invW;
        this.a11 = this.h11 * invH;
        this.a12 = this.h12 - this.h10 * x * invW - this.h11 * y * invH;
        this.b00 = this.h20 * invW;
        this.b01 = this.h21 * invH;
        this.b02 = 1.0 - this.h20 * x * invW - this.h21 * y * invH;
    }

    public static RenderWarp corners(float x,
                                     float y,
                                     float width,
                                     float height,
                                     float tlX,
                                     float tlY,
                                     float trX,
                                     float trY,
                                     float brX,
                                     float brY,
                                     float blX,
                                     float blY) {
        return corners(x, y, width, height, tlX, tlY, trX, trY, brX, brY, blX, blY, 1.0f);
    }

    public static RenderWarp corners(float x,
                                     float y,
                                     float width,
                                     float height,
                                     float tlX,
                                     float tlY,
                                     float trX,
                                     float trY,
                                     float brX,
                                     float brY,
                                     float blX,
                                     float blY,
                                     float strength) {
        if (Math.abs(width) <= 0.0001f || Math.abs(height) <= 0.0001f || Math.abs(strength) <= 0.0001f) {
            return IDENTITY;
        }
        return new RenderWarp(true, x, y, width, height,
                tlX, tlY, trX, trY, brX, brY, blX, blY, clampStrength(strength));
    }

    public static RenderWarp tilt(float x,
                                  float y,
                                  float width,
                                  float height,
                                  float strength,
                                  float hover,
                                  float mouseX,
                                  float mouseY) {
        if (Math.abs(width) <= 0.0001f || Math.abs(height) <= 0.0001f) {
            return IDENTITY;
        }

        float cx = x + width * 0.5f;
        float cy = y + height * 0.5f;
        float dx = clamp((mouseX - cx) / width, -1.0f, 1.0f);
        float dy = clamp((mouseY - cy) / height, -1.0f, 1.0f);
        float amount = Math.max(0.0f, hover) * strength;
        if (Math.abs(amount) <= 0.0001f) {
            return IDENTITY;
        }

        return angles(x, y, width, height, -dx * amount, dy * amount, 0.0f,
                3.5f, 1.0f, 1.0f + Math.max(0.0f, hover) * 0.025f);
    }

    public static RenderWarp angles(float x,
                                    float y,
                                    float width,
                                    float height,
                                    float yawDeg,
                                    float pitchDeg,
                                    float rollDeg) {
        return angles(x, y, width, height, yawDeg, pitchDeg, rollDeg, 3.5f, 1.0f, 1.0f);
    }

    public static RenderWarp perspective(float x,
                                         float y,
                                         float width,
                                         float height,
                                         float yawDeg,
                                         float pitchDeg,
                                         float rollDeg,
                                         float depth,
                                         float perspective,
                                         float scale) {
        return angles(x, y, width, height, yawDeg, pitchDeg, rollDeg, depth, perspective, scale);
    }

    public static RenderWarp angles(float x,
                                    float y,
                                    float width,
                                    float height,
                                    float yawDeg,
                                    float pitchDeg,
                                    float rollDeg,
                                    float depth,
                                    float perspective,
                                    float scale) {
        if (Math.abs(width) <= 0.0001f || Math.abs(height) <= 0.0001f) {
            return IDENTITY;
        }
        if (Math.abs(yawDeg) <= 0.0001f
                && Math.abs(pitchDeg) <= 0.0001f
                && Math.abs(rollDeg) <= 0.0001f
                && Math.abs(scale - 1.0f) <= 0.0001f) {
            return IDENTITY;
        }

        float cx = x + width * 0.5f;
        float cy = y + height * 0.5f;
        float cameraDistance = Math.max(1.0f, Math.max(Math.abs(width), Math.abs(height)) * Math.max(0.75f, depth));
        float persp = Math.max(0.0f, perspective);
        float s = Math.max(0.05f, scale);

        float[] projected = PROJECTED_CORNERS.get();
        float yaw = (float) Math.toRadians(clamp(yawDeg, -85.0f, 85.0f));
        float pitch = (float) Math.toRadians(clamp(pitchDeg, -85.0f, 85.0f));
        float roll = (float) Math.toRadians(rollDeg);
        float cosX = (float) Math.cos(pitch);
        float sinX = (float) Math.sin(pitch);
        float cosY = (float) Math.cos(yaw);
        float sinY = (float) Math.sin(yaw);
        float cosZ = (float) Math.cos(roll);
        float sinZ = (float) Math.sin(roll);
        projectCorner(projected, 0, -width * 0.5f, -height * 0.5f,
                cosX, sinX, cosY, sinY, cosZ, sinZ, cameraDistance, persp, s, cx, cy);
        projectCorner(projected, 2, width * 0.5f, -height * 0.5f,
                cosX, sinX, cosY, sinY, cosZ, sinZ, cameraDistance, persp, s, cx, cy);
        projectCorner(projected, 4, width * 0.5f, height * 0.5f,
                cosX, sinX, cosY, sinY, cosZ, sinZ, cameraDistance, persp, s, cx, cy);
        projectCorner(projected, 6, -width * 0.5f, height * 0.5f,
                cosX, sinX, cosY, sinY, cosZ, sinZ, cameraDistance, persp, s, cx, cy);

        return corners(
                x, y, width, height,
                projected[0] - x, projected[1] - y,
                projected[2] - (x + width), projected[3] - y,
                projected[4] - (x + width), projected[5] - (y + height),
                projected[6] - x, projected[7] - (y + height),
                1.0f
        );
    }

    private static void projectCorner(float[] out,
                                      int offset,
                                      float localX,
                                      float localY,
                                      float cosX,
                                      float sinX,
                                      float cosY,
                                      float sinY,
                                      float cosZ,
                                      float sinZ,
                                      float cameraDistance,
                                      float perspective,
                                      float scale,
                                      float centerX,
                                      float centerY) {
        float x0 = localX;
        float y0 = localY;
        float z0 = 0.0f;

        float y1 = y0 * cosX - z0 * sinX;
        float z1 = y0 * sinX + z0 * cosX;
        float x1 = x0;

        float x2 = x1 * cosY + z1 * sinY;
        float z2 = -x1 * sinY + z1 * cosY;
        float y2 = y1;

        float x3 = x2 * cosZ - y2 * sinZ;
        float y3 = x2 * sinZ + y2 * cosZ;
        float z3 = z2;

        float denom = Math.max(cameraDistance * 0.15f, cameraDistance + z3 * perspective);
        float p = cameraDistance / denom;
        out[offset] = centerX + x3 * p * scale;
        out[offset + 1] = centerY + y3 * p * scale;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clampStrength(float value) {
        return clamp(value, -4.0f, 4.0f);
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    public boolean active() {
        return active;
    }

    public float x() {
        return x;
    }

    public float y() {
        return y;
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public RenderWarp withStrength(float multiplier) {
        if (!active) return this;
        return corners(x, y, width, height, tlX, tlY, trX, trY, brX, brY, blX, blY, strength * multiplier);
    }

    public double mapX(double px, double py) {
        if (!active) return px;
        if (affine) return a00 * px + a01 * py + a02;
        double denom = b00 * px + b01 * py + b02;
        if (Math.abs(denom) <= 0.000001) return px;
        return (a00 * px + a01 * py + a02) / denom;
    }

    public double mapY(double px, double py) {
        if (!active) return py;
        if (affine) return a10 * px + a11 * py + a12;
        double denom = b00 * px + b01 * py + b02;
        if (Math.abs(denom) <= 0.000001) return py;
        return (a10 * px + a11 * py + a12) / denom;
    }

    public double interpolationInvW(double px, double py) {
        if (!active || affine) return 1.0;
        double denom = b00 * px + b01 * py + b02;
        if (Math.abs(denom) <= 0.000001) return 1.0;
        return 1.0 / denom;
    }

    public void map(double px, double py, double[] out) {
        if (out == null || out.length < 2) return;
        if (!active) {
            out[0] = px;
            out[1] = py;
            return;
        }
        mapProjective(px, py, out);
    }

    public boolean inverse(double screenX, double screenY, double[] out) {
        if (out == null || out.length < 2 || !Double.isFinite(screenX) || !Double.isFinite(screenY)) return false;
        if (!active) {
            out[0] = screenX;
            out[1] = screenY;
            return true;
        }
        double a = h00 - screenX * h20;
        double b = h01 - screenX * h21;
        double c = h10 - screenY * h20;
        double d = h11 - screenY * h21;
        double e = screenX - h02;
        double f = screenY - h12;
        double det = a * d - b * c;
        if (!Double.isFinite(det) || Math.abs(det) < 1e-10) return false;
        double u = (e * d - b * f) / det;
        double v = (a * f - e * c) / det;
        double denom = h20 * u + h21 * v + 1.0;
        double px = x + u * width;
        double py = y + v * height;
        if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(denom) || Math.abs(denom) < 1e-6) return false;
        out[0] = px;
        out[1] = py;
        return true;
    }

    public void originalCorner(int corner, double[] out) {
        if (out == null || out.length < 2) return;
        switch (corner) {
            case 0 -> {
                out[0] = x;
                out[1] = y;
            }
            case 1 -> {
                out[0] = x + width;
                out[1] = y;
            }
            case 2 -> {
                out[0] = x + width;
                out[1] = y + height;
            }
            case 3 -> {
                out[0] = x;
                out[1] = y + height;
            }
            default -> {
                out[0] = x;
                out[1] = y;
            }
        }
    }

    public void warpedCorner(int corner, double[] out) {
        if (out == null || out.length < 2) return;
        switch (corner) {
            case 0 -> {
                out[0] = dstTlX;
                out[1] = dstTlY;
            }
            case 1 -> {
                out[0] = dstTrX;
                out[1] = dstTrY;
            }
            case 2 -> {
                out[0] = dstBrX;
                out[1] = dstBrY;
            }
            case 3 -> {
                out[0] = dstBlX;
                out[1] = dstBlY;
            }
            default -> {
                out[0] = dstTlX;
                out[1] = dstTlY;
            }
        }
    }

    private void mapProjective(double px, double py, double[] out) {
        if (affine) {
            out[0] = a00 * px + a01 * py + a02;
            out[1] = a10 * px + a11 * py + a12;
            return;
        }
        double denom = b00 * px + b01 * py + b02;
        if (Math.abs(denom) <= 0.000001) {
            out[0] = px;
            out[1] = py;
            return;
        }
        out[0] = (a00 * px + a01 * py + a02) / denom;
        out[1] = (a10 * px + a11 * py + a12) / denom;
    }
}
