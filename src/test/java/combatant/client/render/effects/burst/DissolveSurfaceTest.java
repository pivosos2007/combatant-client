/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.burst;

import combatant.client.render.effects.collapse.ModelCollapseCapture.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DissolveSurfaceTest {
    private static Vertex v(float x,float y,float z) { return new Vertex(x,y,z,0,0); }
    private static final Target TARGET = new Target(new UUID(1,2), 3, 0,
            new Vec3(100,64,-100),Vec3.ZERO,2,false,true);

    @Test void weightedSamplesStayOnActualFaces() {
        Face small = new Face(null,-1,v(0,0,0),v(1,0,0),v(0,1,0),null);
        Face large = new Face(null,-1,v(0,0,1),v(2,0,1),v(0,2,1),null);
        var points = DissolveSurface.sample(new Snapshot(TARGET,0,List.of(small,large)),10000,17);
        assertEquals(10000,points.size());
        int largeCount=0;
        for (Vec3 point:points) {
            double x=point.x-100, y=point.y-64;
            assertTrue(x >= -1e-8 && y >= -1e-8);
            if (Math.abs(point.z+99)<1e-8) { largeCount++; assertTrue(x+y<=2+1e-8); }
            else { assertEquals(-100,point.z,1e-8); assertTrue(x+y<=1+1e-8); }
        }
        assertTrue(largeCount>7800 && largeCount<8200);
        assertEquals(points,DissolveSurface.sample(new Snapshot(TARGET,0,List.of(small,large)),10000,17));
    }

    @Test void degenerateSurfacesAreIgnored() {
        Face degenerate = new Face(null,-1,v(0,0,0),v(1,0,0),v(2,0,0),null);
        assertTrue(DissolveSurface.sample(new Snapshot(TARGET,0,List.of(degenerate)),280,17).isEmpty());
    }
}
