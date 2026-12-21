package dev.hermeskotlin.ui.chat

import dev.hermeskotlin.core.chat.ReplyMedia
import dev.hermeskotlin.core.media.FileText
import dev.hermeskotlin.core.media.GatewayFile
import dev.hermeskotlin.ui.resources.Res
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

/** Formats opened as live visual artifacts in [FileViewer] instead of plain source text. */
internal enum class ArtifactKind { Html, Svg, Mermaid }

internal fun artifactKindFor(extensionOrLanguage: String?): ArtifactKind? = when (extensionOrLanguage?.trim()?.lowercase()) {
    "html", "htm" -> ArtifactKind.Html
    "svg" -> ArtifactKind.Svg
    "mmd", "mermaid" -> ArtifactKind.Mermaid
    else -> null
}

internal fun artifactKind(file: GatewayFile): ArtifactKind? = artifactKindFor(file.extension)

/** Connection Allowlists, including WebRTC blocking, shipped in Chromium WebView 152. */
internal fun supportsWidgetIsolation(version: String?): Boolean =
    version?.substringBefore('.')?.toIntOrNull()?.let { it >= 152 } == true

/** Only an explicit workspace HTML preview may execute; ordinary file links remain files. */
internal fun widgetFile(item: ReplyMedia): GatewayFile? =
    if (item.preview) GatewayFile.fromLink(item.source)?.takeIf { it.extension in setOf("html", "htm") } else null

/** Maximum UTF-8 byte size rendered in-app for visual artifacts (HTML, SVG, Mermaid). */
internal const val MAX_WIDGET_BYTES = 16 * 1024 * 1024

/** UTF-8 byte length of [text] without allocating a temporary `ByteArray`. */
internal fun utf8ByteSize(text: String): Long {
    var bytes = 0L
    var i = 0
    val len = text.length
    while (i < len) {
        val c = text[i].code
        when {
            c < 0x80 -> bytes += 1
            c < 0x800 -> bytes += 2
            c in 0xD800..0xDBFF && i + 1 < len && text[i + 1].code in 0xDC00..0xDFFF -> {
                bytes += 4
                i++
            }
            else -> bytes += 3
        }
        i++
    }
    return bytes
}

internal fun widgetProblem(file: FileText, maxBytes: Int = MAX_WIDGET_BYTES): FileProblem? = when {
    file.binary -> FileProblem.WidgetNotHtml
    file.byteSize > maxBytes || utf8ByteSize(file.text) > maxBytes -> FileProblem.WidgetTooBig(maxBytes.toLong())
    file.truncated -> FileProblem.WidgetUnreadable
    file.text.isBlank() -> FileProblem.WidgetEmpty
    else -> null
}

/** Resolved Herald appearance, using Desktop's public widget token names. */
internal data class WidgetTheme(
    val foreground: String,
    val muted: String,
    val accent: String,
    val border: String,
    val card: String,
    val dark: Boolean,
    val fontSize: Float,
)

/** A CSS `#rrggbbaa` color for [argb]: Herald's lines and muted text are translucent, and lose that as `#rrggbb`. */
internal fun cssColor(argb: Int): String {
    val value = argb.toLong() and 0xffffffff
    return "#" + (((value and 0xffffff) shl 8) or (value ushr 24)).toString(16).padStart(8, '0')
}

/**
 * The wrapper's title while a widget is shown: [WIDGET_REPORT], then `t` and/or `b` for the ends its page has
 * scrolled to (both when it doesn't scroll), `|`, and `x,y,w,h` areas (CSS px, `;` between) that keep every drag:
 * inner scrollers, sliders and `touch-action` controls (a drawing canvas needs one; a chart's lets the transcript
 * scroll). Kept current as the page changes, so it's already
 * there when a finger comes down: a report sent from the touch itself arrives after the drag is decided.
 */
internal const val WIDGET_REPORT = "widget:"

/** No native bridge: the wrapper only turns a well-formed report from its own frame into its title. */
private const val REPORT_SCRIPT = "<script>(function(){var last=null,queued=false,dirty=true,scanned=0,timer=0,picks=[]," +
    // Per document: a reloaded widget's first report differs from the last one's, so the title changes.
    "id=Math.random().toString(36).slice(2,8);" +
    "function over(n){return n.scrollHeight-n.clientHeight>1}" +
    "function oy(n){return getComputedStyle(n).overflowY}" +
    // The page scroller: the viewport (unless hidden, also through body's overflow), else a scrolling body.
    "function main(){var d=document.documentElement,s=document.scrollingElement||d,b=document.body;" +
    "if(over(s)&&oy(d)!=='hidden'&&!(b&&oy(d)==='visible'&&oy(b)==='hidden'))return s;" +
    "return b&&over(b)&&/auto|scroll/.test(oy(b))?b:null}" +
    "function keeps(n){if(n.tagName==='INPUT'&&n.type==='range')return true;var s=getComputedStyle(n),t=s.touchAction;" +
    "return t!=='auto'&&t!=='manipulation'&&t.indexOf('pan-y')<0||/auto|scroll/.test(s.overflowY)&&over(n)}" +
    "function scan(){picks=[];var m=main(),all=document.querySelectorAll('body *');" +
    "for(var i=0;i<all.length&&picks.length<20;i++)if(all[i]!==m&&keeps(all[i]))picks.push(all[i])}" +
    "function report(){var m=main(),r=[];for(var i=0;i<picks.length;i++){var b=picks[i].getBoundingClientRect();" +
    "if(b.width>0&&b.height>0&&b.bottom>0&&b.top<innerHeight&&b.right>0&&b.left<innerWidth)" +
    "r.push([b.left,b.top,b.width,b.height].map(Math.round).join(','))}" +
    "while(r.join(';').length>500)r.pop();" +
    "var v=(m?(m.scrollTop<=0?'t':'')+(m.scrollTop+m.clientHeight>=m.scrollHeight-1?'b':''):'tb')+'|'+r.join(';')+'|'+id;" +
    "if(v!==last){last=v;parent.postMessage({heraldReport:v},'*')}}" +
    // Scrolling only moves the areas; a full scan (styles of every element) runs at most every 250 ms.
    "function run(){queued=false;if(dirty){var wait=scanned+250-Date.now();" +
    "if(wait<=0){dirty=false;scanned=Date.now();scan()}else if(!timer)timer=setTimeout(function(){timer=0;soon()},wait)}report()}" +
    "function soon(){if(!queued){queued=true;requestAnimationFrame(run)}}" +
    "function changed(){dirty=true;soon()}" +
    "addEventListener('scroll',soon,{capture:true,passive:true});addEventListener('resize',changed);addEventListener('load',changed);" +
    "new MutationObserver(changed).observe(document.documentElement," +
    "{subtree:true,childList:true,attributes:true,attributeFilter:['style','class','hidden']});" +
    "if(window.ResizeObserver){var ro=new ResizeObserver(changed);ro.observe(document.documentElement);" +
    "addEventListener('DOMContentLoaded',function(){if(document.body)ro.observe(document.body)})}})()</script>"

/** An area of a widget that keeps drags, in CSS px from the widget's top left. */
internal data class WidgetArea(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun contains(px: Float, py: Float): Boolean = px >= x && px < x + width && py >= y && py < y + height
}

/** What a widget last reported; before its first report, the transcript takes vertical drags. */
internal data class WidgetReport(val atTop: Boolean = true, val atBottom: Boolean = true, val keeps: List<WidgetArea> = emptyList())

/** The report in a wrapper [title], or null when it isn't one; malformed areas are left out. */
internal fun widgetReport(title: String?): WidgetReport? {
    val value = title?.takeIf { it.startsWith(WIDGET_REPORT) }?.removePrefix(WIDGET_REPORT) ?: return null
    val ends = value.substringBefore('|')
    // Then `|` and the document's token, only there to change the title.
    val keeps = value.substringAfter('|', "").substringBefore('|').split(';').mapNotNull { area ->
        area.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 4 }?.let { WidgetArea(it[0], it[1], it[2], it[3]) }
    }
    return WidgetReport('t' in ends, 'b' in ends, keeps)
}

/** Optional CSS-pixel content height carried on a Mermaid document's title (`widget:tb||id|h=<px>`). */
internal fun mermaidReportedHeight(title: String?): Int? {
    val value = title?.takeIf { it.startsWith(WIDGET_REPORT) }?.removePrefix(WIDGET_REPORT) ?: return null
    val heightPart = value.split('|').getOrNull(3)?.takeIf { it.startsWith("h=") }?.removePrefix("h=") ?: return null
    return heightPart.toIntOrNull()?.takeIf { it in 40..4000 }
}

/** A touch at ([x], [y]) on an area that keeps drags, whichever way it then moves: held from the start, so a flick can't escape. */
internal fun widgetKeepsTouch(report: WidgetReport, x: Float, y: Float): Boolean = report.keeps.any { it.contains(x, y) }

/**
 * Whether a drag that came down at ([x], [y]) (CSS px) and has moved by ([dx], [dy]) stays in the widget instead of
 * scrolling the transcript: on an area that keeps drags, sideways (a slider), or with more page to scroll that way.
 * Decided once per drag; the transcript can't take a drag over later.
 */
internal fun widgetKeepsDrag(report: WidgetReport, x: Float, y: Float, dx: Float, dy: Float): Boolean = when {
    widgetKeepsTouch(report, x, y) -> true
    abs(dx) > abs(dy) -> true
    // A finger moving down scrolls the page up, towards its top.
    dy > 0 -> !report.atTop
    else -> !report.atBottom
}

/** Single-pass HTML attribute escaping for `srcdoc`, avoiding repeated multi-MB string copies. */
private fun escapeHtmlAttribute(text: String): String {
    val out = StringBuilder(text.length + (text.length ushr 4))
    for (i in text.indices) {
        when (val c = text[i]) {
            '&' -> out.append("&amp;")
            '"' -> out.append("&quot;")
            '<' -> out.append("&lt;")
            '>' -> out.append("&gt;")
            else -> out.append(c)
        }
    }
    return out.toString()
}

/** A separate, opaque-origin document: HTML cannot escape srcdoc into the app-owned wrapper. */
internal fun widgetDocument(html: String, theme: WidgetTheme, font: String): String {
    val prelude = "<meta charset=\"utf-8\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"frame-src 'none'\">" +
        "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" + REPORT_SCRIPT +
        "<style>@font-face{font-family:Herald;src:url(data:font/ttf;base64,$font)}" +
        ":root{color-scheme:${if (theme.dark) "dark" else "light"};--foreground:${theme.foreground};" +
        "--muted-foreground:${theme.muted};--accent:${theme.accent};--border:${theme.border};--card:${theme.card}}" +
        "html,body{margin:0;padding:0;background:transparent;color:var(--foreground);" +
        "font-family:Herald,sans-serif;font-size:${theme.fontSize}px}</style>"
    val content = escapeHtmlAttribute("<!doctype html>" + prelude + html)
    return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " +
        "script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; " +
        "frame-src 'self'; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'\">" +
        "<style>html,body{margin:0;height:100%;background:transparent}iframe{width:100%;height:100%;border:0}</style>" +
        "<script>addEventListener('message',function(e){var f=document.querySelector('iframe'),v=e.data&&e.data.heraldReport;" +
        "if(f&&e.source===f.contentWindow&&typeof v==='string'&&/^t?b?\\|[0-9,;-]{0,500}\\|[0-9a-z]{1,8}$/.test(v))document.title='$WIDGET_REPORT'+v})</script>" +
        "</head><body><iframe title=\"HTML widget\" sandbox=\"allow-scripts\" srcdoc=\"$content\"></iframe></body></html>"
}

/** Light paper container for arbitrary SVGs so dark-ink vector diagrams stay legible on dark themes. */
internal fun svgWidgetHtml(svg: String): String =
    "<style>html,body{height:100%}body{margin:0;padding:12px;box-sizing:border-box;display:flex;align-items:center;justify-content:center;overflow:auto}" +
        ".svg-sheet{background:#ffffff;border-radius:10px;padding:14px;box-sizing:border-box;max-width:100%;max-height:100%;overflow:auto;transform-origin:center top}" +
        ".svg-sheet svg{max-width:100%;height:auto;display:block}</style>" +
        "<div class=\"svg-sheet\">$svg</div>"

/** Escapes [text] as a JavaScript string literal safe to embed inside an HTML `<script>` element. */
internal fun safeJsString(text: String): String =
    Json.encodeToString(text).replace("</", "<\\/").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

private val mermaidJsMutex = Mutex()
private var cachedMermaidJs: String? = null

internal suspend fun loadMermaidJs(): String = cachedMermaidJs ?: mermaidJsMutex.withLock {
    cachedMermaidJs ?: withContext(Dispatchers.Default) {
        Res.readBytes("files/mermaid.min.js").decodeToString()
    }.also { cachedMermaidJs = it }
}

/**
 * Complete offline document that renders a Mermaid [diagram] under the same network-blocked CSP as [widgetDocument].
 * App-owned template: untrusted [diagram] is passed strictly as a JSON string into `mermaid.render` (`securityLevel: 'strict'`).
 *
 * Normalizes SVG dimensions from `viewBox` (avoiding Chromium's 300px flex collapse on `width="100%"` SVGs),
 * scales by explicit CSS pixels for clean 4-way scrolling without clipping, supports pinch & wheel zoom, and
 * reports scroll bounds plus rendered CSS height (`widget:...|h=<px>`) via `document.title` when [inline] is true.
 */
internal fun mermaidDocument(diagram: String, theme: WidgetTheme, mermaidJs: String, inline: Boolean = false): String {
    val mermaidTheme = if (theme.dark) "dark" else "default"
    val jsDiagram = safeJsString(diagram)
    val inlineFlag = if (inline) "true" else "false"
    return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'\">" +
        "<style>:root{color-scheme:${if (theme.dark) "dark" else "light"};--foreground:${theme.foreground};--muted-foreground:${theme.muted};--accent:${theme.accent};--border:${theme.border};--card:${theme.card}}" +
        "html,body{margin:0;padding:0;width:100%;height:100%;background:transparent;color:var(--foreground);font-family:system-ui,-apple-system,sans-serif;font-size:${theme.fontSize}px;overflow:hidden}" +
        "#wrap{box-sizing:border-box;width:100%;height:100%;padding:14px 14px 48px 14px;overflow:auto;-webkit-overflow-scrolling:touch;text-align:center}" +
        "#stage{display:inline-block;vertical-align:top;text-align:left}" +
        "#stage svg{display:block;max-width:none}" +
        "#zoom{position:fixed;right:10px;bottom:10px;display:flex;align-items:center;gap:2px;background:var(--card);border:1px solid var(--border);border-radius:999px;padding:2px 5px;box-shadow:0 2px 8px rgba(0,0,0,0.12);z-index:10}" +
        "#zoom button{background:transparent;border:0;color:var(--foreground);font:inherit;font-size:12px;line-height:1;padding:5px 8px;border-radius:999px;cursor:pointer;white-space:nowrap}" +
        "#zoom button:active{opacity:0.6}" +
        "#err{color:#ef4444;background:var(--card);border:1px solid var(--border);border-radius:8px;padding:12px;white-space:pre-wrap;font-family:monospace;font-size:12px;max-width:100%;overflow:auto;text-align:left}</style>" +
        "</head><body><div id=\"wrap\"><div id=\"stage\"></div></div>" +
        "<div id=\"zoom\" hidden><button id=\"z-out\" type=\"button\">-</button><button id=\"z-fit\" type=\"button\">Fit</button><button id=\"z-pct\" type=\"button\">100%</button><button id=\"z-in\" type=\"button\">+</button></div>" +
        "<script>$mermaidJs</script>" +
        "<script>(async function(){var wrap=document.getElementById('wrap'),st=document.getElementById('stage'),zb=document.getElementById('zoom'),pct=document.getElementById('z-pct'),src=$jsDiagram,isInline=$inlineFlag,natW=0,natH=0,scale=1,manual=false,rid=0;" +
        "function clamp(v,lo,hi){return Math.max(lo,Math.min(hi,v))}" +
        "function calcFit(){var aw=Math.max(200,wrap.clientWidth-28),ah=Math.max(140,wrap.clientHeight-62);if(!(natW>0&&natH>0))return 1;var sw=aw/natW;return isInline?Math.min(1.15,sw):Math.min(1.25,sw,ah/natH)}" +
        "function calcInitial(){var fit=calcFit();if(!isInline)return clamp(fit,0.25,1.25);var minRead=wrap.clientWidth<460?0.58:0.64;return clamp(Math.max(fit,Math.min(1,minRead)),0.25,1.15)}" +
        "function report(sendH){var ends=(wrap.scrollTop<=1?'t':'')+(wrap.scrollTop+wrap.clientHeight>=wrap.scrollHeight-2?'b':'');var h=(isInline&&sendH&&natH>0)?('|h='+Math.ceil(natH*scale+64)):'';document.title='${WIDGET_REPORT}'+ends+'||m'+(++rid)+h}" +
        "function apply(next,sendH){var s=st.querySelector('svg');if(!s||!(natW>0&&natH>0))return;var minS=Math.min(0.25,calcFit());scale=clamp(Math.round(next*100)/100,minS,3);var w=Math.max(1,Math.round(natW*scale)),h=Math.max(1,Math.round(natH*scale));s.style.width=w+'px';s.style.height=h+'px';pct.textContent=Math.round(scale*100)+'%';requestAnimationFrame(function(){report(sendH)})}" +
        "document.getElementById('z-out').onclick=function(){manual=true;apply(scale-0.2,true)};" +
        "document.getElementById('z-in').onclick=function(){manual=true;apply(scale+0.2,true)};" +
        "document.getElementById('z-fit').onclick=function(){manual=false;apply(calcFit(),true)};" +
        "pct.onclick=function(){manual=true;apply(Math.abs(scale-1)<0.05?calcFit():1,true)};" +
        "wrap.addEventListener('scroll',function(){report(false)},{passive:true});" +
        "wrap.addEventListener('wheel',function(e){if(e.ctrlKey||e.metaKey){e.preventDefault();manual=true;apply(scale*(e.deltaY<0?1.15:0.87),true)}},{passive:false});" +
        "var pDist=0,pScale=1;" +
        "wrap.addEventListener('touchstart',function(e){if(e.touches.length===2){pDist=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY);pScale=scale}},{passive:true});" +
        "wrap.addEventListener('touchmove',function(e){if(e.touches.length===2&&pDist>10){e.preventDefault();var d=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY);manual=true;apply(pScale*(d/pDist),false)}},{passive:false});" +
        "wrap.addEventListener('touchend',function(){if(pDist>0){pDist=0;report(true)}},{passive:true});" +
        "if(window.ResizeObserver){var lastW=0;new ResizeObserver(function(){var w=wrap.clientWidth;if(w>0&&Math.abs(w-lastW)>4){lastW=w;if(!manual&&natW>0)apply(calcInitial(),true)}}).observe(wrap)}" +
        "try{var noMax={useMaxWidth:false};mermaid.initialize({startOnLoad:false,suppressErrorRendering:true,securityLevel:'strict',theme:'$mermaidTheme',fontFamily:'system-ui,-apple-system,sans-serif',flowchart:noMax,sequence:noMax,gantt:noMax,journey:noMax,class:noMax,state:noMax,er:noMax,mindmap:noMax,timeline:noMax});" +
        "var out=await mermaid.render('mmd-diagram',src);st.innerHTML=out.svg;var s=st.querySelector('svg');" +
        "if(s){var vb=s.viewBox&&s.viewBox.baseVal;if(vb&&vb.width>0&&vb.height>0){natW=vb.width;natH=vb.height}else{var bb=s.getBBox?s.getBBox():null;if(bb&&bb.width>0&&bb.height>0){natW=bb.width+Math.max(0,bb.x)*2;natH=bb.height+Math.max(0,bb.y)*2;s.setAttribute('viewBox','0 0 '+Math.ceil(natW)+' '+Math.ceil(natH))}else{var rc=s.getBoundingClientRect();natW=rc.width||600;natH=rc.height||300}}" +
        "s.removeAttribute('width');s.removeAttribute('height');s.style.maxWidth='none';s.style.minWidth='0';s.setAttribute('preserveAspectRatio','xMidYMid meet');}" +
        "zb.hidden=false;apply(calcInitial(),true);}catch(e){var pre=document.createElement('pre');pre.id='err';pre.textContent=(e&&e.message?e.message:String(e));st.replaceChildren(pre);report(false);}" +
        "})();</script></body></html>"
}
