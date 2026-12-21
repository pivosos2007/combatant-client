/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.LogoPipelines;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiTexturedQuadComponent;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import combatant.client.util.logging.DebugLog;
import net.minecraft.resources.Identifier;
import java.io.IOException;
import java.util.Objects;
import java.util.OptionalDouble;

/** One animation instance per host. Submit at most once per frame; bounds are logical UI units. */
public final class LogoRenderer {
    public enum Quality { COMPACT, BALANCED, HIGH }
    public enum Presentation { UI, SHOWROOM }
    private static final Identifier C_MASK=svg("cb-c"), B_MASK=svg("cb-b"), RED_MASK=svg("cb-redline");
    private static final ShaderUniformBindings.Block FRAME_BLOCK = ShaderUniformBindings.block("LogoFrame");
    private static final float ASPECT=1025f/440f;
    private static CombatantRhi failedBackend;
    private final String host;
    private final LogoAnimationController animation;
    private LogoMaterial c=LogoMaterial.C, b=LogoMaterial.B, red=LogoMaterial.RED;
    private Quality quality=Quality.HIGH;
    private Presentation presentation=Presentation.UI;
    private LogoLighting lighting=LogoLighting.STUDIO;
    private long lastFrame=Long.MIN_VALUE;

    public LogoRenderer(String host) { this(host, LogoAnimationController.Motion.DEFAULT); }
    public LogoRenderer(String host, LogoAnimationController.Motion motion) {
        this.host=Objects.requireNonNull(host);
        this.animation=new LogoAnimationController(motion);
    }
    public LogoAnimationController animation() { return animation; }
    public void materials(LogoMaterial c, LogoMaterial b, LogoMaterial red) {
        this.c=Objects.requireNonNull(c); this.b=Objects.requireNonNull(b); this.red=Objects.requireNonNull(red);
    }
    public void presentation(Presentation presentation) { this.presentation=Objects.requireNonNull(presentation); }
    public void quality(Quality quality) { this.quality=Objects.requireNonNull(quality); }
    public void lighting(LogoLighting lighting) { this.lighting=Objects.requireNonNull(lighting); }
    static void resetFailure() { failedBackend=null; }
    public static void prewarm() {
        combatant.client.render.engine.svg.SvgMsdfRegistry.preload(C_MASK);
        combatant.client.render.engine.svg.SvgMsdfRegistry.preload(B_MASK);
        combatant.client.render.engine.svg.SvgMsdfRegistry.preload(RED_MASK);
        var rhi=CombatantRenderSystem.rhi();
        if (rhi.capabilities().maxColorAttachments()<2) return;
        try { LogoMesh.get(rhi); }
        catch (IOException | RuntimeException | LinkageError e) { reportFailure(rhi,e); }
    }

    /** Updates the host animation at most once per frame, allowing the environment to use the same emission as the mesh. */
    public LogoAnimationController.Frame prepareFrame(float x, float y, float width, float height,
                                                       float mouseX, float mouseY, float dt, boolean interactive) {
        var resources=CombatantRenderSystem.resources();
        if (lastFrame!=resources.frameId()) {
            boolean hovered=interactive && width>0 && height>0 && mouseX>=x && mouseX<=x+width && mouseY>=y && mouseY<=y+height;
            animation.hover(hovered, hovered ? (mouseX-x)*2/width-1 : 0,
                    hovered ? (mouseY-y)*2/height-1 : 0);
            animation.advance(dt);
            lastFrame=resources.frameId();
        }
        return animation.frame();
    }

    public void render(float x, float y, float width, float height, float mouseX, float mouseY, float dt, boolean interactive) {
        if (!(width>0 && height>0) || !Float.isFinite(x+y+width+height)) return;
        var frame=prepareFrame(x,y,width,height,mouseX,mouseY,dt,interactive);
        var viewport=ViewportContext.current();
        float scaleX=viewport.framebufferWidth()/Math.max(1f,viewport.width());
        float scaleY=viewport.framebufferHeight()/Math.max(1f,viewport.height());
        if (presentation==Presentation.SHOWROOM) {
            float right=Math.round((x+width)*scaleX)/scaleX;
            float bottom=Math.round((y+height)*scaleY)/scaleY;
            x=Math.round(x*scaleX)/scaleX;
            y=Math.round(y*scaleY)/scaleY;
            width=Math.max(1f/scaleX,right-x);
            height=Math.max(1f/scaleY,bottom-y);
        }
        float logoWidth=Math.min(width*(presentation==Presentation.SHOWROOM?.76f:.84f),height*.80f*ASPECT);
        var rhi=CombatantRenderSystem.rhi();
        if (quality!=Quality.COMPACT && logoWidth*scaleX>=48 && rhi!=failedBackend && rhi.capabilities().maxColorAttachments()>=2) {
            try {
                renderMesh(rhi,x,y,width,height,logoWidth,scaleX,scaleY,frame);
                return;
            } catch (IOException | RuntimeException | LinkageError e) { reportFailure(rhi,e); }
        }
        renderCompact(x,y,width,height,logoWidth,frame);
    }

    private void renderMesh(CombatantRhi rhi, float x, float y, float width, float height, float logoWidth,
                            float scaleX, float scaleY, LogoAnimationController.Frame frame) throws IOException {
        boolean showroom=presentation==Presentation.SHOWROOM;
        var raster=LogoRasterPlan.of(width*scaleX,height*scaleY,showroom,quality==Quality.HIGH);
        int outputW=raster.outputWidth(),outputH=raster.outputHeight();
        int w=raster.meshWidth(),h=raster.meshHeight();
        int bloomW=raster.bloomWidth(),bloomH=raster.bloomHeight();
        String key="cb-logo-"+host+"-"+w+"x"+h;
        var resources=rhi.resources();
        var surface=resources.frameTransientHdrOrSdr(key+"-surface",w,h,true,"LogoRenderer");
        boolean hdr=surface.getColorTextureView().texture().getFormat()==GpuFormat.RGBA16_FLOAT;
        var emission=resources.frameTransient(new TransientTargetDescriptor(key+"-emission",w,h,false,
                hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM,1,TransientTargetDescriptor.Lifetime.FRAME,"LogoRenderer"));
        var blurX=resources.frameTransient(new TransientTargetDescriptor(key+"-blur-x",bloomW,bloomH,false,
                hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM,1,TransientTargetDescriptor.Lifetime.FRAME,"LogoRenderer"));
        var blurY=resources.frameTransient(new TransientTargetDescriptor(key+"-blur-y",bloomW,bloomH,false,
                hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM,1,TransientTargetDescriptor.Lifetime.FRAME,"LogoRenderer"));
        var output=resources.frameTransient(TransientTargetDescriptor.frame(key+"-output",outputW,outputH,false,"LogoRenderer"));
        float pitch=frame.tiltX(), yaw=frame.tiltY();
        if (presentation==Presentation.SHOWROOM) {
            double time=animation.elapsedSeconds();
            pitch+=.17f+.023f*(float)Math.sin(time*.53);
            yaw-=.55f+.035f*(float)Math.sin(time*.39);
        }
        var writer=FRAME_BLOCK.writer();
        writer.vec4("u_View",2*logoWidth/width,2*logoWidth/height,pitch,yaw)
                .vec4("u_Animation",frame.reveal(),frame.emission(),frame.light(),lighting.halo())
                .vec4("u_CColor",r(c),g(c),blue(c),c.metallic())
                .vec4("u_COptics",c.roughness(),c.anisotropy(),c.reflection(),c.clearcoat())
                .vec4("u_BColor",r(b),g(b),blue(b),b.metallic())
                .vec4("u_BOptics",b.roughness(),b.anisotropy(),b.reflection(),b.clearcoat())
                .vec4("u_RedColor",r(red),g(red),blue(red),red.metallic())
                .vec4("u_RedOptics",red.roughness(),red.anisotropy(),red.reflection(),red.clearcoat())
                .vec4("u_Bevel",c.bevelLight(),b.bevelLight(),red.bevelLight(),lighting.spillRadius())
                .vec4("u_EmissionLight",channel(lighting.emissiveRgb(),16),channel(lighting.emissiveRgb(),8),
                        channel(lighting.emissiveRgb(),0),lighting.intensity())
                .vec4("u_Effects",lighting.core(),lighting.spill(),lighting.contact(),
                        presentation==Presentation.SHOWROOM?1.8f:1f);
        var uniforms=writer.upload(4);
        rhi.drawMesh(RhiDrawCommand.builder("CB logo surface + emission")
                .pipeline(hdr?LogoPipelines.MESH_HDR:LogoPipelines.MESH_SDR)
                .colorAttachment(0,surface.getColorTextureView()).clearColor(0,0)
                .colorAttachment(1,emission.getColorTextureView()).clearColor(1,0)
                .depthAttachment(surface.getDepthTextureView()).clearDepth(OptionalDouble.of(0))
                .mesh(LogoMesh.get(rhi).handle()).uniform("LogoFrame",uniforms).build());
        var sampler=resources.samplers().get(AddressMode.CLAMP_TO_EDGE,AddressMode.CLAMP_TO_EDGE,
                FilterMode.LINEAR,FilterMode.LINEAR,false);
        var bloomSource=emission.getColorTextureView();
        if (showroom) {
            var reduced=resources.frameTransient(new TransientTargetDescriptor(key+"-bloom-source",bloomW,bloomH,false,
                    hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM,1,TransientTargetDescriptor.Lifetime.FRAME,"LogoRenderer"));
            FullScreenRenderer.draw(reduced,hdr?LogoPipelines.REDUCE_HDR:LogoPipelines.REDUCE_SDR)
                    .sampler("u_Emission",bloomSource,sampler).end();
            bloomSource=reduced.getColorTextureView();
        }
        FullScreenRenderer.draw(blurX,hdr?LogoPipelines.BLUR_X_HDR:LogoPipelines.BLUR_X_SDR)
                .sampler("u_Emission",bloomSource,sampler).end();
        FullScreenRenderer.draw(blurY,hdr?LogoPipelines.BLUR_Y_HDR:LogoPipelines.BLUR_Y_SDR)
                .sampler("u_Emission",blurX.getColorTextureView(),sampler).end();
        FullScreenRenderer.draw(output,hdr?LogoPipelines.COMPOSITE_HDR:LogoPipelines.COMPOSITE_SDR)
                .uniform("LogoFrame",uniforms).sampler("u_Surface",surface.getColorTextureView(),sampler)
                .sampler("u_Emission",emission.getColorTextureView(),sampler)
                .sampler("u_Halo",blurY.getColorTextureView(),sampler).end();
        CombatantRenderSystem.ui().drawContext().submit(UiTexturedQuadComponent.uv(output.getColorTextureView(),sampler,
                x,y,width,height,0,1,1,0,0xFFFFFFFF));
    }

    private void renderCompact(float x,float y,float width,float height,float logoWidth,LogoAnimationController.Frame frame) {
        float size=logoWidth*(1065f/1025f);
        float left=x+(width-size)*.5f,top=y+(height-size)*.5f;
        var ctx=CombatantRenderSystem.ui().drawContext();
        ctx.submit(UiSvgComponent.of(C_MASK,left,top,size,size,SvgRenderOptions.overrideColor(0xFF000000|c.rgb())).opacity(frame.reveal()));
        ctx.submit(UiSvgComponent.of(B_MASK,left,top,size,size,SvgRenderOptions.overrideColor(0xFF000000|b.rgb())).opacity(frame.reveal()));
        ctx.submit(UiSvgComponent.of(RED_MASK,left,top,size,size,SvgRenderOptions.overrideColor(0xFF000000|red.rgb())).opacity(frame.reveal()));
        ctx.submit(UiSvgComponent.of(RED_MASK,left,top,size,size,SvgRenderOptions.overrideColor(0xFF000000|lighting.emissiveRgb())).opacity(frame.reveal()*frame.emission()*Math.min(1f,lighting.intensity()/3.5f)));
    }
    private static void reportFailure(CombatantRhi rhi,Throwable e) {
        failedBackend=rhi;
        DebugLog.warnOnce("logo.mesh.fallback","[Logo] 3D rendering unavailable; using compact SVG: %s",e.toString());
    }
    private static Identifier svg(String name) { return Identifier.fromNamespaceAndPath("combatant","svg/logo/"+name+".svg"); }
    private static float channel(int rgb,int shift) { return ((rgb>>shift)&255)/255f; }
    private static float r(LogoMaterial m) { return ((m.rgb()>>16)&255)/255f; }
    private static float g(LogoMaterial m) { return ((m.rgb()>>8)&255)/255f; }
    private static float blue(LogoMaterial m) { return (m.rgb()&255)/255f; }
}
