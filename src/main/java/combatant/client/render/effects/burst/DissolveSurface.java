/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.burst;

import combatant.client.render.effects.collapse.ModelCollapseCapture.Snapshot;
import combatant.client.render.effects.collapse.ModelCollapseCapture.Vertex;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

public final class DissolveSurface {
    private DissolveSurface() {}
    private record Triangle(Vec3 a, Vec3 b, Vec3 c, double end) {}

    /**
     * Samples the captured faces by surface area and returns world-space positions.
     * An empty result denotes a nonpositive count or a snapshot without usable surface area.
     */
    public static List<Vec3> sample(Snapshot snapshot, int count, long seed) {
        ArrayList<Triangle> triangles = new ArrayList<>();
        double total = 0;
        for (var face : snapshot.faces()) {
            Vec3 a = vec(face.a()), b = vec(face.b()), c = vec(face.c());
            total = add(triangles, total, a,b,c);
            if (face.d() != null) total = add(triangles, total,a,c,vec(face.d()));
        }
        if (!(total > 0) || count <= 0) return List.of();
        SplittableRandom random = new SplittableRandom(seed);
        ArrayList<Vec3> result = new ArrayList<>(count);
        for (int i=0; i<count; i++) {
            double area = random.nextDouble(total);
            int lo = 0, hi = triangles.size()-1;
            while (lo < hi) {
                int mid = (lo+hi) >>> 1;
                if (area < triangles.get(mid).end) hi = mid; else lo = mid+1;
            }
            Triangle t = triangles.get(lo);
            double u = Math.sqrt(random.nextDouble()), v = random.nextDouble();
            result.add(snapshot.target().origin().add(t.a.scale(1-u)).add(t.b.scale(u*(1-v))).add(t.c.scale(u*v)));
        }
        return List.copyOf(result);
    }
    private static double add(List<Triangle> triangles,double total,Vec3 a,Vec3 b,Vec3 c) {
        double area = b.subtract(a).cross(c.subtract(a)).length()*0.5;
        if (Double.isFinite(area) && area > 1e-9) { total += area; triangles.add(new Triangle(a,b,c,total)); }
        return total;
    }
    private static Vec3 vec(Vertex v) { return new Vec3(v.x(),v.y(),v.z()); }
}
