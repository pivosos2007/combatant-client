/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const fs = require('node:fs')
const { execFileSync } = require('node:child_process')
const { chromium } = require('playwright-core')
process.chdir(__dirname)

/**
 * Regenerates the PNG variants, preview, Intake ICO and five Minecraft window PNGs.
 * Paths resolve from this script's directory. The SVG substitutions depend on the
 * exact fills and dimensions in cb.svg. Mode indices must match case.frag.
 * Edge owns the WebGL contexts until browser shutdown. GPU selection is reported
 * when available and can vary by host. ImageMagick writes each output immediately.
 *
 * @returns {Promise<void>} Resolves after browser cleanup. A render or conversion
 * failure rejects the promise and may leave previously written outputs in place.
 */
async function render() {
  const browser = await chromium.launch({channel:'msedge', args:['--enable-gpu']})
  try {
    const page = await browser.newPage()
    const svg = fs.readFileSync('../src/modules/client/src/main/resources/assets/combatant/logo/cb.svg','utf8')
      .replaceAll('#0B0B0B','#ffffff').replace('#DB0107','#ff0000')
      .replace('width="1024" height="440"', 'width="3075" height="1320"')
    const shader = fs.readFileSync('case.frag','utf8')
    for (const [mode,name] of ['redline','titanium','intake'].entries()) {
      // Only the PNG data URL and renderer label cross back to Node. The page owns all GL objects.
      const result = await page.evaluate(async ({svg,shader,mode}) => {
        const canvas = document.createElement('canvas')
        canvas.width = canvas.height = 3072
        const gl = canvas.getContext('webgl2',{premultipliedAlpha:false})
        if (!gl) throw Error('WebGL 2 unavailable')
        const program = gl.createProgram()
        /**
         * Compiles one GLSL ES stage in the current page context before program linking.
         *
         * @param {number} type WebGL vertex or fragment shader enum
         * @param {string} source complete source including the version directive
         * @throws {Error} If compilation fails, with the driver log as the message.
         */
        function attach(type, source) {
          const s = gl.createShader(type)
          gl.shaderSource(s, source)
          gl.compileShader(s)
          if (!gl.getShaderParameter(s,gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(s))
          gl.attachShader(program,s)
        }
        attach(gl.VERTEX_SHADER, '#version 300 es\nvoid main(){gl_Position=vec4(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.,0.,1.);}')
        attach(gl.FRAGMENT_SHADER,shader)
        gl.linkProgram(program)
        if (!gl.getProgramParameter(program,gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(program))
        gl.useProgram(program)
        const img = new Image()
        img.src = 'data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg)
        await img.decode()
        gl.bindTexture(gl.TEXTURE_2D,gl.createTexture())
        gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,img)
        gl.generateMipmap(gl.TEXTURE_2D)
        gl.uniform1i(gl.getUniformLocation(program,'mode'),mode)
        gl.drawArrays(gl.TRIANGLES,0,3)
        const debug = gl.getExtension('WEBGL_debug_renderer_info')
        return {png:canvas.toDataURL(),gpu:debug && gl.getParameter(debug.UNMASKED_RENDERER_WEBGL)}
      }, {svg,shader,mode})
      console.log(name,result.gpu)
      execFileSync('magick',['png:-','-resize','1024x1024','PNG32:'+name+'.png'],
        {input:Buffer.from(result.png.split(',')[1],'base64')})
    }
    execFileSync('magick',['redline.png','titanium.png','intake.png','-resize','310x310','+append',
      '-background','#222328','-alpha','remove','-bordercolor','#222328','-border','18','preview.png'])
    execFileSync('magick',['intake.png','-define','icon:auto-resize=256,128,64,48,32,24,16','combatant.ico'])
    const icons = '../src/modules/client/src/main/resources/assets/combatant/icons'
    fs.mkdirSync(icons, {recursive:true})
    for (const size of [256,128,48,32,16]) {
      execFileSync('magick',['intake.png','-resize',String(size),'PNG32:'+icons+'/icon_'+size+'x'+size+'.png'])
    }
  } finally { await browser.close() }
}
render()
