package cn.tingyi

import android.content.*
import android.os.*

import android.provider.Settings
import androidx.compose.runtime.*
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

data class Style(val font:Int=18, val color:Int=0,val opacity:Int=80,val lines:Int=2,
                 val button:Boolean=true,val snap:Boolean=true,val through:Boolean=true,
                 val bilingual:Boolean=true)
data class Line(val original:String,val text:String,val time:String)
val ink=listOf(0xffffffff.toInt(),0xffffe49a.toInt(),0xffbfeeff.toInt())
val names=listOf("白色","浅黄","浅蓝")
val main=Handler(Looper.getMainLooper())
fun Context.command(action:String){ startService(Intent(this,ListenService::class.java).setAction(action)) }
fun Context.modelDir()=File(filesDir,"offline")
fun Context.noticeOK():Boolean{
    val m=getSystemService(android.app.NotificationManager::class.java)
    return m.areNotificationsEnabled() && m.getNotificationChannel("active")?.importance != 0
}
object Live {
    var inApp=false
    var onVisibility:((Boolean)->Unit)?=null
    fun inside(value:Boolean){inApp=value;onVisibility?.invoke(value)}
    var active by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var status by mutableStateOf("")
    var error by mutableStateOf("")
    var history by mutableStateOf(listOf<Line>())
    var meter by mutableFloatStateOf(0f)
    var peak by mutableFloatStateOf(0f)
    var clips by mutableIntStateOf(0)
    var dropped by mutableIntStateOf(0)
    var elapsed by mutableLongStateOf(0)
    var style by mutableStateOf(Style())
    var ready by mutableStateOf(false)
    var importing by mutableIntStateOf(-1)
    fun init(c:Context){
        val p=c.getSharedPreferences("display",0)
        style=Style(p.getInt("font",18),p.getInt("color",0),p.getInt("opacity",80),p.getInt("lines",2),
            p.getBoolean("btn",true),p.getBoolean("snap",true),p.getBoolean("pass",true),
            p.getBoolean("bilingual",true))
        val dir=c.modelDir()
        val entries=JSONObject(c.assets.open("checksums.json").bufferedReader().use{it.readText()})
        ready=File(dir,"ok").exists() && entries.keys().asSequence().all { name ->
            File(dir,name).length()==entries.getJSONObject(name).getLong("size")
        }
        if(!ready && importing<0)load(c.applicationContext)
    }
    fun save(c:Context,s:Style){
        style=s
        c.getSharedPreferences("display",0).edit().putInt("font",s.font).putInt("color",s.color)
            .putInt("opacity",s.opacity).putInt("lines",s.lines).putBoolean("btn",s.button)
            .putBoolean("snap",s.snap).putBoolean("pass",s.through)
            .putBoolean("bilingual",s.bilingual).apply()
        if(active)c.command("style")
    }
    fun load(c:Context){
        if(active||importing>=0)return
        importing=0;error=""
        thread(name="Import"){
            val temp=File(c.filesDir,"importing")
            try{
                temp.deleteRecursively();check(temp.mkdir())
                val entries=JSONObject(c.assets.open("checksums.json").bufferedReader().use{it.readText()})
                val list=entries.keys().asSequence().toMutableSet()
                val size=list.sumOf{entries.getJSONObject(it).getLong("size")}
                require(temp.usableSpace>size+32_000_000){"可用空间不足，请预留 1.2 GB"}
                var total=0L;var last=0
                val b=ByteArray(131072)
                ZipInputStream(c.assets.open("offline.tydata",android.content.res.AssetManager.ACCESS_STREAMING).buffered(262144)).use{z->
                    while(true){
                        val item=z.nextEntry?:break
                        require(list.remove(item.name)){"内置模型目录无效"}
                        val entry=entries.getJSONObject(item.name)
                        val sha=MessageDigest.getInstance("SHA-256")
                        var n=0L
                        File(temp,item.name).outputStream().use{out->
                            while(true){
                                val k=z.read(b);if(k<0)break
                                n+=k;total+=k
                                require(n<=entry.getLong("size")){"文件长度不正确"}
                                sha.update(b,0,k);out.write(b,0,k)
                                val pct=(total*100/size).toInt()
                                if(pct!=last){last=pct;main.post{importing=pct}}
                            }
                        }
                        require(n==entry.getLong("size") && sha.digest().joinToString(""){"%02x".format(it)}==entry.getString("sha")){"内置模型校验失败，请重新安装完整版"}
                    }
                }
                require(list.isEmpty()){"模型文件不完整"}
                File(temp,"ok").writeText("1")
                val old=File(c.filesDir,"previous")
                old.deleteRecursively()
                val dir=c.modelDir()
                if(dir.exists())check(dir.renameTo(old))
                if(!temp.renameTo(dir)){old.renameTo(dir);error("安装失败")}
                old.deleteRecursively()
                main.post{ready=true;importing=-1}
            }catch(e:Exception){
                temp.deleteRecursively()
                main.post{error=if(e is IllegalArgumentException)e.message?:"内置模型无效" else "初始化失败，请检查手机剩余空间后重试";importing=-1}
            }
        }
    }
}


