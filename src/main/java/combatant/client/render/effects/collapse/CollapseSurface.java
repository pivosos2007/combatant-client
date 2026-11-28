/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import combatant.client.render.effects.collapse.ModelCollapseCapture.Face;
import combatant.client.render.effects.collapse.ModelCollapseCapture.Vertex;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class CollapseSurface {
    private CollapseSurface() {}

    record Sample(Identifier texture, int tint, Vertex center, float half) {}

    private static double triangleArea(Vertex a, Vertex b, Vertex c) {
        double ux = b.x()-a.x(), uy = b.y()-a.y(), uz = b.z()-a.z();
        double vx = c.x()-a.x(), vy = c.y()-a.y(), vz = c.z()-a.z();
        double x = uy*vz-uz*vy, y = uz*vx-ux*vz, z = ux*vy-uy*vx;
        return 0.5*Math.sqrt(x*x+y*y+z*z);
    }

    static double area(Face f) {
        return triangleArea(f.a(), f.b(), f.c()) + (f.triangle() ? 0 : triangleArea(f.a(), f.c(), f.d()));
    }

    static List<Sample> sample(List<Face> faces, double size, int budget, Random random) {
        double total = 0;
        double[] areas = new double[faces.size()];
        for (int i = 0; i < areas.length; i++) total += areas[i] = area(faces.get(i));
        if (!(total > 1e-8) || budget <= 0) return List.of();
        int count = Math.min(budget, Math.max(1, (int)Math.ceil(total/(size*size))));
        float half = (float)(Math.max(size, Math.sqrt(total/count))*0.5);
        double stride = total/count;
        double next = stride*0.5;
        double cumulative = 0;
        ArrayList<Sample> out = new ArrayList<>(count);
        for (int i = 0; i < areas.length && out.size() < count; i++) {
            Face f = faces.get(i);
            double end = cumulative + areas[i];
            int cells = 0;
            while (next < end && out.size() + cells < count) {
                cells++;
                next += stride;
            }
            cumulative = end;
            if (cells == 0) continue;
            if (!f.triangle()) {
                double aspect = f.a().distance(f.b()) / Math.max(1e-6, f.a().distance(f.d()));
                int columns = Math.max(1, Math.min(cells, (int)Math.round(Math.sqrt(cells*aspect))));
                int rows = (cells+columns-1)/columns;
                for (int j = 0; j < cells; j++) {
                    int row = j/columns;
                    int rowCount = Math.min(columns, cells-row*columns);
                    float u = ((j%columns)+0.5f)/rowCount;
                    float v = (row+0.5f)/rows;
                    Vertex center = f.a().mix(f.b(),u).mix(f.d().mix(f.c(),u),v);
                    out.add(new Sample(f.texture(), f.tint(), center, half));
                }
            } else {
                double phase = random.nextDouble();
                for (int j = 0; j < cells; j++) {
                    float s = (float)Math.sqrt((j+0.5)/cells);
                    double v = phase + j*0.6180339887498949;
                    Vertex center = f.a().mix(f.b().mix(f.c(), (float)(v-Math.floor(v))), s);
                    out.add(new Sample(f.texture(), f.tint(), center, half));
                }
            }
        }
        return List.copyOf(out);
    }

    static float[] yBounds(List<Face> faces) {
        float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        for (Face face : faces) {
            min = Math.min(min, Math.min(face.a().y(), Math.min(face.b().y(), face.c().y())));
            max = Math.max(max, Math.max(face.a().y(), Math.max(face.b().y(), face.c().y())));
            if (face.d() != null) { min = Math.min(min, face.d().y()); max = Math.max(max, face.d().y()); }
        }
        return new float[]{min,max};
    }

    // The output array must hold up to six vertices; intersection vertices interpolate face UVs.
    static int remaining(Face face, float plane, boolean topDown, Vertex[] out) {
        int count = face.triangle() ? 3 : 4;
        int size = 0;
        Vertex previous = vertex(face, count-1);
        boolean wasInside = topDown ? previous.y() <= plane : previous.y() >= plane;
        for (int i = 0; i < count; i++) {
            Vertex current = vertex(face,i);
            boolean inside = topDown ? current.y() <= plane : current.y() >= plane;
            if (inside != wasInside) out[size++] = previous.mix(current,(plane-previous.y())/(current.y()-previous.y()));
            if (inside) out[size++] = current;
            wasInside = inside;
            previous = current;
        }
        return size;
    }

    private static Vertex vertex(Face f, int i) {
        return switch (i) { case 0 -> f.a(); case 1 -> f.b(); case 2 -> f.c(); default -> f.d(); };
    }

    static Vector3f normal(Face f, Vector3f out) {
        out.set(f.b().x()-f.a().x(), f.b().y()-f.a().y(), f.b().z()-f.a().z())
                .cross(f.c().x()-f.a().x(), f.c().y()-f.a().y(), f.c().z()-f.a().z());
        return out.lengthSquared() < 1e-10f ? out.set(0, 1, 0) : out.normalize();
    }
}
