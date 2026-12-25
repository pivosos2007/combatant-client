/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.logo;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class LogoAnimationControllerTest {
    @Test void deterministicPartitionAndSeek() {
        var a=new LogoAnimationController(); var b=new LogoAnimationController();
        a.advance(.9);
        for(int i=0;i<54;i++) b.advance(1.0/60);
        assertEquals(a.frame(),b.frame());
        b.seek(.9);
        assertEquals(a.frame(),b.frame());
        assertTrue(a.frame().emission()>.035f);
    }
    @Test void pauseAndRestore() {
        var a=new LogoAnimationController();
        a.skipIntro(); a.activate(); a.hover(true,.7f,.3f); a.advance(.1);
        var snap=a.snapshot(); var frame=a.frame();
        a.pause(true); a.advance(2); assertEquals(frame,a.frame());
        a.restore(snap); a.advance(.4); var later=a.frame();
        a.restore(snap); a.advance(.4); assertEquals(later,a.frame());
    }
    @Test void interruptedActivationDoesNotJump() {
        var a=new LogoAnimationController();
        a.skipIntro(); a.activate(); a.advance(.3);
        var before=a.frame(); a.activate();
        assertEquals(before.emission(),a.frame().emission());
        a.advance(.1); assertTrue(a.frame().emission()>before.emission());
        a.advance(3); assertEquals(LogoAnimationController.State.IDLE,a.frame().state());
    }
    @Test void hoverIsContinuous() {
        var a=new LogoAnimationController(); a.skipIntro(); var before=a.frame();
        a.hover(true,1,1); assertEquals(before.light(),a.frame().light());
        a.advance(.1); assertTrue(a.frame().tiltY()>0);
        var moving=a.frame(); a.hover(false,0,0);
        assertEquals(moving.tiltY(),a.frame().tiltY());
        assertEquals(moving.light(),a.frame().light());
        a.advance(1); assertTrue(Math.abs(a.frame().tiltY())<.001);
    }
    @Test void materialAndLightingParametersAreBounded() {
        var m=new LogoMaterial(0,10,-1,10,Float.NaN,5,3);
        assertEquals(1f,m.metallic()); assertEquals(.08f,m.roughness()); assertEquals(1f,m.reflection());
        var l=new LogoLighting(0,Float.NaN,-1,99,0,-1,2);
        assertEquals(0f,l.intensity()); assertEquals(8f,l.halo()); assertEquals(.001f,l.spillRadius());
    }
}
