package cn.tingyi

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.*
import android.media.projection.*
import android.os.*
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.*

class ListenService:Service(){
    private val nm by lazy{getSystemService(NotificationManager::class.java)}
    private var projection:MediaProjection?=null
    private var overlay:Caption?=null
    @Volatile private var record:AudioRecord?=null
    @Volatile private var alive=false
    @Volatile private var paused=false
    private val generation=AtomicInteger()
    private data class Clip(val x:FloatArray,val id:Int,val overlap:Boolean)
    private val queue=ArrayBlockingQueue<Clip>(1)
    private val callback=object:MediaProjection.Callback(){
        override fun onStop(){if(alive)end("系统已停止共享，请重新开启翻译。")}
    }
    override fun onBind(i:Intent?)=null
    override fun onConfigurationChanged(c:Configuration){super.onConfigurationChanged(c);overlay?.refresh(true)}
    private fun notification():Notification{
        fun pi(a:String)=PendingIntent.getService(this,0,Intent(this,ListenService::class.java).setAction(a),PendingIntent.FLAG_IMMUTABLE)
        fun option(label:String,a:String)=Notification.Action.Builder(null,label,pi(a)).build()
        val pending=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,"active").setSmallIcon(R.drawable.notify)
            .setContentTitle(getString(R.string.app_name)+" · "+if(paused)"已暂停" else "维吾尔语 → 简体中文")
            .setContentText(if(Live.locked)"已锁定，点恢复字幕可解锁" else "仅在本机处理设备播放声")
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pending)
            .addAction(option(if(paused)"继续" else "暂停","pause"))
            .addAction(option("恢复字幕","restore")).addAction(option("结束","stop")).build()
    }
    private fun notifyState(){nm.notify(73,notification())}
    override fun onStartCommand(i:Intent?,flags:Int,startId:Int):Int{
        try{
            when(i?.action){
                "start"->if(!alive)start(i)
                "stop"->end("")
                "pause"->if(alive){
                    paused=!paused;generation.incrementAndGet();queue.clear()
                    Live.paused=paused;Live.meter=0f;Live.status=if(paused)"已暂停" else "等待播放"
                    overlay?.pauseChange();notifyState()
                }
                "restore"->{Live.locked=false;overlay?.restore();if(alive)notifyState()}
                "lock"->{
                    if(!Live.locked&&Live.style.through&&!noticeOK()){
                        android.widget.Toast.makeText(this,"请先开启通知，以便解锁字幕",android.widget.Toast.LENGTH_LONG).show()
                    }else{
                        Live.locked=!Live.locked;overlay?.restore();notifyState()
                    }
                }
                "style"->overlay?.refresh(true)
            }
        }catch(e:Exception){android.util.Log.e("Ting","service",e);end("无法开启翻译，请检查悬浮窗、录音与共享授权。")}
        if(!alive)stopSelf()
        return START_NOT_STICKY
    }
    @Suppress("DEPRECATION")
    private fun start(i:Intent){
        check(Settings.canDrawOverlays(this)&&Live.ready)
        nm.createNotificationChannel(NotificationChannel("active",getString(R.string.app_name)+"后台控制",NotificationManager.IMPORTANCE_LOW))
        startForeground(73,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val data=i.getParcelableExtra<Intent>("data")?:error("missing consent")
        val cast=getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK,data)?:error("expired")
        projection=cast;cast.registerCallback(callback,main)
        val config=AudioPlaybackCaptureConfiguration.Builder(cast)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
        val format=AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(22050).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        val input=AudioRecord.Builder().setAudioFormat(format)
            .setBufferSizeInBytes(max(88200,2*AudioRecord.getMinBufferSize(22050,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)))
            .setAudioPlaybackCaptureConfig(config).build()
        record=input;check(input.state==AudioRecord.STATE_INITIALIZED)
        alive=true;Live.active=true;Live.paused=false;Live.locked=false
        Live.status="正在载入模型";Live.history=emptyList();Live.clips=0;Live.dropped=0;Live.elapsed=0;Live.peak=0f;Live.error=""
        overlay=Caption(this)
        thread(name="LocalTranslation"){
            try{
                Engine(modelDir()).use{engine->
                    if(!alive)return@thread
                    thread(name="PlaybackCapture"){capture(input)}
                    infer(engine)
                }
            }catch(e:Throwable){fail(e,"模型运行异常，请结束其他占用内存的应用或在设置中重新初始化模型。")}
        }
    }
    private fun fail(e:Throwable,label:String){
        if(alive){android.util.Log.e("Ting","pipeline",e);main.post{if(alive)end(label)}}
    }
    private fun current(id:Int)=alive&&!paused&&generation.get()==id
    private fun update(id:Int,fn:()->Unit){main.post{if(current(id))fn()}}
    private fun status(id:Int,s:String)=update(id){Live.status=s;overlay?.status(s)}
    private fun capture(ar:AudioRecord){
        try{
            Speech(modelDir()).use{vad->
                if(!alive)return
                ar.startRecording();check(ar.recordingState==AudioRecord.RECORDSTATE_RECORDING)
                val frame=ShortArray(706);val down=FloatArray(512)
                val audio=FloatArray(706*105)
                var size=0;var speech=0;var gap=0;var quiet=0;var counter=0
                var id=generation.get();var overlap=false;var prev="";var peak=0f
                status(id,"等待播放")
                while(alive){
                    val read=ar.read(frame,0,706,AudioRecord.READ_BLOCKING)
                    if(read<0)error("AudioRecord $read")
                    if(read<706)continue
                    if(id!=generation.get()){id=generation.get();vad.reset();size=0;speech=0;gap=0;quiet=0;overlap=false;prev=""}
                    if(paused)continue
                    var sum=0f
                    for(i in frame.indices){val v=frame[i]/32768f;audio[size+i]=v;sum+=v*v}
                    val rms=sqrt(sum/706)
                    for(sample in frame)peak=max(peak,abs(sample/32768f))
                    for(i in down.indices){val t=i*1.378125f;val a=t.toInt();down[i]=audio[size+a]+(audio[size+a+1]-audio[size+a])*(t-a)}
                    size+=706
                    val prob=vad.probability(down)
                    if(prob>0.42f && rms>.00015f){speech++;gap=0}else gap++
                    if(rms<.00015f)quiet++ else quiet=0
                    if(++counter%4==0){
                        val label=when{
                            quiet>170->"未检测到播放声"
                            quiet>25->"等待播放"
                            speech>0->"检测到人声"
                            else->"正在监听"
                        }
                        val changed=label!=prev;prev=label
                        val localPeak=peak
                        update(id){
                            Live.meter=(sqrt(rms)*2.15f).coerceIn(0f,1f);Live.peak=localPeak
                            if(changed&&!busy){Live.status=label;overlay?.status(label)}
                        }
                    }
                    val forced=size>=706*96
                    if(speech>=5 && ((gap>=10&&size>=706*16)||forced)){
                        val clip=Clip(audio.copyOf(size),id,overlap)
                        if(!queue.offer(clip)){queue.poll();queue.offer(clip.copy(overlap=false));update(id){Live.dropped++}}
                        update(id){Live.clips++}
                        val keep=if(forced)706*12 else 706*4
                        audio.copyInto(audio,0,size-keep,size);size=keep
                        overlap=forced;speech=0;gap=0;prev=""
                    }else if((speech<5&&gap>=10)||forced){
                        val keep=min(size,706*7)
                        audio.copyInto(audio,0,size-keep,size);size=keep;speech=0;overlap=false
                    }
                }
            }
        }catch(e:Throwable){fail(e,"内部音频采集失败，请重新授权或更换播放器。")}
        finally{if(record===ar){record=null;ar.release()}}
    }
    @Volatile private var busy=false
    private fun infer(engine:Engine){
        var previous="";var lastId=-1
        val clock=SimpleDateFormat("HH:mm",Locale.CHINA)
        while(alive){
            val clip=queue.poll(250,TimeUnit.MILLISECONDS)?:continue
            val id=clip.id;if(!current(id))continue
            busy=true
            try{
                val begin=SystemClock.elapsedRealtime()
                status(id,"正在识别")
                var latin=engine.recognize(clip.x)
                if(!current(id))continue
                val raw=latin
                if(clip.overlap&&lastId==id){
                    val words=latin.split(' ')
                    for(n in min(3,words.size-1) downTo 1){
                        val prefix=words.take(n).joinToString(" ")
                        if(previous.endsWith(" $prefix")){latin=words.drop(n).joinToString(" ");break}
                    }
                }
                lastId=id;previous=raw
                val original=Utterance.arabic(latin)
                if(original.isBlank()){status(id,"未识别出维语");continue}
                status(id,"正在翻译")
                val zh=engine.translateUyghur(original){!current(id)}
                if(!current(id))continue
                val ms=SystemClock.elapsedRealtime()-begin
                if(zh.isBlank()&&!Live.style.bilingual){status(id,"未生成译文");continue}
                val row=Line(original,zh.ifBlank{"未生成译文"},clock.format(Date()))
                update(id){
                    Live.elapsed=ms;Live.status="正在监听";Live.history=(listOf(row)+Live.history).take(30)
                    overlay?.show(row)
                }
            }finally{busy=false}
        }
    }
    private fun end(msg:String){
        alive=false;queue.clear();generation.incrementAndGet()
        Live.active=false;Live.paused=false;Live.locked=false;Live.status="";Live.meter=0f;Live.history=emptyList()
        if(msg.isNotEmpty())Live.error=msg
        overlay?.remove();overlay=null
        val ar=record;record=null
        runCatching{ar?.stop()};runCatching{ar?.release()}
        projection?.unregisterCallback(callback);projection?.stop();projection=null
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onDestroy(){if(alive||projection!=null||record!=null)end("");super.onDestroy()}
}


