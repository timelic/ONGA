package com.bugenzhao.mnga.ui.discover

// Vector paths from Oolong caaa39ef: Symbols.kt and res/drawable/ic_comment_new.xml.
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object DiscoverIcons {
    val ExpandMore: ImageVector by lazy { symbol("ExpandMore", false, "M480,598Q472,598 465,595.5Q458,593 452,587L268,403Q257,392 257,375Q257,358 268,347Q279,336 296,336Q313,336 324,347L480,503L636,347Q647,336 664,336Q681,336 692,347Q703,358 703,375Q703,392 692,403L508,587Q502,593 495,595.5Q488,598 480,598Z") }
    val Search: ImageVector by lazy { symbol("Search", false, "M380,640Q271,640 195.5,564.5Q120,489 120,380Q120,271 195.5,195.5Q271,120 380,120Q489,120 564.5,195.5Q640,271 640,380Q640,424 626,463Q612,502 588,532L812,756Q823,767 823,784Q823,801 812,812Q801,823 784,823Q767,823 756,812L532,588Q502,612 463,626Q424,640 380,640ZM380,560Q455,560 507.5,507.5Q560,455 560,380Q560,305 507.5,252.5Q455,200 380,200Q305,200 252.5,252.5Q200,305 200,380Q200,455 252.5,507.5Q305,560 380,560Z") }
    val Comment: ImageVector by lazy {
        ImageVector.Builder("Comment", 24.dp, 24.dp, 16f, 16f).apply {
            listOf(
            "M3.488,13.431L3.488,8.416A4.984,4.984 0,0 1,8.503 3.401h0a4.984,4.984 0,0 1,5.015 5.015h0a4.984,4.984 0,0 1,-5.015 5.015L3.488,13.431m0,1.433L8.503,14.864A6.421,6.421 0,0 0,14.955 8.416h0A6.467,6.467 0,0 0,8.503 1.968h0A6.467,6.467 0,0 0,2.055 8.416v5.015A1.437,1.437 0,0 0,3.488 14.868Z",
            "M9.369,10.565L5.805,10.565A0.635,0.635 0,0 1,5.092 9.944L5.092,9.944a0.635,0.635 0,0 1,0.713 -0.622L9.369,9.322a0.635,0.635 0,0 1,0.713 0.622h0A0.635,0.635 0,0 1,9.369 10.565Z",
            "M11.025,7.51L5.751,7.51A0.606,0.606 0,0 1,5.092 6.889L5.092,6.889A0.606,0.606 0,0 1,5.751 6.267h5.274a0.606,0.606 0,0 1,0.659 0.622h0A0.606,0.606 0,0 1,11.025 7.51Z"
            ).forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()
    }
}

private fun symbol(name: String, autoMirror: Boolean, vararg paths: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 960f, 960f, autoMirror = autoMirror).apply {
        paths.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
    }.build()
