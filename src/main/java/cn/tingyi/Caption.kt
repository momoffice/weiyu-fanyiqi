package cn.tingyi

import android.animation.ValueAnimator
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.text.*
import android.view.*
import android.view.WindowManager.LayoutParams as W
import android.widget.*
import kotlin.math.*

/** A single bounded window. Never draws or captures the underlying app. */
class Caption(private val service:ListenService){
    private val c=service.createDisplayContext(service.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).createWindowContext(W.TYPE_APPLICATION_OVERLAY,null)
    private val wm=c.getSystemService(WindowManager::class.java)
    private val root=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
    private val params=W(W.WRAP_CONTENT,W.WRAP_CONTENT,W.TYPE_APPLICATION_OVERLAY,W.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply{
        gravity=Gravity.TOP or Gravity.START
        title=c.getString(R.string.app_name)+"字幕"
    }
    private fun dp(n:Int)=(n*c.resources.displayMetrics.density).roundToInt()
    private var compact=false
    private var panel=false
    private var history=false
    private var removed=false
    private var current:Line?=null
    private var hint="正在载入模型"
    private var page=0
    private var pages=emptyList<Pair<String,String>>()
    private var original:TextView?=null
    private var subtitle:TextView?=null
    private var xRatio=.5f;private var yRatio=.72f
    private var widthRatio=.93f
    private var maxW=0;private var maxH=0
    private val white=Color.WHITE
    private val s get()=Live.style
    private val pass get()=Live.locked&&s.through
    private fun bg(color:Int,r:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat()}
    private fun lp(w:Int,h:Int,weight:Float=0f)=LinearLayout.LayoutParams(w,h,weight)
    init{
        root.visibility=if(Live.inApp)View.GONE else View.VISIBLE
        refresh(true)
        wm.addView(root,params)
        Live.onVisibility={inside->
            if(!removed){
                root.visibility=if(inside)View.GONE else View.VISIBLE
                if(!inside){page=0;refresh(false)}
            }
        }
    }
    private fun label(t:String,size:Int=15)=TextView(c).apply{
        text=t;textSize=size.toFloat();setTextColor(white);includeFontPadding=false
        gravity=Gravity.CENTER;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    }
    private fun uyghur(t:String,size:Int)=label(t,size).apply{
        textLocale=java.util.Locale.forLanguageTag("ug")
        textDirection=View.TEXT_DIRECTION_RTL
        gravity=Gravity.RIGHT
        typeface=Typeface.DEFAULT
        setFallbackLineSpacing(true)
        setLineSpacing(0f,1.12f)
        breakStrategy=Layout.BREAK_STRATEGY_SIMPLE
    }
    private fun control(t:String,desc:String,fn:()->Unit)=label(t,15).apply{
        contentDescription=desc;minWidth=dp(48);minHeight=dp(48);isClickable=true
        setPadding(dp(3),dp(2),dp(3),dp(2))
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x40ffffff),null,bg(white,24))
        setOnClickListener{fn()}
    }
    private fun row()=LinearLayout(c).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun icon(kind:String,fn:()->Unit)=object:View(c){
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=white;strokeCap=Paint.Cap.ROUND}
        init{contentDescription=kind;isClickable=true;setOnClickListener{fn()}}
        override fun onDraw(g:Canvas){
            g.scale(width/48f,height/48f)
            p.color=if(isPressed)0x55ffffff else 0x29ffffff;p.style=Paint.Style.FILL
            if(kind=="暂停翻译"||kind=="继续翻译")g.drawCircle(24f,24f,18f,p)
            p.color=white;p.strokeWidth=2f
            when(kind){
                "最小化"->g.drawLine(16f,24f,32f,24f,p)
                "结束翻译"->{g.drawLine(18f,18f,30f,30f,p);g.drawLine(18f,30f,30f,18f,p)}
                "暂停翻译"->{p.strokeWidth=3.4f;for(x in listOf(20.5f,27.5f))g.drawLine(x,18f,x,30f,p)}
                "继续翻译"->g.drawPath(Path().apply{moveTo(20f,16f);lineTo(32f,24f);lineTo(20f,32f);close()},p)
            }
        }
    }
    private val flip=object:Runnable{
        override fun run(){
            if(removed||Live.paused||compact||history||Live.inApp)return
            if(page+1<pages.size){page++;paintPage();place()}
        }
    }
    private fun paintPage(){
        main.removeCallbacks(flip)
        val v=subtitle?:return
        val (ug,zh)=pages.getOrNull(page)?:return
        fun paint(view:TextView,text:String){
            if(view.text.toString()==text)return
            view.text=text
            if(ValueAnimator.areAnimatorsEnabled()){
                view.animate().cancel();view.alpha=.3f;view.animate().alpha(1f).setDuration(150).start()
            }
        }
        original?.let{paint(it,ug)}
        paint(v,zh)
        if(!Live.paused&&page+1<pages.size)main.postDelayed(flip,maxOf(1150L,zh.length*115L,ug.length*52L))
    }
    private fun paginate(text:String,view:TextView,available:Int,lines:Int):List<String>{
        if(panel||text.isBlank())return listOf(text)
        var rest=text.trim();val out=mutableListOf<String>()
        while(rest.isNotEmpty()){
            val layout=StaticLayout.Builder.obtain(rest,0,rest.length,view.paint,max(available,dp(40)))
                .setTextDirection(if(view.textDirection==View.TEXT_DIRECTION_RTL)TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setIncludePad(false).build()
            var n=if(layout.lineCount<=lines)rest.length else layout.getLineEnd(lines-1)
            if(n<rest.length){
                val cut=rest.take(n).indexOfLast{it in "，。！？；,.;?! "}
                if(cut>n/2)n=cut+1
            }
            n=max(1,n)
            out+=rest.take(n);rest=rest.drop(n).trimStart()
        }
        return out
    }
    private fun movable(v:View){
        var dx=0f;var dy=0f;var px=0;var py=0;var dragged=false
        v.setOnTouchListener{_,e->
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{dx=e.rawX;dy=e.rawY;px=params.x;py=params.y;dragged=false}
                MotionEvent.ACTION_MOVE->if(!Live.locked){
                    val a=e.rawX-dx;val b=e.rawY-dy
                    if(abs(a)+abs(b)>dp(6))dragged=true
                    if(dragged){
                        params.x=(px+a.toInt()).coerceIn(0,max(0,maxW-root.width))
                        params.y=(py+b.toInt()).coerceIn(0,max(0,maxH-root.height))
                        wm.updateViewLayout(root,params)
                    }
                }
                MotionEvent.ACTION_UP->if(dragged){
                    xRatio=params.x.toFloat()/max(1,maxW-root.width);yRatio=params.y.toFloat()/max(1,maxH-root.height)
                    if(s.snap && compact){xRatio=if(xRatio<.5f)0f else 1f;place()}
                }else v.performClick()
            };true
        }
    }
    private fun place(){
        root.measure(View.MeasureSpec.makeMeasureSpec(maxW,View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(maxH,View.MeasureSpec.AT_MOST))
        params.x=((maxW-root.measuredWidth)*xRatio).roundToInt().coerceAtLeast(0)
        params.y=((maxH-root.measuredHeight)*yRatio).roundToInt().coerceAtLeast(0)
        if(root.isAttachedToWindow)wm.updateViewLayout(root,params)
    }
    private fun animateOpen(){
        if(ValueAnimator.areAnimatorsEnabled()){
            root.scaleX=.91f;root.scaleY=.91f;root.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(android.view.animation.OvershootInterpolator(.65f)).start()
        }
    }
    fun refresh(resize:Boolean){
        if(removed)return
        main.removeCallbacks(flip)
        val m=wm.currentWindowMetrics
        val insets=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        maxW=m.bounds.width()-insets.left-insets.right;maxH=m.bounds.height()-insets.top-insets.bottom
        if(resize)page=0
        root.removeAllViews();subtitle=null;original=null
        params.flags=W.FLAG_NOT_FOCUSABLE or (if(pass)W.FLAG_NOT_TOUCHABLE else 0)
        val limit=if(Build.VERSION.SDK_INT>=31)c.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch else .8f
        params.alpha=if(pass)min(.79f,limit) else 1f
        root.background=bg(if(compact)c.getColor(R.color.tianshan_sky) else Color.argb(if(pass)255 else s.opacity*255/100,10,14,21),if(compact)26 else 18)
        root.clipToOutline=compact
        if(compact){
            val v=ImageView(c).apply{
                setImageResource(R.drawable.tianshan);contentDescription="恢复字幕"
                setOnClickListener{restore()}
            }
            movable(v);root.addView(v,lp(dp(52),dp(52)));place();return
        }
        val width=min((maxW*widthRatio).toInt(),dp(620)).coerceAtLeast(min(maxW,dp(250)))
        val wide=panel||history
        val container=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL}
        if(wide){
            val bar=row()
            val head=label(if(history)"返回字幕" else c.getString(R.string.app_name)).apply{
                gravity=Gravity.START or Gravity.CENTER_VERTICAL;setPadding(dp(14),0,0,0)
                isSingleLine=true
                setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                setOnClickListener{if(history)history=false else panel=false;refresh(false)}
            }
            movable(head);bar.addView(head,lp(0,dp(48),1f))
            if(!history){
                val action=if(s.bilingual)"隐藏原文" else "显示原文"
                val mode=control(action,action){Live.save(service,s.copy(bilingual=!s.bilingual))}
                mode.setTextColor(0xffadd4ff.toInt())
                mode.maxWidth=width/2
                bar.addView(mode,lp(-2,-2))
            }
            bar.addView(icon("最小化"){
                compact=true;panel=false;history=false
                if(s.snap)xRatio=if(xRatio<.5f)0f else 1f
                refresh(false);animateOpen()
            },lp(dp(48),dp(48)))
            bar.addView(icon("结束翻译"){service.command("stop")},lp(dp(48),dp(48)))
            container.addView(bar,lp(width,-2))
        }
        if(history){
            val log=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),0,dp(16),dp(12))}
            if(Live.history.isEmpty())log.addView(label("还没有译文",16),lp(-1,dp(48)))
            Live.history.forEachIndexed { i,entry->
                if(i>0)log.addView(View(c).apply{setBackgroundColor(0x33ffffff)},lp(-1,dp(1)))
                if(s.bilingual)log.addView(uyghur(entry.original,18).apply{
                    setPadding(0,dp(10),0,dp(4));setTextColor(0xffdce5ef.toInt())
                },lp(-1,-2))
                log.addView(label(entry.text,16).apply{
                    gravity=Gravity.LEFT;setPadding(0,if(s.bilingual)0 else dp(10),0,dp(4))
                },lp(-1,-2))
                log.addView(label(entry.time,13).apply{
                    gravity=Gravity.LEFT;setTextColor(0xffc3cad4.toInt());setPadding(0,0,0,dp(10))
                },lp(-1,-2))
            }
            container.addView(log,lp(width,-2))
        }else{
            val line=row()
            val button=s.button&&!wide&&!pass
            val avail=width-(if(button)dp(52) else 0)
            val block=LinearLayout(c).apply{
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL
                minimumHeight=dp(52)
                setPadding(dp(15),dp(10),dp(if(button)4 else 15),dp(10))
                setOnClickListener{
                    if(Live.locked)service.command("lock")
                    else{panel=!panel;refresh(false);animateOpen()}
                }
            }
            movable(block)
            val inner=avail-block.paddingLeft-block.paddingRight
            val entry=current
            val ug=entry?.original?.takeIf{s.bilingual}
            val tv=label("",s.font).apply{
                gravity=Gravity.LEFT;setTextColor(ink[s.color]);setLineSpacing(0f,1.12f)
                textDirection=View.TEXT_DIRECTION_LTR
                breakStrategy=Layout.BREAK_STRATEGY_SIMPLE
                maxWidth=inner
            }
            subtitle=tv
            val perLine=if(ug!=null)max(tv.lineHeight*2,(tv.textSize*3).toInt()) else tv.lineHeight
            val count=min(s.lines,max(1,(maxH-dp(42))/max(1,perLine)))
            val ugPages=if(ug!=null){
                val source=uyghur("",s.font).apply{
                    setTextColor(ink[s.color]);setPadding(0,0,0,dp(5))
                    if(!panel)maxLines=count
                }
                original=source
                block.addView(source,lp(-1,-2))
                paginate(ug,source,inner,count)
            }else listOf("")
            if(!panel)tv.maxLines=count
            block.addView(tv,lp(if(ug!=null||wide)-1 else -2,-2))
            val zhPages=paginate(entry?.text?:if(Live.paused)"已暂停" else hint,tv,inner,count)
            // Keep the shorter language visible while the longer one advances.
            pages=List(max(ugPages.size,zhPages.size)){i->
                ugPages[min(i,ugPages.lastIndex)] to zhPages[min(i,zhPages.lastIndex)]
            }
            page=min(page,pages.lastIndex);paintPage()
            line.addView(block,lp(if(wide||ug!=null||pages.size>1)avail else -2,-2))
            if(button)line.addView(icon(if(Live.paused)"继续翻译" else "暂停翻译"){service.command("pause")},lp(dp(48),dp(48)).apply{rightMargin=dp(4)})
            container.addView(line,lp(-2,-2))
            if(panel){
                val footer=row()
                fun option(t:String,d:String=t,block:()->Unit){footer.addView(control(t,d,block),lp(0,-2,1f))}
                option("历史"){history=true;refresh(false)}
                option("字号","切换字号"){Live.save(service,s.copy(font=if(s.font>=26)16 else s.font+2))}
                option("宽度","改变字幕宽度"){widthRatio=if(widthRatio<.7f).93f else widthRatio-.13f;refresh(true)}
                option("锁定"){panel=false;service.command("lock")}
                option(if(Live.paused)"继续" else "暂停"){service.command("pause")}
                container.addView(footer,lp(width,-2))
            }
        }
        if(wide){
            val scroll=ScrollView(c);scroll.addView(container)
            container.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),0)
            root.addView(scroll,lp(width,min(container.measuredHeight,(maxH*.82f).toInt())))
        }else root.addView(container,lp(-2,-2))
        place()
    }
    fun show(entry:Line){current=entry;page=0;if(!compact&&!history&&!Live.inApp)refresh(false)}
    fun status(text:String){
        hint=text
        if(current==null&&!compact&&!history&&!Live.paused&&!Live.inApp)refresh(false)
    }
    fun pauseChange(){if(!Live.paused)hint="等待播放";refresh(false)}
    fun restore(){compact=false;panel=false;history=false;refresh(false);animateOpen()}
    fun remove(){removed=true;Live.onVisibility=null;main.removeCallbacks(flip);if(root.isAttachedToWindow)wm.removeViewImmediate(root)}
}



