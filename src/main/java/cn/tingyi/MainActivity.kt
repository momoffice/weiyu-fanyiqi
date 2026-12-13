package cn.tingyi

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import kotlin.math.*

private val Light=lightColorScheme(primary=Color(0xff005ac7),onPrimary=Color.White,background=Color(0xfff6f7fa),
    surface=Color.White,onSurface=Color(0xff15181e),onSurfaceVariant=Color(0xff575f70),secondary=Color(0xff006953))
private val Night=darkColorScheme(primary=Color(0xff91bdff),onPrimary=Color(0xff15181e),background=Color(0xff121419),
    surface=Color(0xff20232a),onSurface=Color(0xfff5f6fa),onSurfaceVariant=Color(0xffb4bccc),secondary=Color(0xff70e1be))
private val colors @Composable get()=MaterialTheme.colorScheme
private const val RECORD=Manifest.permission.RECORD_AUDIO
private const val HOME="home"

class MainActivity: ComponentActivity(){
    private val appName get()=getString(R.string.app_name)
    private val aboutTitle get()="关于$appName"
    private var screen by mutableStateOf(HOME)
    private var revision by mutableIntStateOf(0)
    private var pending=false
    
    private val cast=registerForActivityResult(StartActivityForResult()){r->
        if(r.resultCode==RESULT_OK && r.data!=null){
            screen=HOME;Live.error=""
            startForegroundService(Intent(this,ListenService::class.java).setAction("start").putExtra("data",r.data))
        }else Live.error="未授权采集。点「开启实时翻译」可以重试。"
    }
    private val overlay=registerForActivityResult(StartActivityForResult()){
        revision++
        if(pending && Settings.canDrawOverlays(this@MainActivity)) begin()
        else if(pending)Live.error="需要允许「$appName」显示在其他应用上层。"
        pending=false
    }
    private val permissions=registerForActivityResult(RequestMultiplePermissions()){
        revision++
        if(pending && allowed(RECORD)) project()
        else if(pending)Live.error="请在权限管理中允许录音，才能读取内部播放的声音。"
        pending=false
    }
    private fun allowed(p:String)=checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED
    private fun appSettings(){startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}
    private fun floatSettings(){
        try{overlay.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))}
        catch(e:Exception){appSettings()}
    }
    private fun begin(){
        if(!Live.ready){screen="离线模型";return}
        if(!Settings.canDrawOverlays(this@MainActivity)){pending=true;floatSettings();return}
        val needs=mutableListOf<String>()
        if(!allowed(RECORD))needs+=RECORD
        if(Build.VERSION.SDK_INT>=33 && !allowed(Manifest.permission.POST_NOTIFICATIONS))needs+=Manifest.permission.POST_NOTIFICATIONS
        if(needs.isNotEmpty()){pending=true;permissions.launch(needs.toTypedArray())}else project()
    }
    private fun project(){
        if(!Live.active) cast.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
    override fun onStart(){super.onStart();Live.inside(true)}
    override fun onStop(){Live.inside(false);super.onStop()}
    override fun onResume(){super.onResume();revision++
        if(Live.active&&Live.locked&&!noticeOK())command("restore")
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putString("screen",screen);outState.putBoolean("pending",pending);super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState:Bundle?){
        val state=savedInstanceState
        super.onCreate(state);enableEdgeToEdge()
        screen=state?.getString("screen")?:HOME;pending=state?.getBoolean("pending")?:false
        Live.init(this)
        setContent{
            MaterialTheme(colorScheme=if(isSystemInDarkTheme())Night else Light){
                BackHandler(screen!=HOME){back()}
                Surface(Modifier.fillMaxSize(),color=colors.background,contentColor=colors.onSurface){
                    AnimatedContent(screen,transitionSpec={fadeIn(tween(180)) togetherWith fadeOut(tween(100))},label="页面"){page->
                        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                            .padding(horizontal=20.dp).padding(top=12.dp,bottom=32.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Column(Modifier.widthIn(max=580.dp).fillMaxWidth()){
                                if(page==HOME)home()else{
                                    IconButton(onClick={back()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回",tint=colors.primary)}
                                    title(page);gap(16)
                                    when(page){
                                        "设置"->settings()
                                        "最近翻译"->history(30)
                                        "离线模型"->models()
                                        "权限管理"->access(revision)
                                        "运行诊断"->diagnostics()
                                        aboutTitle->about()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    private fun back(){screen=if(screen in listOf("设置","最近翻译") || (screen=="运行诊断" && Live.active))HOME else "设置"}
    @Composable private fun home(){
        Row(verticalAlignment=Alignment.CenterVertically){
            val compact=resources.configuration.screenWidthDp<340 || LocalDensity.current.fontScale>1.3f
            BrandIcon(if(compact)44 else 56)
            Spacer(Modifier.width(if(compact)10.dp else 14.dp))
            Column(Modifier.weight(1f)){
                Text(appName,fontSize=if(compact)24.sp else 30.sp,fontWeight=FontWeight.Bold,lineHeight=38.sp)
                small("离线实时翻译")
            }
            IconButton(onClick={screen="设置"}){Icon(Icons.Default.Settings,"设置")}
        }
        gap(22)
        group{
            Column(Modifier.fillMaxWidth().padding(20.dp,24.dp),horizontalAlignment=Alignment.CenterHorizontally){
                if(LocalDensity.current.fontScale>1.35f || resources.configuration.screenWidthDp<330){
                    Text("维吾尔语",fontSize=16.sp,fontWeight=FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.padding(vertical=4.dp).size(20.dp).graphicsLayer{rotationZ=90f},tint=colors.primary)
                    Text("简体中文",fontSize=16.sp,fontWeight=FontWeight.Medium)
                }else Row(verticalAlignment=Alignment.CenterVertically){
                    Text("维吾尔语",Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Medium,textAlign=TextAlign.End)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.padding(horizontal=16.dp).size(20.dp),tint=colors.primary)
                    Text("简体中文",Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Medium)
                }
                gap(13);Wave();gap(12)
                val state=when{
                    Live.importing>=0->"正在准备模型  ${Live.importing}%"
                    !Live.ready->"模型准备未完成"
                    Live.paused->"已暂停"
                    Live.active->Live.status
                    else->"准备就绪"
                }
                Text(state,textAlign=TextAlign.Center,fontSize=21.sp,fontWeight=FontWeight.SemiBold)
                gap(5)
                small(when{
                    Live.importing>=0->"正在校验模型，请保持应用打开"
                    !Live.ready->"请确认剩余空间充足后重试"
                    Live.paused->"上一句字幕已保留"
                    Live.active->if(Live.style.bilingual)"切换到播放器，悬浮窗会显示维汉双语字幕" else "切换到播放器，悬浮窗会显示中文字幕"
                    else->"开启后，在其他应用播放维吾尔语音频"
                },true)
            }
        }
        gap(18)
        val label=when{
            Live.importing>=0->"正在准备模型"
            !Live.ready->"重新准备模型"
            Live.active->"结束翻译"
            else->"开启实时翻译"
        }
        primary(label,Live.importing<0){if(Live.active)command("stop")else if(!Live.ready)Live.load(applicationContext)else begin()}
        if(Live.active){
            val big=LocalDensity.current.fontScale>1.3f || resources.configuration.screenWidthDp<340
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                TextButton(onClick={command("pause")}){Text(if(Live.paused){if(big)"继续" else "继续翻译"}else if(big)"暂停" else "暂停翻译")}
                TextButton(onClick={command("restore");moveTaskToBack(true)}){Text(if(big)"恢复" else "恢复悬浮窗")}
                TextButton(onClick={screen="运行诊断"}){Text("诊断")}
            }
        }else if(Live.ready && (!Settings.canDrawOverlays(this@MainActivity)||!allowed(RECORD))){
            revision
            TextButton(onClick={screen="权限管理"}){Text("授权说明 · 只采集设备播放声")}
        }
        message();gap(16)
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("最近翻译",Modifier.weight(1f),fontSize=19.sp,fontWeight=FontWeight.SemiBold)
            TextButton(onClick={screen="最近翻译"}){Text("全部  ›",fontSize=15.sp)}
        }
        gap(3);history(2);gap(25)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
            Icon(Icons.Default.Lock,null,Modifier.size(14.dp),tint=colors.onSurfaceVariant)
            Spacer(Modifier.width(6.dp));small("所有翻译均在本机完成")
        }
    }
    @Composable private fun message(){
        if(Live.error.isNotEmpty())Text(Live.error,Modifier.padding(top=12.dp),color=colors.error,fontSize=15.sp)
    }
    @Composable private fun history(count:Int){
        group{
            if(Live.history.isEmpty())Column(Modifier.padding(20.dp)){
                Text("还没有译文",fontWeight=FontWeight.Medium);gap(6)
                small(if(Live.style.bilingual)"播放听力后，这里会显示维吾尔语原文和中文译文。" else "播放听力后，译文会按时间显示在这里。")
            }
            Live.history.take(count).forEachIndexed{i,l->
                if(i>0)rule()
                Column(Modifier.fillMaxWidth().padding(18.dp,14.dp)){
                    if(Live.style.bilingual){originalText(l.original,18,colors.onSurfaceVariant);gap(4)}
                    Text(l.text,fontSize=16.sp,lineHeight=24.sp);gap(4);small(l.time)
                }
            }
        }
        if(count>2){gap(16);small("仅保留本次最近 30 条记录，结束翻译后自动清空。")}
    }
    
    @Composable private fun models(){
        group{
            item("语音识别","Uyghur ASR");rule();item("文字翻译","NLLB · 中文精简词表")
            rule();item("状态",if(Live.ready)"已校验" else "待准备")
        }
        gap(18);small("模型已内置，首次启动时自动准备。仅在模型异常时需要重新初始化。")
        gap(20);primary(if(Live.importing>=0)"正在准备模型 ${Live.importing}%" else if(Live.ready)"重新初始化" else "重试",!Live.active&&Live.importing<0){Live.load(applicationContext)}
        message()
        if(Live.active) small("请先结束翻译，再重新初始化模型。")
    }
    @Composable private fun settings(){
        val s=Live.style
        fun set(v:Style)=Live.save(this,v)
        var edit by remember{mutableStateOf("")}
        section("字幕")
        group{
            toggle("显示维吾尔语原文",s.bilingual){set(s.copy(bilingual=it))};rule()
            item("字体大小","${s.font} sp",{edit="字体大小"});rule()
            item("字幕颜色",names[s.color],{edit="字幕颜色"});rule()
            item("背景不透明度","${s.opacity}%",{edit="背景不透明度"});rule()
            item("最大显示行数",if(s.bilingual)"每种语言 ${s.lines} 行" else "${s.lines} 行",{edit="最大显示行数"})
        }
        section("悬浮窗")
        group{
            toggle("常驻暂停按钮",s.button){set(s.copy(button=it))};rule()
            toggle("边缘吸附",s.snap){set(s.copy(snap=it))};rule()
            toggle("锁定后触摸穿透",s.through){set(s.copy(through=it))}
        }
        section("系统")
        group{listOf("离线模型","权限管理","运行诊断",aboutTitle).forEachIndexed{i,n->
            if(i>0)rule();item(n,"",{screen=n})
        }}
        if(edit.isNotEmpty()){
            androidx.compose.ui.window.Dialog(onDismissRequest={edit=""}){
                group{Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)){
                    Text(edit,fontWeight=FontWeight.Bold,fontSize=20.sp);gap(16)
                    Column(Modifier.fillMaxWidth().background(Color(0xff0a0e15).copy(alpha=s.opacity/100f),RoundedCornerShape(18.dp)).padding(14.dp)){
                        if(s.bilingual){
                            originalText("بۈگۈن ھاۋا ياخشى.",s.font,Color(ink[s.color]).copy(alpha=.9f),s.lines)
                            gap(4)
                        }
                        Text("今天天气好。",color=Color(ink[s.color]),fontSize=s.font.sp,lineHeight=(s.font*1.45f).sp,maxLines=s.lines)
                    }
                    gap(16)
                    when(edit){
                        "字体大小"->adjust(s.font,14,30," sp"){set(s.copy(font=it))}
                        "字幕颜色"->names.forEachIndexed{i,v->item(v,if(i==s.color)"已选" else "",{set(s.copy(color=i))})}
                        "最大显示行数"->adjust(s.lines,1,4,if(s.bilingual)" 行（每种语言）" else " 行"){set(s.copy(lines=it))}
                        else->adjust(s.opacity,60,100,"%"){set(s.copy(opacity=it))}
                    }
                    primary("完成"){edit=""}
                }}
            }
        }
    }
    @Composable private fun access(r:Int){
        group{
            item("悬浮窗",if(Settings.canDrawOverlays(this@MainActivity))"已允许" else "去授权",{floatSettings()});rule()
            item("录音权限",if(allowed(RECORD))"已允许" else "去授权",{appSettings()});rule()
            item("后台通知",if(noticeOK())"已开启" else "去开启",{startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))})
        }
        gap(18);small("系统将内部音频采集归类为录音。${appName}只读取允许采集的设备播放声，不使用麦克风，不保存录音。每次开启需确认系统共享提示，应用不读取画面。")
        gap(12);small("允许通知后，可从通知栏恢复锁定或最小化的字幕。")
    }
    @Composable private fun diagnostics(){
        group{
            item("采集状态",if(Live.active)Live.status else "未运行");rule()
            item("峰值电平",if(Live.peak<=0)"暂无信号" else "${(20*log10(Live.peak)).roundToInt()} dBFS");rule()
            item("语音片段"," ${Live.clips}");rule()
            item("最近处理耗时","${Live.elapsed} ms");rule()
            item("跳过的片段","${Live.dropped}")
        }
        message();gap(18);small("有播放声但无电平时，请用另一款播放器交叉测试。应用可能禁止内录。片段跳过表示处理速度跟不上播放，${appName}会优先显示最新内容。")
    }
    @Composable private fun about(){
        group{Column(Modifier.padding(20.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                BrandIcon(56);Spacer(Modifier.width(14.dp))
                Column{
                    Text(appName,fontSize=20.sp,fontWeight=FontWeight.Bold)
                    small("版本 0.4 · 完整离线版")
                }
            }
            gap(16)
            small("维吾尔语 → 简体中文\n个人离线测试版，机器翻译可能有误。\n\n识别  bilbil0903/uyghur-asr\n人声检测  Silero VAD\n翻译  Meta NLLB-200 distilled 600M\n量化  Xenova，已精简输出词表\n许可  CC BY-NC 4.0，仅限非商业用途\n推理  ONNX Runtime")
        }}
    }
}
@Composable private fun BrandIcon(size:Int){
    Image(painterResource(R.drawable.tianshan),contentDescription=null,
        modifier=Modifier.size(size.dp).clip(RoundedCornerShape(24)))
}
@Composable private fun originalText(text:String,size:Int,color:Color,lines:Int=Int.MAX_VALUE){
    Text(text,Modifier.fillMaxWidth(),fontSize=size.sp,lineHeight=(size*1.5f).sp,
        color=color,maxLines=lines,textAlign=TextAlign.Right,
        style=LocalTextStyle.current.copy(textDirection=TextDirection.Rtl))
}
@Composable private fun title(s:String)=Text(s,fontSize=32.sp,fontWeight=FontWeight.Bold,lineHeight=42.sp)
@Composable private fun gap(n:Int)=Spacer(Modifier.height(n.dp))
@Composable private fun small(s:String,center:Boolean=false)=Text(s,color=colors.onSurfaceVariant,fontSize=14.sp,lineHeight=21.sp,textAlign=if(center)TextAlign.Center else TextAlign.Start)
@Composable private fun section(t:String){gap(16);Text(t,Modifier.padding(start=12.dp,bottom=8.dp),fontSize=14.sp,color=colors.onSurfaceVariant)}
@Composable private fun group(content:@Composable ColumnScope.()->Unit){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),color=colors.surface,shadowElevation=1.dp){Column(content=content)}
}
@Composable private fun rule()=HorizontalDivider(Modifier.padding(horizontal=18.dp),color=colors.onSurface.copy(alpha=.09f))
@Composable private fun item(name:String,value:String,action:(()->Unit)?=null){
    Row(Modifier.fillMaxWidth().then(if(action!=null)Modifier.clickable{action()} else Modifier).heightIn(min=54.dp).padding(horizontal=18.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.weight(1f),fontSize=16.sp)
        Text(value+(if(action!=null)"   ›" else ""),Modifier.weight(1.1f),textAlign=TextAlign.End,color=colors.onSurfaceVariant,fontSize=15.sp)
    }
}
@Composable private fun toggle(name:String,b:Boolean,cb:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.weight(1f),fontSize=16.sp);Switch(b,cb)
    }
}
@Composable private fun adjust(v:Int,min:Int,max:Int,suffix:String,cb:(Int)->Unit){
    Text("$v$suffix");Slider(v.toFloat(),{cb(it.roundToInt())},valueRange=min.toFloat()..max.toFloat(),steps=max-min-1)
}
@Composable private fun primary(text:String,enabled:Boolean=true,click:()->Unit){
    Button(click,Modifier.fillMaxWidth().heightIn(min=56.dp),shape=RoundedCornerShape(18.dp),enabled=enabled){
        AnimatedContent(text,label="主操作"){Text(it,fontSize=17.sp,fontWeight=FontWeight.SemiBold)}
    }
}
@Composable private fun Wave(){
    val color=colors.primary
    val power by animateFloatAsState(if(Live.paused)0f else Live.meter,tween(125),label="电平")
    val phase by animateFloatAsState(if(Live.active&&!Live.paused)1f else 0f,tween(220),label="启动")
    Canvas(Modifier.fillMaxWidth().height(92.dp)){
        val step=min(size.width/43,6.7.dp.toPx())
        for(i in -20..20){
            val x=size.width/2+i*step
            val envelope=exp(-i*i/122f)
            val h=4.dp.toPx()+envelope*size.height*(.28f+.48f*power)*(.32f+.68f*abs(cos(i*.52f+power*4+phase)))
            drawLine(color.copy(alpha=.32f+.68f*envelope),Offset(x,(size.height-h)/2),Offset(x,(size.height+h)/2),step*.57f,StrokeCap.Round)
        }
    }
}




