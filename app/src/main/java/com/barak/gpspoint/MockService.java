package com.barak.gpspoint;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import java.util.*;

public class MockService extends Service {
 public static final String STOP="com.barak.gpspoint.STOP";
 public static volatile boolean running=false;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final List<String> installed=new ArrayList<>();
 private LocationManager manager;
 private Point point;
 private PowerManager.WakeLock wakeLock;
 private long lastWakeRenewal;
 private final Runnable pulse=new Runnable() { public void run() {
  try { if(SystemClock.elapsedRealtime()-lastWakeRenewal>300000){wakeLock.acquire(600000);lastWakeRenewal=SystemClock.elapsedRealtime();} publish(); handler.postDelayed(this,1000); }
  catch (RuntimeException e) { fail("Mock location stopped. Select Free Fake GPS in Developer options, then try again."); }
 }};
 public static android.content.SharedPreferences prefs(Context c) { return c.getSharedPreferences("gpspoint",MODE_PRIVATE); }
 public void onCreate() { super.onCreate(); manager=(LocationManager)getSystemService(LOCATION_SERVICE); }
 public int onStartCommand(Intent intent,int flags,int id) {
  if (intent==null || STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
  try {
   point=new Point(intent.getDoubleExtra("lat",Double.NaN),intent.getDoubleExtra("lon",Double.NaN),intent.getStringExtra("label"));
   NotificationManager nm=getSystemService(NotificationManager.class);
   nm.createNotificationChannel(new NotificationChannel("mock","Mock location",NotificationManager.IMPORTANCE_LOW));
   if (Build.VERSION.SDK_INT>=34) startForeground(11,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(11,notification());
   if (!(Build.VERSION.SDK_INT>=28 ? manager.isLocationEnabled() : android.provider.Settings.Secure.getInt(getContentResolver(),android.provider.Settings.Secure.LOCATION_MODE,0)!=0)) throw new IllegalStateException("Turn on Location in Android settings first.");
   if (installed.isEmpty()) for(String name:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}) {
    manager.addTestProvider(name,false,false,false,false,true,true,true,android.location.provider.ProviderProperties.POWER_USAGE_LOW,android.location.provider.ProviderProperties.ACCURACY_FINE);
    installed.add(name);
    manager.setTestProviderEnabled(name,true);
   }
   publish();
   if(wakeLock==null){wakeLock=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"GPSPoint:MockLocation");wakeLock.setReferenceCounted(false);wakeLock.acquire(600000);lastWakeRenewal=SystemClock.elapsedRealtime();}
   running=true;
   prefs(this).edit().putString("error","").putString("activeLabel",point.label).putString("activeCoords",point.coordinates()).apply();
   handler.removeCallbacks(pulse); handler.postDelayed(pulse,1000);
   nm.notify(11,notification());
  } catch(SecurityException e) { fail("Select Free Fake GPS as the mock location app in Android Developer options."); }
    catch(RuntimeException e) { fail(e instanceof IllegalStateException ? e.getMessage() : "Could not start mock location on this phone. Check Android settings."); }
  return START_NOT_STICKY;
 }
 private void publish() {
  for(String name:installed) manager.setTestProviderLocation(name,fix(name,point));
 }
 public static Location fix(String provider,Point point) {
  Location l=new Location(provider); l.setLatitude(point.lat); l.setLongitude(point.lon); l.setAccuracy(3f); l.setAltitude(0); l.setSpeed(0); l.setBearing(0); l.setTime(System.currentTimeMillis()); l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos()); return l;
 }
 private Notification notification() {
  PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,MockService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  return new Notification.Builder(this,"mock").setSmallIcon(com.barak.gpspoint.R.drawable.ic_notification).setContentTitle("Free Fake GPS • Mock location active").setContentText(point.label+" • "+point.coordinates()).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
 }
 private void fail(String error) { prefs(this).edit().putString("error",error).apply(); stopSelf(); }
 public void onDestroy() {
  running=false; handler.removeCallbacksAndMessages(null);
  if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
  for(String name:installed) try { manager.removeTestProvider(name); } catch(RuntimeException ignored) {}
  installed.clear(); stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy();
 }
 public IBinder onBind(Intent i) { return null; }
}
