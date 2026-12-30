package com.sumizuri.app.playback

import com.sumizuri.app.data.model.player.Sharpness
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

// Sharpens each spot against its four neighbors, more where the picture is soft and less where an edge is already strong, and never past the brightest and darkest of them, so lines get no halo.
private const val SharpCode = """
uniform shader picture;
uniform float amount;
half4 main(float2 at) {
    half3 here = picture.eval(at).rgb;
    half3 up = picture.eval(at + float2(0, -1)).rgb;
    half3 down = picture.eval(at + float2(0, 1)).rgb;
    half3 left = picture.eval(at + float2(-1, 0)).rgb;
    half3 right = picture.eval(at + float2(1, 0)).rgb;
    half3 low = min(here, min(min(up, down), min(left, right)));
    half3 high = max(here, max(max(up, down), max(left, right)));
    half3 room = sqrt(saturate(min(low, 1.0 - high) / max(high, half3(0.004))));
    half3 share = -room * half(amount);
    half3 sharp = ((up + down + left + right) * share + here) / (1.0 + 4.0 * share);
    return half4(clamp(sharp, low, high), 1);
}
"""

private val SharpEffect by lazy { RuntimeEffect.makeForShader(SharpCode) }

// How strongly a spot is set off from its neighbors.
private fun amountOf(sharpness: Sharpness): Float = when (sharpness) {
    Sharpness.Off -> 0f
    Sharpness.Light -> 0.1f
    Sharpness.Medium -> 0.15f
    Sharpness.Strong -> 0.2f
}

// The paint that draws a part of the picture into a place on the screen, scaled smoothly and sharpened.
internal fun sharpPaint(image: Image, source: Rect, target: Rect, sharpness: Sharpness): Paint {
    val wide = target.width / source.width
    val high = target.height / source.height
    val place = Matrix33(
        wide, 0f, target.left - source.left * wide,
        0f, high, target.top - source.top * high,
        0f, 0f, 1f,
    )
    val build = RuntimeShaderBuilder(SharpEffect)
    build.child("picture", image.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, CubicResampler(0f, 0.5f), null))
    build.uniform("amount", amountOf(sharpness))
    return Paint().apply { shader = build.makeShader(place) }
}
