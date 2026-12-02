package com.nocturne.music.ui.player

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// AGSL signed-distance-field metaball liquid-glass shader with curved bevel & chromatic rim dispersion.
private const val METABALL_GLASS_AGSL = """
uniform float2 c0;
uniform float2 c1;
uniform float2 c2;
uniform float r0;
uniform float r1;
uniform float r2;
uniform float k;
uniform float2 touchPos;
uniform float pressAmt;

float smin(float a, float b, float kVal) {
    if (kVal <= 0.001) return min(a, b);
    float h = clamp(0.5 + 0.5 * (b - a) / kVal, 0.0, 1.0);
    return mix(b, a, h) - kVal * h * (1.0 - h);
}

float scene(float2 p) {
    float d0 = length(p - c0) - r0;
    float d1 = length(p - c1) - r1;
    float d2 = length(p - c2) - r2;
    return smin(smin(d0, d1, k), d2, k);
}

half4 main(float2 fragCoord) {
    float d = scene(fragCoord);
    float mask = smoothstep(1.4, -1.1, d);
    if (mask <= 0.001) return half4(0.0);

    float eps = 1.5;
    float gx = scene(fragCoord + float2(eps, 0.0)) - scene(fragCoord - float2(eps, 0.0));
    float gy = scene(fragCoord + float2(0.0, eps)) - scene(fragCoord - float2(0.0, eps));
    float2 n = normalize(float2(gx, gy) + float2(0.0001));

    // Spherical glass Fresnel rim + curved lens caustic band.
    float topLight = clamp(dot(-n, normalize(float2(0.28, 0.96))), 0.0, 1.0);
    float botLight = clamp(dot(-n, normalize(float2(-0.28, -0.96))), 0.0, 1.0);
    float bevelBand = smoothstep(-9.0, -0.5, d);
    float crispRim = smoothstep(-2.4, -0.3, d);

    // Subtle RGB chromatic dispersion along the curved outer glass bevel.
    float dispSign = clamp(n.x * 0.7 + n.y * 0.7, -1.0, 1.0);
    float chromStrength = bevelBand * (0.14 + 0.14 * pressAmt);
    half3 chromTint = half3(
        1.0 + 0.24 * max(dispSign, 0.0) * chromStrength,
        1.0 + 0.06 * abs(dispSign) * chromStrength,
        1.0 + 0.28 * max(-dispSign, 0.0) * chromStrength
    );

    float distTouch = length(fragCoord - touchPos);
    float touchGlow = exp(-distTouch / max(r1 * 1.4, 24.0)) * 0.12 * pressAmt;
    float innerGrad = smoothstep(-24.0, 0.0, d);

    float bodyAlpha = 0.13 + 0.04 * innerGrad + 0.04 * pressAmt + touchGlow;
    float rimAlpha = bevelBand * (0.06 + 0.14 * topLight + 0.06 * botLight)
                   + crispRim * (0.16 + 0.34 * topLight + 0.14 * botLight);

    float finalAlpha = clamp((bodyAlpha + rimAlpha) * mask, 0.0, 0.74);
    half3 rgb = clamp(chromTint, half3(0.0), half3(1.0)) * half(finalAlpha);
    return half4(rgb, half(finalAlpha));
}
"""

// Real AGSL RenderEffect refractive lens + 7-band chromatic aberration for the sliding pill bar.
private const val PILL_LENS_REFRACTION_AGSL = """
uniform shader content;
uniform float2 lensCenter;
uniform float2 lensHalfSize;
uniform float refractionStrength;
uniform float activeAmt;

float sdCapsule(float2 p, float2 halfSize) {
    float r = min(halfSize.x, halfSize.y);
    float2 q = abs(p) - (halfSize - float2(r));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float circleMap(float x) {
    return 1.0 - sqrt(max(1.0 - x * x, 0.0));
}

half4 main(float2 coord) {
    float2 rel = coord - lensCenter;
    float sd = sdCapsule(rel, lensHalfSize);
    if (sd > 1.5) {
        return content.eval(coord);
    }

    float mask = smoothstep(1.5, -1.0, sd);
    float r = min(lensHalfSize.x, lensHalfSize.y);
    float refractHeight = max(r * 0.88, 12.0);
    float depth = clamp(-sd, 0.0, refractHeight);

    // Finite-difference normal of the capsule lens SDF.
    float eps = 1.2;
    float2 grad = normalize(float2(
        sdCapsule(rel + float2(eps, 0.0), lensHalfSize) - sdCapsule(rel - float2(eps, 0.0), lensHalfSize),
        sdCapsule(rel + float2(0.0, eps), lensHalfSize) - sdCapsule(rel - float2(0.0, eps), lensHalfSize)
    ) + float2(0.0001));

    // Gentle dome magnification in the center + balanced edge refraction (dampened Y to avoid vertical icon stretch).
    float edgeFactor = circleMap(1.0 - depth / refractHeight);
    float refractPx = edgeFactor * refractionStrength * (0.42 + 0.52 * activeAmt);
    float2 balancedGrad = float2(grad.x, grad.y * 0.58);
    float2 domeMag = -float2(rel.x * 0.05, rel.y * 0.03) * (1.0 + activeAmt);
    float2 refractedCoord = coord + domeMag - balancedGrad * refractPx;

    // 7-band spectral chromatic aberration along the refracted glass edge.
    float dispScale = (0.16 + 0.24 * activeAmt) * edgeFactor;
    float2 disp = balancedGrad * (refractPx * dispScale + 2.0 * activeAmt * edgeFactor);

    half4 refracted = half4(0.0);
    half4 cRed    = content.eval(refractedCoord + disp);
    half4 cOrange = content.eval(refractedCoord + disp * 0.667);
    half4 cYellow = content.eval(refractedCoord + disp * 0.333);
    half4 cGreen  = content.eval(refractedCoord);
    half4 cCyan   = content.eval(refractedCoord - disp * 0.333);
    half4 cBlue   = content.eval(refractedCoord - disp * 0.667);
    half4 cPurple = content.eval(refractedCoord - disp);

    refracted.r = cRed.r / 3.5 + cOrange.r / 3.5 + cYellow.r / 3.5 + cPurple.r / 7.0;
    refracted.g = cOrange.g / 7.0 + cYellow.g / 3.5 + cGreen.g / 3.5 + cCyan.g / 3.5;
    refracted.b = cCyan.b / 3.0 + cBlue.b / 3.0 + cPurple.b / 3.0;
    refracted.a = (cRed.a + cOrange.a + cYellow.a + cGreen.a + cCyan.a + cBlue.a + cPurple.a) / 7.0;

    // Specular liquid-glass Fresnel rim highlight.
    float topLight = clamp(dot(-grad, normalize(float2(0.25, 0.97))), 0.0, 1.0);
    float botLight = clamp(dot(-grad, normalize(float2(-0.25, -0.97))), 0.0, 1.0);
    float rim = smoothstep(-2.8, -0.3, sd) * (0.20 + 0.48 * topLight + 0.22 * botLight) * (0.55 + 0.45 * activeAmt);
    float glassTint = (0.12 + 0.08 * activeAmt);

    // Composite glass tint + specular rim over refracted background/icons.
    half4 glassed = refracted;
    glassed.rgb = glassed.rgb + half3(glassTint + rim) * (1.0 - glassed.rgb * 0.35);
    glassed.a = clamp(max(glassed.a, glassTint + rim), 0.0, 1.0);

    half4 base = content.eval(coord);
    return mix(base, glassed, half(mask));
}
"""

@Composable
internal actual fun MetaballTransportGlassLayer(
    prevCenter: Offset,
    playCenter: Offset,
    nextCenter: Offset,
    prevRadius: Float,
    playRadius: Float,
    nextRadius: Float,
    blendRadiusPx: Float,
    touchPos: Offset,
    pressAmount: Float,
    modifier: Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(METABALL_GLASS_AGSL) }
        Canvas(modifier = modifier) {
            shader.setFloatUniform("c0", prevCenter.x, prevCenter.y)
            shader.setFloatUniform("c1", playCenter.x, playCenter.y)
            shader.setFloatUniform("c2", nextCenter.x, nextCenter.y)
            shader.setFloatUniform("r0", prevRadius)
            shader.setFloatUniform("r1", playRadius)
            shader.setFloatUniform("r2", nextRadius)
            shader.setFloatUniform("k", blendRadiusPx)
            shader.setFloatUniform("touchPos", touchPos.x, touchPos.y)
            shader.setFloatUniform("pressAmt", pressAmount)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Canvas(modifier = modifier) {
            val fill = Color.White.copy(alpha = 0.16f + 0.05f * pressAmount)
            val rim = Color.White.copy(alpha = 0.28f)
            val stroke = Stroke(width = 1.dp.toPx())
            listOf(prevCenter to prevRadius, playCenter to playRadius, nextCenter to nextRadius)
                .forEach { (center, radius) ->
                    drawCircle(color = fill, radius = radius, center = center)
                    drawCircle(color = rim, radius = radius, center = center, style = stroke)
                }
        }
    }
}

actual fun Modifier.liquidGlassPillLens(
    lensCenterPx: Offset,
    lensHalfSizePx: Offset,
    refractionStrength: Float,
    activeAmount: Float,
): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        lensHalfSizePx.x <= 1f || lensHalfSizePx.y <= 1f
    ) {
        return@composed this
    }
    val shader = remember { RuntimeShader(PILL_LENS_REFRACTION_AGSL) }
    this.graphicsLayer {
        clip = false
        shader.setFloatUniform("lensCenter", lensCenterPx.x, lensCenterPx.y)
        shader.setFloatUniform("lensHalfSize", lensHalfSizePx.x, lensHalfSizePx.y)
        shader.setFloatUniform("refractionStrength", refractionStrength)
        shader.setFloatUniform("activeAmt", activeAmount)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}
