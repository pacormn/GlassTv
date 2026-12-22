package com.glasstv.launcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.*
import com.airbridge.app.airplay.AirplayDevice
import com.airbridge.app.airplay.MdnsDiscoverer
import com.airbridge.app.airplay.RaopSender.LatencyMode

/** Native TV remote friendly controls; sender is independent of the existing receiver. */
class HomePodOutputActivity : Activity() {
    private val handler=Handler(Looper.getMainLooper())
    private var browser: MdnsDiscoverer?=null
    private var scanGeneration=0
    private var scanStarted=0L
    private var scanFailed=false
    private lateinit var discoveryStatus: TextView
    private var devices: List<AirplayDevice> = emptyList()
    private var selected: AirplayDevice?=null
    private var selectedRight: AirplayDevice?=null
    private lateinit var stateView: TextView
    private lateinit var scanButton: Button
    private lateinit var modeButton: Button
    private lateinit var robustButton: Button
    private lateinit var codecButton: Button
    private lateinit var prefs: android.content.SharedPreferences
    private var pendingPermission=false
    private var mode=LatencyMode.LOW
    private var robust=false
    private var alac=true
    private var volume=25
    private lateinit var localAudio: AudioManager
    private lateinit var homePodSlider: SeekBar
    private lateinit var homePodLabel: TextView
    private lateinit var syncButton: Button
    private lateinit var localSlider: SeekBar
    private lateinit var localLabel: TextView
    private lateinit var localMute: Button
    private var localDragging=false
    // Do not emit accessibility/content-change events for unchanged values.
    private fun TextView.updateText(value:String){if(text.toString()!=value)text=value}
    private val refresh=object:Runnable {
        override fun run(){
            stateView.updateText(HomePodOutputService.status)
            scanButton.updateText("Choisir une enceinte ("+devices.size+")")
            val elapsed=android.os.SystemClock.elapsedRealtime()-scanStarted
            discoveryStatus.updateText(when {
                scanFailed->"Recherche indisponible · ajoute l\u0027IP de l\u0027enceinte"
                devices.isNotEmpty()->"${devices.size} enceinte(s) détectée(s)"
                elapsed<12000->"Recherche AirPlay en cours..."
                else->"Aucune enceinte trouvée · actualise le réseau ou ajoute son IP"
            })
            syncLocalVolume()
            val actual=prefs.getInt("volume",25).coerceIn(0,100)
            if(volume!=actual){volume=actual;homePodSlider.progress=actual;homePodLabel.text="Volume HomePod · "+actual+" %"}
            if(::syncButton.isInitialized)syncButton.updateText(syncLabel())
            handler.postDelayed(this,500)
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(Build.VERSION.SDK_INT<29){Toast.makeText(this,"Android 10 minimum",Toast.LENGTH_LONG).show();finish();return}
        localAudio=getSystemService(AudioManager::class.java)
        volumeControlStream=AudioManager.STREAM_MUSIC
        prefs=getSharedPreferences("homepod_output",MODE_PRIVATE)
        mode=runCatching{LatencyMode.valueOf(prefs.getString("mode","LOW")!!)}.getOrDefault(LatencyMode.LOW)
        robust=prefs.getBoolean("robust",false)
        alac=prefs.getBoolean("alac",true)
        volume=prefs.getInt("volume",25).coerceIn(0,100)
        val scroll=ScrollView(this).apply{setBackgroundColor(0xff151820.toInt());isFillViewport=true}
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(48),dp(26),dp(48),dp(26));gravity=Gravity.CENTER_HORIZONTAL}
        scroll.addView(layout);setContentView(scroll)
        fun text(value:String,size:Float):TextView=TextView(this).apply{text=value;textSize=size;setTextColor(Color.WHITE);setPadding(dp(8),dp(8),dp(8),dp(8))}
        fun button(label:String,action:()->Unit):Button=Button(this).apply{
            text=label;isAllCaps=false;textSize=18f;isFocusable=true
            layout.addView(this,LinearLayout.LayoutParams(dp(570),dp(54)))
            setOnClickListener{action()}
        }
        layout.addView(text("Sortie audio · HomePod",28f))
        stateView=text(HomePodOutputService.status,19f).apply{background=android.graphics.drawable.GradientDrawable().apply{setColor(0xff26364b.toInt());cornerRadius=dp(12).toFloat()};setPadding(dp(18),dp(10),dp(18),dp(10))};layout.addView(stateView)
        layout.addView(text("Diffusion expérimentale · même réseau Wi-Fi. Seuls les sons autorisés par Android sont capturés.",15f))
        scanButton=button("Choisir une enceinte"){choose()}
        button("Actualiser le réseau"){restartScan()}
        discoveryStatus=text("Recherche AirPlay en cours...",14f);layout.addView(discoveryStatus)
        button("Ajouter par adresse IP"){manual()}
        button("Créer une paire de HomePods"){choosePair()}
        homePodLabel=text("Volume HomePod · "+volume+" %",18f);layout.addView(homePodLabel)
        homePodSlider=SeekBar(this).apply{max=100;progress=volume;keyProgressIncrement=5;isFocusable=true;contentDescription="Volume HomePod"}
        layout.addView(homePodSlider,LinearLayout.LayoutParams(dp(560),dp(44)))
        homePodSlider.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar?,v:Int,user:Boolean){if(!user)return;volume=v;homePodLabel.text="Volume HomePod · "+v+" %";prefs.edit().putInt("volume",v).apply();HomePodOutputService.volume(v)}
            override fun onStartTrackingTouch(s:SeekBar?){}
            override fun onStopTrackingTouch(s:SeekBar?){}
        })
        localLabel=text("Volume TV / sortie locale",18f);layout.addView(localLabel)
        localSlider=SeekBar(this).apply {
            min=localAudio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            max=localAudio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            progress=localAudio.getStreamVolume(AudioManager.STREAM_MUSIC)
            keyProgressIncrement=1;isFocusable=true
            contentDescription="Volume TV / sortie locale"
        }
        layout.addView(localSlider,LinearLayout.LayoutParams(dp(560),dp(44)))
        localSlider.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar?,v:Int,user:Boolean){
                if(!user)return
                try{HomePodOutputService.localAdjustment();localAudio.setStreamVolume(AudioManager.STREAM_MUSIC,v,0)}
                catch(e:RuntimeException){Toast.makeText(this@HomePodOutputActivity,"Volume local non modifiable",Toast.LENGTH_SHORT).show()}
                handler.postDelayed({syncLocalVolume()},200)
            }
            override fun onStartTrackingTouch(s:SeekBar?){localDragging=true}
            override fun onStopTrackingTouch(s:SeekBar?){localDragging=false;syncLocalVolume()}
        })
        localMute=button("Couper le son TV"){
            try{
                val muted=localAudio.isStreamMute(AudioManager.STREAM_MUSIC)
                HomePodOutputService.localAdjustment()
                localAudio.adjustStreamVolume(AudioManager.STREAM_MUSIC,if(muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE,0)
                handler.postDelayed({syncLocalVolume()},200)
            }catch(e:RuntimeException){Toast.makeText(this,"Volume local non modifiable",Toast.LENGTH_SHORT).show()}
        }
        syncButton=button(syncLabel()){
            val enabled=!prefs.getBoolean("link_box_volume",true)
            prefs.edit().putBoolean("link_box_volume",enabled).apply()
            syncButton.text=syncLabel()
        }
        syncLocalVolume()
        layout.addView(text("Les touches de volume Android pilotent aussi le HomePod lorsque la synchronisation est activée. Les deux curseurs restent séparés. Si HDMI est fixe, utilise la télécommande TCL et le curseur HomePod.",14f))
        modeButton=button(modeLabel()){chooseMode()}
        robustButton=button(robustLabel()){robust=!robust;prefs.edit().putBoolean("robust",robust).apply();robustButton.text=robustLabel();HomePodOutputService.setRobust(robust)}
        codecButton=button(codecLabel()){alac=!alac;prefs.edit().putBoolean("alac",alac).apply();codecButton.text=codecLabel();HomePodOutputService.setAlac(alac)}
        button("Son de test 440 Hz · activer / arrêter"){
            if(HomePodOutputService.connected)startService(Intent(this,HomePodOutputService::class.java).setAction("tone"))
            else Toast.makeText(this,"Connecte d'abord ton HomePod",Toast.LENGTH_SHORT).show()
        }
        button("Arrêter la diffusion"){
            if(HomePodOutputService.active)startService(Intent(this,HomePodOutputService::class.java).setAction("stop"))
        }
        button("Fermer"){finish()}
        scanButton.requestFocus()
    }
    override fun onStart(){
        super.onStart()
        if(Build.VERSION.SDK_INT<29||!::stateView.isInitialized)return
        handler.post(refresh)
        restartScan()
    }
    private fun restartScan(){
        val gen=++scanGeneration
        browser?.stop();browser=null
        devices=emptyList();scanFailed=false
        scanStarted=android.os.SystemClock.elapsedRealtime()
        discoveryStatus.text="Recherche AirPlay en cours..."
        scanButton.text="Choisir une enceinte (0)"
        handler.postDelayed({
            if(gen!=scanGeneration||isFinishing||isDestroyed)return@postDelayed
            try{
                val next=MdnsDiscoverer(applicationContext,{ found ->
                    val filtered=found.filter{!it.name.equals("GlassTV",true)}
                        .sortedWith(compareBy<AirplayDevice>{if(it.type.contains("_airplay"))0 else 1}.thenBy{it.name})
                        .distinctBy{it.host}
                    runOnUiThread{if(gen==scanGeneration)devices=filtered}
                },{android.util.Log.d("GlassTVHomePod",it)})
                browser=next;next.start()
            }catch(e:Exception){
                browser?.stop();browser=null;scanFailed=true
                android.util.Log.w("GlassTVHomePod","Discovery restart failed",e)
                discoveryStatus.text="Recherche indisponible · ajoute l'IP de l'enceinte"
            }
        },350)
    }
    override fun onStop(){scanGeneration++;handler.removeCallbacksAndMessages(null);browser?.stop();browser=null;super.onStop()}
    private fun syncLabel()="Synchroniser volume box → HomePod · "+if(prefs.getBoolean("link_box_volume",true))"Activé" else "Désactivé"
    private fun syncLocalVolume(){
        if(!::localSlider.isInitialized||!::localMute.isInitialized)return
        try{
            val fixed=localAudio.isVolumeFixed
            val stream=AudioManager.STREAM_MUSIC
            val current=localAudio.getStreamVolume(stream)
            val max=localAudio.getStreamMaxVolume(stream)
            val muted=localAudio.isStreamMute(stream)
            val pct=if(max>0)(100.0*current/max).toInt() else 0
            localLabel.updateText(if(fixed)"Volume TV / sortie locale · fixe (télécommande TCL)" else
                "Volume TV / sortie locale · "+if(muted)"Muet" else "$pct % ($current/$max)")
            if(localSlider.isEnabled==fixed)localSlider.isEnabled=!fixed
            if(localSlider.isFocusable==fixed)localSlider.isFocusable=!fixed
            if(localMute.isEnabled==fixed)localMute.isEnabled=!fixed
            if(localMute.isFocusable==fixed)localMute.isFocusable=!fixed
            localMute.updateText(if(muted)"Rétablir le son TV" else "Couper le son TV")
            if(!localDragging&&localSlider.progress!=current)localSlider.progress=current
        }catch(e:RuntimeException){
            localLabel.updateText("Volume TV / sortie locale · indisponible")
            if(localSlider.isEnabled)localSlider.isEnabled=false
            if(localMute.isEnabled)localMute.isEnabled=false
        }
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun modeLabel()="Latence · "+when(mode){LatencyMode.ULTRA->"Ultra-faible (~100 ms)";LatencyMode.LOW->"Faible (~250 ms)";LatencyMode.STABLE->"Stable (~1,5 s)";LatencyMode.SAFE->"Réseau difficile (~2 s)"}
    private fun robustLabel()="Réseau renforcé · "+if(robust)"Activé" else "Désactivé"
    private fun codecLabel()="Compression ALAC · "+if(alac)"Activée" else "Désactivée"
    private fun chooseMode(){
        val modes=arrayOf(LatencyMode.ULTRA,LatencyMode.LOW,LatencyMode.STABLE,LatencyMode.SAFE)
        AlertDialog.Builder(this).setTitle("Latence (estimations du moteur, pas des mesures TV)")
            .setSingleChoiceItems(arrayOf("Ultra-faible · ~100 ms","Faible · ~250 ms","Stable · ~1,5 s","Réseau difficile · ~2 s"),modes.indexOf(mode)){d,i->
                mode=modes[i];prefs.edit().putString("mode",mode.name).apply();modeButton.text=modeLabel();d.dismiss()
                if(HomePodOutputService.active)Toast.makeText(this,"Reconnecte l'enceinte pour appliquer le mode",Toast.LENGTH_LONG).show()
            }.setNegativeButton("Annuler",null).show()
    }
    private fun choose(){
        val list=devices
        if(list.isEmpty()){Toast.makeText(this,"Aucune enceinte découverte pour l'instant. Vérifie le réseau ou ajoute son IP.",Toast.LENGTH_LONG).show();return}
        AlertDialog.Builder(this).setTitle("Enceintes AirPlay").setItems(list.map{it.name+" · "+it.host}.toTypedArray()){_,i->connect(list[i])}.setNegativeButton("Annuler",null).show()
    }
    private fun choosePair(){
        if(HomePodOutputService.active){Toast.makeText(this,"Arrête la diffusion en cours avant de créer une paire.",Toast.LENGTH_LONG).show();return}
        val list=devices
        if(list.size<2){manualPair();return}
        AlertDialog.Builder(this).setTitle("Paire expérimentale · enceinte gauche").setItems(list.map{it.name+" · "+it.host}.toTypedArray()){_,leftIndex->
            val left=list[leftIndex];val rightList=list.filter{it.host!=left.host}
            AlertDialog.Builder(this).setTitle("Paire · enceinte droite")
                .setItems(rightList.map{it.name+" · "+it.host}.toTypedArray()){_,rightIndex->connect(left,rightList[rightIndex])}
                .setNegativeButton("Annuler",null).show()
        }.setNeutralButton("Adresses IP"){_,_->manualPair()}.setNegativeButton("Annuler",null).show()
    }
    private fun manualPair(){
        val container=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(8))}
        val left=EditText(this).apply{hint="IP enceinte gauche";inputType=InputType.TYPE_CLASS_TEXT;setSingleLine(true);setText(prefs.getString("pair_left_ip",""))}
        val right=EditText(this).apply{hint="IP enceinte droite";inputType=InputType.TYPE_CLASS_TEXT;setSingleLine(true);setText(prefs.getString("pair_right_ip",""))}
        container.addView(left);container.addView(right)
        fun valid(host:String):Boolean{val parts=host.split(".").map{it.toIntOrNull()};return parts.size==4&&parts.all{it!=null&&it in 0..255}}
        AlertDialog.Builder(this).setTitle("Paire HomePod · adresses IP (port 7000)").setView(container)
            .setPositiveButton("Connecter"){_,_->
                val l=left.text.toString().trim();val rr=right.text.toString().trim()
                if(!valid(l)||!valid(rr)||l==rr){Toast.makeText(this,"Deux adresses IPv4 distinctes sont nécessaires",Toast.LENGTH_LONG).show()}
                else connect(AirplayDevice(name="HomePod gauche",host=l,port=7000),AirplayDevice(name="HomePod droite",host=rr,port=7000))
            }.setNegativeButton("Annuler",null).show()
    }
    private fun manual(){
        val ip=EditText(this).apply{hint="192.168.1.50";inputType=InputType.TYPE_CLASS_TEXT;setSingleLine(true);setText(prefs.getString("manual_ip",""))}
        AlertDialog.Builder(this).setTitle("Adresse IP du HomePod (port 7000)").setView(ip).setNegativeButton("Annuler",null)
            .setPositiveButton("Connecter"){_,_->
                val host=ip.text.toString().trim()
                val parts=host.split(".").map{it.toIntOrNull()}
                if(parts.size!=4||parts.any{it==null||it !in 0..255})Toast.makeText(this,"Adresse IPv4 invalide",Toast.LENGTH_SHORT).show()
                else {prefs.edit().putString("manual_ip",host).apply();connect(AirplayDevice(name="HomePod "+host,host=host,port=7000))}
            }.show()
    }
    private fun connect(d:AirplayDevice,right:AirplayDevice?=null){
        if(HomePodOutputService.active){Toast.makeText(this,"Arrête la diffusion en cours avant de changer d'enceinte.",Toast.LENGTH_LONG).show();return}
        selected=d;selectedRight=right
        if(right!=null)prefs.edit().putString("pair_left_ip",d.host).putString("pair_right_ip",right.host).apply()
        // Keep the last working address available for manual reconnect after discovery loss.
        if(d.host.matches(Regex("[0-9.]+")))prefs.edit().putString("manual_ip",d.host).apply()
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            pendingPermission=true;requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),91);return
        }
        consent()
    }
    private fun consent(){
        try{startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(),92)}
        catch(e:Exception){Toast.makeText(this,"Capture système non disponible",Toast.LENGTH_LONG).show()}
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==91&&pendingPermission){pendingPermission=false;if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED)consent()}
    }
    override fun onActivityResult(code:Int,result:Int,data:Intent?){
        super.onActivityResult(code,result,data)
        if(code!=92||result!=RESULT_OK||data==null)return
        val d=selected?:return
        try{
            startForegroundService(Intent(this,HomePodOutputService::class.java).setAction("start")
                .putExtra("consent",data).putExtra("result",result).putExtra("host",d.host).putExtra("port",d.port)
                .putExtra("name",d.name).putExtra("sf",d.sf?:-1L).putExtra("type",d.type).putExtra("model",d.model)
                .putExtra("mode",mode.name).putExtra("robust",robust).putExtra("alac",alac).putExtra("volume",volume)
                .apply {selectedRight?.let { putExtra("rightHost",it.host).putExtra("rightPort",it.port).putExtra("rightName",it.name).putExtra("rightSf",it.sf?:-1L).putExtra("rightType",it.type).putExtra("rightModel",it.model) } })
        }catch(e:Exception){Toast.makeText(this,"Impossible de démarrer la diffusion",Toast.LENGTH_LONG).show()}
    }
}
