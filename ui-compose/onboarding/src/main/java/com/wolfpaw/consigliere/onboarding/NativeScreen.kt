package com.wolfpaw.consigliere.onboarding

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Stable callbacks. The host binds routes and financial state without replacing the screen. */
sealed interface ScreenEvent {
    data class Action(val screenId: String, val actionId: String, val label: String, val target: String) : ScreenEvent
    data class Edit(val screenId: String, val fieldId: String, val value: String) : ScreenEvent
}

/** Review geometry in dp; the same native components can be hosted in the application.
 * This first pass preserves the selected 390 x 844 design artboards, including modal states.
 * Flexible reflow and large-font acceptance are separate checks before production use.
 */
@Composable
fun ConsigliereScreen(
    screenId: String,
    modifier: Modifier = Modifier,
    values: Map<String, String> = emptyMap(),
    onEvent: (ScreenEvent) -> Unit = {},
) {
    val context = LocalContext.current
    val scene = remember(screenId) {
        JSONObject(context.assets.open("screens/$screenId.json").bufferedReader().use { it.readText() })
    }
    val w = scene.getDouble("width").toFloat()
    val h = scene.getDouble("height").toFloat()
    val groups=scene.optJSONArray("scrollGroups")
    val scrollGroups=if(groups==null)emptyList() else (0 until groups.length()).map{groups.getJSONObject(it)}
    val modalGroups=scrollGroups.filter{it.optBoolean("modal")}
    val candidates=modalGroups.ifEmpty{scrollGroups}
    val vertical=candidates.lastOrNull{it.optDouble("maxY")>0}
    val horizontal=candidates.lastOrNull{it.optDouble("maxX")>0}
    var scrollY by remember(screenId){mutableFloatStateOf(0f)}
    var scrollX by remember(screenId){mutableFloatStateOf(0f)}
    val verticalState=rememberScrollableState {delta->val previous=scrollY;scrollY=(scrollY-delta).coerceIn(0f,vertical?.optDouble("maxY")?.toFloat()?:0f);previous-scrollY}
    val horizontalState=rememberScrollableState {delta->val previous=scrollX;scrollX=(scrollX-delta).coerceIn(0f,horizontal?.optDouble("maxX")?.toFloat()?:0f);previous-scrollX}
    fun offset(node:JSONObject):Offset {
        val scopes=node.optJSONArray("scrolls")?:return Offset.Zero
        val names=(0 until scopes.length()).map{scopes.getString(it)}
        return Offset(if(horizontal?.optString("id") in names)scrollX else 0f,if(vertical?.optString("id") in names)scrollY else 0f)
    }
    Layout(
        modifier = modifier.background(Color(0xFF0D1117)).clipToBounds(),
        content = {
            Box(Modifier.requiredSize(w.dp, h.dp).clipToBounds()
                .scrollable(verticalState,Orientation.Vertical,enabled=vertical!=null)
                .scrollable(horizontalState,Orientation.Horizontal,enabled=horizontal!=null)
                .semantics { testTag = "screen:$screenId" }) {
                val nodes = scene.getJSONArray("commands")
                for (i in 0 until nodes.length()) {
                    val node = nodes.getJSONObject(i)
                    when (node.getString("kind")) {
                        "text" -> NativeLabel(node, values["${node.getString("id")}"],offset(node))
                        "input" -> {
                            val field=scene.getJSONArray("inputs").getJSONObject(node.getInt("fieldIndex"))
                            NativeField(screenId,field,values[field.getString("id")],offset(field),onEvent)
                        }
                        else -> NativeDrawing(node,offset(node))
                    }
                }
                val actions = scene.getJSONArray("actions")
                for (i in 0 until actions.length()) {
                    val action = actions.getJSONObject(i)
                    val b = action.getJSONArray("box")
                    val shift=offset(action)
                    Box(Modifier.offset((b.f(0)-shift.x).dp,(b.f(1)-shift.y).dp).size(b.f(2).dp,b.f(3).dp)
                        .semantics { contentDescription = action.getString("label"); testTag = "$screenId:${action.getString("id")}" }
                        .clickable(role = Role.Button) {
                            onEvent(ScreenEvent.Action(screenId, action.getString("id"), action.getString("label"), action.optString("href")))
                        })
                }
            }
        },
    ) { measurables, constraints ->
        val content = measurables.single().measure(Constraints.fixed(w.dp.roundToPx(),h.dp.roundToPx()))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else content.width
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else content.height
        val fit = min(width.toFloat()/content.width, height.toFloat()/content.height)
        layout(width,height) {
            content.placeWithLayer(((width-content.width*fit)/2).toInt(),((height-content.height*fit)/2).toInt()) {
                scaleX=fit;scaleY=fit;transformOrigin=TransformOrigin(0f,0f)
            }
        }
    }
}

@Composable
private fun NativeLabel(node: JSONObject, replacement: String?,shift:Offset) {
    val b=node.getJSONArray("box")
    val text=replacement ?: node.getString("text")
    val size=node.getDouble("size").toFloat()
    val style=TextStyle(color=colour(node.getString("color")),fontSize=size.sp,
        fontWeight=FontWeight(node.optInt("weight",400).coerceIn(100,900)),
        letterSpacing=node.optDouble("spacing",0.0).toFloat().sp,
        lineHeight=b.f(3).sp,platformStyle=PlatformTextStyle(includeFontPadding=false))
    val clip=node.optJSONArray("clip")
    val x=b.f(0)-shift.x;val y=b.f(1)-shift.y
    if(clip!=null && (y+b.f(3)<clip.f(1)||y>clip.f(1)+clip.f(3)))return
    // A real Compose text node. Measure natural Android font width, preserve reference line breaks.
    Layout(modifier=Modifier.offset(x.dp,y.dp).drawWithContent {
        if(clip==null)drawContent() else clipRect(
            left=(clip.f(0)-x)*density,
            top=(clip.f(1)-y)*density,
            right=(clip.f(0)+clip.f(2)-x)*density,
            bottom=(clip.f(1)+clip.f(3)-y)*density,
        ){this@drawWithContent.drawContent()}
    },content={
        BasicText(text,style=style,softWrap=false,maxLines=1)
    }) { ms,_ ->
        val p=ms.single().measure(Constraints())
        val target=b.f(2).dp.roundToPx().coerceAtLeast(1)
        val height=max(p.height,b.f(3).dp.roundToPx())
        layout(target,height) {
            p.placeWithLayer(0,0) { scaleX=target.toFloat()/p.width.coerceAtLeast(1);transformOrigin=TransformOrigin(0f,0f) }
        }
    }
}

@Composable
private fun NativeField(screenId:String, field:JSONObject, external:String?, shift:Offset,onEvent:(ScreenEvent)->Unit) {
    val id=field.getString("id");val b=field.getJSONArray("box")
    var local by remember(screenId,id) { mutableStateOf(field.optString("value")) }
    val value=external ?: local
    BasicTextField(value=value,onValueChange={local=it;onEvent(ScreenEvent.Edit(screenId,id,it))},
        modifier=Modifier.offset((b.f(0)-shift.x).dp,(b.f(1)-shift.y).dp).size(b.f(2).dp,b.f(3).dp)
            .padding(horizontal=2.dp).semantics {contentDescription=field.getString("label");testTag="$screenId:$id"},
        textStyle=TextStyle(color=colour(field.getString("color")),fontSize=field.getDouble("size").toFloat().sp,
            fontWeight=FontWeight(field.optInt("weight",400).coerceIn(100,900)),platformStyle=PlatformTextStyle(includeFontPadding=false)),
        singleLine=true,cursorBrush=SolidColor(Color(0xFF8FA8FF)),
        decorationBox={inner->Box(Modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.CenterStart){
            if(value.isEmpty())BasicText(field.optString("placeholder"),style=TextStyle(color=Color(0xFF687386),fontSize=field.getDouble("size").toFloat().sp))
            inner()
        }})
}

@Composable
private fun NativeDrawing(node: JSONObject,shift:Offset) {
    val path = remember(node) { if(node.optString("kind")=="path")runCatching { PathParser().parsePathString(node.getString("d")).toPath().asAndroidPath() }.getOrNull() else null }
    Canvas(Modifier.fillMaxSize()) {
        val pixelDensity=density
        drawContext.canvas.nativeCanvas.apply {
            save()
            scale(pixelDensity,pixelDensity)
            node.optJSONArray("clip")?.let { c->clipRect(c.f(0),c.f(1),c.f(0)+c.f(2),c.f(1)+c.f(3)) }
            translate(-shift.x,-shift.y)
            node.optJSONArray("matrix")?.let { m ->concat(Matrix().apply {setValues(floatArrayOf(m.f(0),m.f(2),m.f(4),m.f(1),m.f(3),m.f(5),0f,0f,1f))}) }
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {strokeJoin=Paint.Join.ROUND;strokeCap=Paint.Cap.ROUND}
            fun paintShape(draw:(Paint)->Unit){
                val fill=node.optString("fill","#00000000");val stroke=node.optString("stroke","#00000000")
                if(fill!="#00000000") {paint.color=colour(fill).toArgb();paint.alpha=(paint.alpha*node.optDouble("alpha",1.0)*node.optDouble("fillAlpha",1.0)).toInt().coerceIn(0,255);paint.style=Paint.Style.FILL;draw(paint)}
                if(stroke!="#00000000"&&node.optDouble("sw",0.0)>0){
                    paint.color=colour(stroke).toArgb();paint.alpha=(paint.alpha*node.optDouble("alpha",1.0)*node.optDouble("strokeAlpha",1.0)).toInt().coerceIn(0,255);paint.style=Paint.Style.STROKE;paint.strokeWidth=node.getDouble("sw").toFloat()
                    node.optJSONArray("dash")?.let { a->if(a.length()>=2)paint.pathEffect=android.graphics.DashPathEffect(FloatArray(a.length()){a.f(it)},0f) }
                    draw(paint)
                }
            }
            val b=node.optJSONArray("box")
            when(node.getString("kind")) {
                "rect","vrect" -> if(b!=null)paintShape { drawRoundRect(RectF(b.f(0),b.f(1),b.f(0)+b.f(2),b.f(1)+b.f(3)),node.optDouble("radius",0.0).toFloat(),node.optDouble("radius",0.0).toFloat(),it) }
                "ellipse" -> if(b!=null)paintShape { drawOval(RectF(b.f(0)-b.f(2),b.f(1)-b.f(3),b.f(0)+b.f(2),b.f(1)+b.f(3)),it) }
                "path" -> if(path!=null)paintShape {drawPath(path,it)}
                "glow" -> if(b!=null){paint.color=0x171B3B6F;paint.style=Paint.Style.FILL;paint.setShadowLayer(22f,0f,15f,0x55142961);drawRoundRect(RectF(b.f(0),b.f(1),b.f(0)+b.f(2),b.f(1)+b.f(3)),20f,20f,paint)}
                "check" -> if(b!=null){paint.color=if(node.optBoolean("checked"))0xFF2A4FC2.toInt() else 0xFF353D4A.toInt();paint.style=Paint.Style.FILL;drawRoundRect(RectF(b.f(0),b.f(1),b.f(0)+b.f(2),b.f(1)+b.f(3)),4f,4f,paint);if(node.optBoolean("checked")){paint.color=android.graphics.Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=2f;drawLine(b.f(0)+4,b.f(1)+9,b.f(0)+8,b.f(1)+13,paint);drawLine(b.f(0)+8,b.f(1)+13,b.f(0)+15,b.f(1)+5,paint)}}
            }
            restore()
        }
    }
}

private fun JSONArray.f(i:Int)=getDouble(i).toFloat()
private fun colour(value:String):Color=runCatching {Color(android.graphics.Color.parseColor(value))}.getOrDefault(Color.Transparent)
