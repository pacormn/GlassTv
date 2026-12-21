package com.glasstv.launcher;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.projection.*;
import android.net.nsd.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.util.Log;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Local-only feasibility test, not an AirPlay sender. No microphone or PCM storage. */
@android.annotation.TargetApi(29)
public final class HomePodProbeService extends Service {
    private static volatile boolean running;
    private static volatile String status="Prototype : aucun audio envoyé";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<String> speakers=ConcurrentHashMap.newKeySet();
    private volatile AudioRecord recorder;
    private volatile boolean active;
    private volatile double peakDb=-100;
    private volatile long frames;
    private volatile boolean heard;
    private MediaProjection projection;
    private Thread worker;
    private WifiManager.MulticastLock lock;
    private NsdManager nsd;
    private boolean discovery;
    private final Runnable timeout=()->stopSelf();
    private final MediaProjection.Callback revoked=new MediaProjection.Callback(){
        @Override public void onStop(){stopSelf();}
    };
    public static boolean running(){return running;}
    public static String status(){return status;}
    @Override public IBinder onBind(Intent intent){return null;}
    private final NsdManager.DiscoveryListener listener=new NsdManager.DiscoveryListener(){
        public void onStartDiscoveryFailed(String type,int error){Log.w("GLASSTV_HOMEPOD","mDNS start "+error);}
        public void onStopDiscoveryFailed(String type,int error){Log.w("GLASSTV_HOMEPOD","mDNS stop "+error);}
        public void onDiscoveryStarted(String type){}
        public void onDiscoveryStopped(String type){}
        public void onServiceFound(NsdServiceInfo info){speakers.add(info.getServiceName());}
        public void onServiceLost(NsdServiceInfo info){speakers.remove(info.getServiceName());}
    };
    private Notification notification(String message){
        Intent open=new Intent(this,MainActivity.class);
        PendingIntent pi=PendingIntent.getActivity(this,814,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent stop=new Intent(this,HomePodProbeService.class).setAction("stop");
        PendingIntent exit=PendingIntent.getService(this,815,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"homepod_probe")
            .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("GlassTV · Test HomePod")
            .setContentText(message).setOngoing(true).setContentIntent(pi)
            .addAction(new Notification.Action.Builder(null,"Arrêter",exit).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(active)return START_NOT_STICKY;
        if(Build.VERSION.SDK_INT<29){stopSelf();return START_NOT_STICKY;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            status="Permission audio refusée";stopSelf();return START_NOT_STICKY;
        }
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("homepod_probe","Test audio HomePod",NotificationManager.IMPORTANCE_LOW));
            startForeground(74,notification("Capture locale en cours · aucun audio envoyé"),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            Intent consent=intent.getParcelableExtra("consent");
            if(consent==null)throw new IllegalArgumentException("Autorisation absente");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(intent.getIntExtra("result",Activity.RESULT_CANCELED),consent);
            if(projection==null)throw new IllegalStateException("Capture refusée");
            projection.registerCallback(revoked,main);
            AudioPlaybackCaptureConfiguration config=new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
            AudioFormat format=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            int min=AudioRecord.getMinBufferSize(48000,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("Format PCM indisponible");
            AudioRecord ar=new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
                .setAudioFormat(format).setBufferSizeInBytes(Math.max(min,19200)).build();
            recorder=ar;
            if(ar.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("AudioRecord indisponible");
            ar.startRecording();
            if(ar.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Capture non démarrée");
            running=true;active=true;status="Test actif : lance YouTube ou ton IPTV";
            startDiscovery();
            worker=new Thread(()->measure(ar),"GlassTV-HomePod-probe");worker.start();
            main.postDelayed(timeout,180000);
        }catch(Exception e){
            status="Test impossible · "+e.getClass().getSimpleName();
            Log.e("GLASSTV_HOMEPOD",status,e);stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void startDiscovery(){
        try{
            WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            if(wifi!=null){lock=wifi.createMulticastLock("GlassTV-HomePod-probe");lock.setReferenceCounted(false);lock.acquire();}
            nsd=getSystemService(NsdManager.class);
            nsd.discoverServices("_raop._tcp.",NsdManager.PROTOCOL_DNS_SD,listener);
            discovery=true;
        }catch(RuntimeException e){Log.w("GLASSTV_HOMEPOD","Discovery unavailable",e);}
    }
    private void measure(AudioRecord ar){
        short[] pcm=new short[1920];
        long last=0;
        try{
            while(active){
                int n=ar.read(pcm,0,pcm.length,AudioRecord.READ_BLOCKING);
                if(n<0){if(active)throw new IllegalStateException("Lecture PCM "+n);break;}
                if(n==0)continue;
                double sum=0;for(int i=0;i<n;i++){double x=pcm[i]/32768.0;sum+=x*x;}
                double db=20*Math.log10(Math.max(0.00001,Math.sqrt(sum/n)));
                peakDb=Math.max(peakDb,db);
                if(db>-60)heard=true;
                frames+=n/2;
                long now=SystemClock.elapsedRealtime();
                if(now-last>1000){
                    last=now;status=report("Test actif",db);
                    Log.i("GLASSTV_HOMEPOD",status);
                }
            }
        }catch(RuntimeException e){if(active){status="Erreur capture · "+e.getMessage();main.post(()->stopSelf());}}
    }
    private String report(String state,double db){
        return String.format(java.util.Locale.FRANCE,"%s · %s · %.0f dBFS (max %.0f) · %d s PCM · %d sorties RAOP%s",
            state,heard?"signal détecté":"silence",db,peakDb,frames/48000,speakers.size(),
            speakers.isEmpty()?"":" : "+android.text.TextUtils.join(", ",speakers));
    }
    @Override public void onDestroy(){
        boolean wasActive=active;
        active=false;running=false;main.removeCallbacks(timeout);
        AudioRecord ar=recorder;recorder=null;
        if(ar!=null){try{ar.stop();}catch(RuntimeException ignored){}}
        if(worker!=null){try{worker.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        if(ar!=null)ar.release();
        if(wasActive)status=report("Test terminé",peakDb);
        if(discovery&&nsd!=null){try{nsd.stopServiceDiscovery(listener);}catch(RuntimeException ignored){}}
        if(lock!=null&&lock.isHeld())lock.release();
        if(projection!=null){projection.unregisterCallback(revoked);projection.stop();projection=null;}
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
