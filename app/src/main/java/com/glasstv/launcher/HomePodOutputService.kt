package com.glasstv.launcher

import android.Manifest
import android.annotation.TargetApi
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.*
import com.airbridge.app.airplay.AirplayDevice
import com.airbridge.app.airplay.RaopSender
import com.airbridge.app.audio.AudioCapture

@TargetApi(29)
class HomePodOutputService : Service() {
    companion object {
        @Volatile var status="Non connecté"
            private set
        @Volatile var active=false
            private set
        @Volatile var connected=false
            private set
        @Volatile private var instance: HomePodOutputService?=null
        fun volume(pct:Int){instance?.let{it.volume=pct;it.sender?.setVolume(pct.toDouble())}}
        fun localAdjustment(){instance?.ignoreLocalUntil=SystemClock.elapsedRealtime()+1000}
        fun setRobust(on:Boolean){instance?.sender?.robustMode=on}
        fun setAlac(on:Boolean){instance?.sender?.alacOn=on}
    }
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var sender:RaopSender?=null
    private var capture:AudioCapture?=null
    private var projection:MediaProjection?=null
    private var wifiLock:WifiManager.WifiLock?=null
    private var wakeLock:PowerManager.WakeLock?=null
    @Volatile private var generation=0
    private var cleaning=false
    @Volatile private var tone=false
    private var toneThread:Thread?=null
    private var name=""
    private var lastSignal=0L
    private var volume=25
    @Volatile private var ignoreLocalUntil=0L
    private var lastBoxIndex:Int?=null
    private var lastBoxMuted:Boolean?=null
    private val watchBoxVolume=object:Runnable{
        override fun run(){
            if(!active||cleaning)return
            try{
                val audio=getSystemService(AudioManager::class.java)
                if(!audio.isVolumeFixed){
                    val stream=AudioManager.STREAM_MUSIC
                    val index=audio.getStreamVolume(stream)
                    val muted=audio.isStreamMute(stream)
                    val max=audio.getStreamMaxVolume(stream)
                    val changed=lastBoxIndex!=null&&(index!=lastBoxIndex||muted!=lastBoxMuted)
                    lastBoxIndex=index;lastBoxMuted=muted
                    val prefs=getSharedPreferences("homepod_output",MODE_PRIVATE)
                    if(changed&&max>0&&SystemClock.elapsedRealtime()>ignoreLocalUntil&&prefs.getBoolean("link_box_volume",true)){
                        volume=if(muted)0 else (100.0*index/max).toInt().coerceIn(0,100)
                        prefs.edit().putInt("volume",volume).apply()
                        sender?.setVolume(volume.toDouble())
                    }
                }
            }catch(e:RuntimeException){android.util.Log.w("GlassTVHomePod","Box volume unavailable",e)}
            main.postDelayed(this,300)
        }
    }
    private val revoked=object:MediaProjection.Callback(){override fun onStop(){finishSession("Autorisation Android révoquée")}}
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){super.onCreate();instance=this}
    private fun notification(message:String):Notification{
        val mgr=getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(NotificationChannel("homepod_output","Sortie audio HomePod",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,75,Intent(this,HomePodOutputService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open=PendingIntent.getActivity(this,76,Intent(this,HomePodOutputActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,"homepod_output").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("GlassTV · HomePod").setContentText(message).setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null,"Arrêter",stop).build()).build()
    }
    override fun onStartCommand(intent:Intent?,flags:Int,id:Int):Int{
        when(intent?.action){
            "stop"->finishSession("Diffusion arrêtée")
            "tone"->toggleTone()
            "start"->if(!active&&!cleaning)startCasting(intent)
            else->stopSelf()
        }
        return START_NOT_STICKY
    }
    private fun startCasting(intent:Intent){
        try{
            if(Build.VERSION.SDK_INT<29||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)throw IllegalStateException("Capture non autorisée")
            @Suppress("DEPRECATION")
            val consent=intent.getParcelableExtra<Intent>("consent")?:throw IllegalArgumentException("Autorisation absente")
            val host=intent.getStringExtra("host")?:throw IllegalArgumentException("Enceinte absente")
            name=intent.getStringExtra("name")?:host
            val sf=intent.getLongExtra("sf",-1L).takeIf{it>=0}
            val device=AirplayDevice(name=name,host=host,port=intent.getIntExtra("port",7000),model=intent.getStringExtra("model"),sf=sf,type=intent.getStringExtra("type")?:"_airplay._tcp.local")
            status="Connexion · "+name
            active=true;connected=false;lastSignal=0L
            startForeground(75,notification(status),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val p=getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra("result",Activity.RESULT_CANCELED),consent)
                ?:throw IllegalStateException("Autorisation de capture refusée")
            projection=p;p.registerCallback(revoked,main)
            val gen=++generation
            val s=RaopSender(device,object:RaopSender.Listener{
                override fun onState(state:RaopSender.State){main.post{
                    if(gen!=generation||cleaning)return@post
                    when(state){
                        RaopSender.State.PAIRING->status="Association AirPlay · "+name
                        RaopSender.State.HANDSHAKE->status="Ouverture de la session · "+name
                        else->Unit
                    }
                }}
                override fun onLog(message:String){android.util.Log.d("GlassTVHomePod",message)}
                override fun onStarted(){main.post{
                    if(gen!=generation||cleaning)return@post
                    connected=true;status="Connecté · "+name+" · en attente d'audio";sender?.setVolume(volume.toDouble())
                }}
                override fun onStopped(reason:String?){main.post{if(gen==generation&&!cleaning)finishSession(if(reason==null)"Diffusion terminée" else "Échec AirPlay · "+reason.take(160))}}
            })
            sender=s;volume=intent.getIntExtra("volume",25).coerceIn(0,100)
            s.latencyMode=runCatching{RaopSender.LatencyMode.valueOf(intent.getStringExtra("mode")?:"LOW")}.getOrDefault(RaopSender.LatencyMode.LOW)
            s.robustMode=intent.getBooleanExtra("robust",false);s.alacOn=intent.getBooleanExtra("alac",true)
            val cap=AudioCapture(p,{pcm,rate->
                if(!tone&&gen==generation){
                    s.pushPcm(pcm,rate)
                    var nonzero=false
                    for(x in pcm){if(kotlin.math.abs(x.toInt())>40){nonzero=true;break}}
                    val now=SystemClock.elapsedRealtime()
                    if(nonzero&&now-lastSignal>1000){lastSignal=now;main.post{if(gen==generation&&connected&&!tone)status="Diffusion · "+name+" · signal audio détecté"}}
                }
            },{msg->android.util.Log.w("GlassTVHomePod",msg)},{msg->android.util.Log.d("GlassTVHomePod",msg)})
            capture=cap;cap.onRate={s.onCaptureRate(it)}
            if(!cap.start())throw IllegalStateException("Impossible de capturer le son système")
            acquireLocks()
            lastBoxIndex=null;lastBoxMuted=null
            main.removeCallbacks(watchBoxVolume);main.post(watchBoxVolume)
            s.start()
        }catch(e:Exception){android.util.Log.e("GlassTVHomePod","Start failed",e);finishSession("Échec du démarrage · "+(e.message?:e.javaClass.simpleName))}
    }
    private fun acquireLocks(){
        try{wakeLock=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"glasstv:homepod").apply{setReferenceCounted(false);acquire(6*60*60*1000L)}}catch(_:Exception){}
        try{wifiLock=(applicationContext.getSystemService(WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,"glasstv:homepod").apply{setReferenceCounted(false);acquire()}}catch(_:Exception){}
    }
    private fun toggleTone(){
        if(!connected)return
        if(tone){stopTone();status="Connecté · "+name;return}
        tone=true;status="Son de test · "+name
        val s=sender?:return
        toneThread=Thread({
            val samples=ShortArray(704)
            var phase=0.0
            while(tone&&!Thread.currentThread().isInterrupted){
                for(i in 0 until 352){val v=(kotlin.math.sin(phase)*2500).toInt().toShort();samples[i*2]=v;samples[i*2+1]=v;phase=(phase+2*Math.PI*440/44100)%(2*Math.PI)}
                s.pushPcm(samples,44100)
                try{Thread.sleep(8)}catch(_:InterruptedException){break}
            }
        },"HomePod-test-tone").also{it.start()}
    }
    private fun stopTone(){tone=false;toneThread?.interrupt();toneThread=null}
    private fun finishSession(message:String){
        if(cleaning)return
        cleaning=true;generation++;connected=false;status=message
        main.removeCallbacks(watchBoxVolume)
        stopTone()
        val s=sender;sender=null
        val cap=capture;capture=null
        val p=projection;projection=null
        try{p?.unregisterCallback(revoked)}catch(_:Exception){}
        Thread({
            try{cap?.stop()}catch(_:Exception){}
            try{s?.stop()}catch(_:Exception){}
            try{p?.stop()}catch(_:Exception){}
            main.post{
                try{if(wifiLock?.isHeld==true)wifiLock?.release()}catch(_:Exception){}
                try{if(wakeLock?.isHeld==true)wakeLock?.release()}catch(_:Exception){}
                active=false
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
            }
        },"HomePod-cleanup").start()
    }
    override fun onDestroy(){
        if(!cleaning)finishSession("Diffusion terminée")
        if(instance===this)instance=null
        super.onDestroy()
    }
}
