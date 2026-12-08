package dev.livin.nammaoorufood.miniapp

import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.graphics.Color
import com.varabyte.kobweb.compose.ui.modifiers.backgroundColor
import com.varabyte.kobweb.compose.ui.modifiers.color
import com.varabyte.kobweb.compose.ui.modifiers.fontFamily
import com.varabyte.kobweb.compose.ui.modifiers.margin
import com.varabyte.kobweb.compose.ui.styleModifier
import com.varabyte.kobweb.silk.init.InitSilk
import com.varabyte.kobweb.silk.init.InitSilkContext
import org.jetbrains.compose.web.css.*

@InitSilk
fun initSilk(ctx: InitSilkContext) {
    ctx.stylesheet.registerStyle("html, body") {
        base {
            Modifier
                .margin(0.px)
                .fontFamily("system-ui", "-apple-system", "sans-serif")
                .backgroundColor(Color.rgb(247, 246, 242))
                .color(Color.rgb(35, 51, 45))
        }
    }
    ctx.stylesheet.registerStyle("*") {
        base {
            Modifier.styleModifier {
                boxSizing("border-box")
            }
        }
    }
}
