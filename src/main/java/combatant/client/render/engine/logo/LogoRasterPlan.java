/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

/** Target sizes in physical framebuffer pixels. Mesh and bloom have independent budgets. */
record LogoRasterPlan(int outputWidth,int outputHeight,int meshWidth,int meshHeight,int bloomWidth,int bloomHeight) {
    private static final int MAX_DIMENSION=4096;
    private static final int MAX_OUTPUT_PIXELS=4_000_000;
    private static final int MAX_MESH_PIXELS=8_000_000;

    static LogoRasterPlan of(float width,float height,boolean showroom,boolean high) {
        if (!(width>0 && height>0) || !Float.isFinite(width) || !Float.isFinite(height)) {
            throw new IllegalArgumentException("Invalid logo raster bounds");
        }
        if (!showroom) {
            float scale=Math.min(1f,1024f/Math.max(width,height));
            int ow=Math.max(2,Math.round(width*scale)),oh=Math.max(2,Math.round(height*scale));
            int ss=high && Math.max(ow,oh)<=512?2:1;
            return new LogoRasterPlan(ow,oh,ow*ss,oh*ss,ow*ss,oh*ss);
        }
        double scale=Math.min(1d,Math.min(MAX_DIMENSION/(double)Math.max(width,height),
                Math.sqrt(MAX_OUTPUT_PIXELS/((double)width*height))));
        int ow=Math.max(2,scale==1d?Math.round(width):(int)Math.floor(width*scale));
        int oh=Math.max(2,scale==1d?Math.round(height):(int)Math.floor(height*scale));
        double ss=high?Math.min(2d,Math.min(MAX_DIMENSION/(double)Math.max(ow,oh),
                Math.sqrt(MAX_MESH_PIXELS/((double)ow*oh)))):1d;
        int mw=Math.max(ow,(int)Math.floor(ow*ss)),mh=Math.max(oh,(int)Math.floor(oh*ss));
        return new LogoRasterPlan(ow,oh,mw,mh,Math.max(2,(ow+3)/4),Math.max(2,(oh+3)/4));
    }
}
