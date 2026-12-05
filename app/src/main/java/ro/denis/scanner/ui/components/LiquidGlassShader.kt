package ro.denis.scanner.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val LIQUID_GLASS_REFRACTION_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float cornerRadius;
uniform float refractionStrength;
uniform float edgeBand;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 coord) {
    float2 halfSize = resolution * 0.5;
    float2 p = coord - halfSize;
    float r = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));
    float d = sdRoundedBox(p, halfSize, r);

    float distIn = max(-d, 0.0);
    float band = max(edgeBand, 1.0);
    float t = clamp(1.0 - distIn / band, 0.0, 1.0);
    float edgeFactor = t * t * (3.0 - 2.0 * t);

    float eps = 1.0;
    float gx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) -
        sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float gy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) -
        sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(gx, gy);
    float gLen = max(length(grad), 0.0001);
    float2 outwardNormal = grad / gLen;

    float2 sampleCoord = coord - outwardNormal * (refractionStrength * edgeFactor);
    sampleCoord = clamp(sampleCoord, float2(0.5), max(resolution - float2(0.5), float2(0.5)));

    half4 refracted = content.eval(sampleCoord);
    float topFresnel = edgeFactor * clamp(-outwardNormal.y * 0.65 + 0.35, 0.0, 1.0);
    refracted.rgb += half3(0.08, 0.10, 0.12) * half(topFresnel) * refracted.a;
    return refracted;
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslRefractionCache {
    private var runtimeShader: RuntimeShader? = null
    private var cachedEffect: RenderEffect? = null
    private var lastWidth = -1f
    private var lastHeight = -1f
    private var lastCornerPx = -1f
    private var lastRefractionPx = -1f
    private var lastEdgeBandPx = -1f

    fun getOrCreate(
        width: Float,
        height: Float,
        cornerPx: Float,
        refractionPx: Float,
        edgeBandPx: Float,
    ): RenderEffect? {
        if (width <= 1f || height <= 1f) return null
        if (
            cachedEffect != null &&
            lastWidth == width &&
            lastHeight == height &&
            lastCornerPx == cornerPx &&
            lastRefractionPx == refractionPx &&
            lastEdgeBandPx == edgeBandPx
        ) {
            return cachedEffect
        }
        return try {
            val shader = runtimeShader
                ?: RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL).also { runtimeShader = it }
            shader.setFloatUniform("resolution", width, height)
            shader.setFloatUniform("cornerRadius", cornerPx.coerceAtMost(minOf(width, height) * 0.5f))
            shader.setFloatUniform("refractionStrength", refractionPx)
            shader.setFloatUniform("edgeBand", edgeBandPx)
            val effect = android.graphics.RenderEffect
                .createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
            lastWidth = width
            lastHeight = height
            lastCornerPx = cornerPx
            lastRefractionPx = refractionPx
            lastEdgeBandPx = edgeBandPx
            cachedEffect = effect
            effect
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * Applies an AGSL [RuntimeShader] edge-refraction effect on API 33+ and acts as a no-op below
 * API 33, where [GlassSurface] relies on Haze blur or a translucent fallback.
 */
@Composable
internal fun Modifier.liquidGlassRefraction(
    cornerRadius: Dp,
    enabled: Boolean,
    refractionStrength: Dp = 5.dp,
    edgeBand: Dp = 18.dp,
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return this
    }
    val cache = remember { AgslRefractionCache() }
    return this.graphicsLayer {
        renderEffect = cache.getOrCreate(
            width = size.width,
            height = size.height,
            cornerPx = cornerRadius.toPx(),
            refractionPx = refractionStrength.toPx(),
            edgeBandPx = edgeBand.toPx(),
        )
        clip = true
    }
}
