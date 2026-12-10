package com.barak.gpspoint;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
 static final int INK=Color.rgb(20,48,50),MUTED=Color.rgb(81,104,106),TEAL=Color.rgb(0,123,115);
 LinearLayout root,results;
 TextView state,active,chosen,feedback;
 EditText query,latitude,longitude;
 Button search,start,stop;
 Point selected;
 final Handler ui=new Handler(Looper.getMainLooper());
 final ExecutorService worker=Executors.newCachedThreadPool();
 int searchGeneration=0;
 private final Runnable statusTick=new Runnable(){public void run(){refreshStatus();ui.postDelayed(this,1000);}};
 int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 @Override public void onCreate(Bundle b){super.onCreate(b);
  // A killed process cannot run service cleanup. Remove our stale test providers on reopen.
  if(!MockService.running){LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{lm.removeTestProvider(provider);}catch(RuntimeException ignored){}}
  build();loadSelection();}
 void build(){
  ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);scroll.setBackgroundColor(Color.rgb(244,247,247));
  root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(22),dp(24),dp(22),dp(24));scroll.addView(root);setContentView(scroll);
  root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(dp(22)+insets.getSystemWindowInsetLeft(),dp(24)+insets.getSystemWindowInsetTop(),dp(22)+insets.getSystemWindowInsetRight(),dp(24)+insets.getSystemWindowInsetBottom());return insets;});
  text("GPS POINT",13,TEAL,true);text("Choose your location",28,INK,true);
  text("Type a place. Select a result. Set your mock GPS.",14,MUTED,false);
  space(18);
  state=text("○  Stopped",16,INK,true);active=text("Your real location is not being replaced.",13,MUTED,false);space(18);
  text("1  Find a place",18,INK,true);
  text("Use an address, city or place name, in any language.",13,MUTED,false);
  query=input("e.g. Dizengoff Square, Tel Aviv",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);query.setSingleLine(true);
  query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
  search=button("Search places",false,()->search());
  query.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){search();return true;}return false;});
  feedback=text("Search uses your phone's geocoding service. Results may need internet.",12,MUTED,false);
  results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);root.addView(results);
  space(18);text("2  Selected destination",18,INK,true);
  chosen=text("No location selected yet",15,MUTED,false);chosen.setPadding(dp(14),dp(14),dp(14),dp(14));chosen.setBackground(background(Color.WHITE));
  text("Check the full address and coordinates before starting.",12,MUTED,false);
  start=button("Set mock location",true,()->startMock());
  stop=button("Stop mock location",false,()->{stopService(new Intent(this,MockService.class));MockService.prefs(this).edit().putString("error","").apply();ui.postDelayed(this::refreshStatus,150);});
  space(16);
  Button coordinates=button("Use coordinates instead ▾",false,()->{});
  LinearLayout coords=new LinearLayout(this);coords.setOrientation(LinearLayout.VERTICAL);coords.setVisibility(View.GONE);root.addView(coords);
  TextView note=new TextView(this);note.setText("Offline fallback • decimal degrees, separate fields");note.setTextColor(MUTED);note.setTextSize(12);coords.addView(note);
  latitude=inputInto(coords,"Latitude (-90 to 90)");longitude=inputInto(coords,"Longitude (-180 to 180)");
  Button use=new Button(this);use.setText("Select coordinates");coords.addView(use);use.setOnClickListener(v->{try{select(Point.parse(latitude.getText().toString(),longitude.getText().toString()));}catch(RuntimeException e){new AlertDialog.Builder(this).setMessage("Enter valid decimal coordinates. Latitude: -90 to 90. Longitude: -180 to 180. Use a dot for decimals.").setPositiveButton("OK",null).show();}});
  coordinates.setOnClickListener(v->{coords.setVisibility(coords.getVisibility()==View.GONE?View.VISIBLE:View.GONE);});
  space(18);text("One-time Android setup",18,INK,true);
  text("Enable Developer options, then open Select mock location app and choose GPS Point. Keep Android Location turned on.",13,MUTED,false);
  button("Open Developer options",false,()->openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
  button("Open Location settings",false,()->openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
  space(12);text("How it works",15,INK,true);
  text("The chosen point stays fixed until you set another point or stop. A notification stays visible while running. Keeping mock GPS active uses battery. After a restart or if Android stops the app, open it and start again. Stopping restores the normal providers; other apps may keep a cached position briefly.",12,MUTED,false);
  text("Uses official Android mock locations. Some apps ignore or reject them. No root, hidden mode or detection bypass. Place searches are handled by your phone's geocoding provider; this app has no ads or analytics.",12,MUTED,false);
  space(16);text("GPS Point 1.0.0  •  Android 8+",12,MUTED,false);
 }
 void openSettings(String action){try{startActivity(new Intent(action));}catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}
 void search(){
  String q=query.getText().toString().trim();if(q.isEmpty()){query.setError("Enter a place or address");return;}
  int token=++searchGeneration;search.setEnabled(false);results.removeAllViews();feedback.setText("Searching…");
  Runnable timeout=()->{if(token==searchGeneration){searchGeneration++;search.setEnabled(true);feedback.setText("Search timed out. Try again or enter coordinates below.");}};ui.postDelayed(timeout,15000);
  worker.execute(()->{
   List<Point> points=new ArrayList<>();String error=null;
   try{
    if(!Geocoder.isPresent())throw new IllegalStateException("No geocoding service on this phone. Enter coordinates below.");
    List<Address> found=new Geocoder(this,Locale.getDefault()).getFromLocationName(q,5);
    if(found!=null)for(Address a:found)if(a.hasLatitude()&&a.hasLongitude()){
     String label=a.getMaxAddressLineIndex()>=0?a.getAddressLine(0):q;
     points.add(new Point(a.getLatitude(),a.getLongitude(),label));
    }
   }catch(Exception e){error=e instanceof IllegalStateException?e.getMessage():"Search unavailable. Check internet, retry or enter coordinates below.";}
   final String message=error;
   ui.post(()->{if(token!=searchGeneration||isDestroyed())return;ui.removeCallbacks(timeout);search.setEnabled(true);showResults(points,message);});
  });
 }
 void showResults(List<Point> points,String error){
  results.removeAllViews();feedback.setText(error!=null?error:points.isEmpty()?"No matches. Add a city/country, or use coordinates below.":"Tap the correct result. This does not start mock GPS.");
  for(Point p:points){Button row=new Button(this);row.setAllCaps(false);row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setText(p.label+"\n"+p.coordinates());row.setTextSize(14);row.setTextColor(INK);row.setPadding(dp(12),dp(10),dp(12),dp(10));results.addView(row,new LinearLayout.LayoutParams(-1,-2));row.setOnClickListener(v->select(p));}
 }
 void select(Point p){results.removeAllViews();feedback.setText("Destination selected. Set or update mock location below.");selected=p;chosen.setText(p.label+"\n"+p.coordinates());chosen.setTextColor(INK);MockService.prefs(this).edit().putBoolean("selected",true).putString("lat",Double.toString(p.lat)).putString("lon",Double.toString(p.lon)).putString("label",p.label).apply();start.setEnabled(true);}
 void loadSelection(){android.content.SharedPreferences p=MockService.prefs(this);if(p.getBoolean("selected",false))try{select(new Point(Double.parseDouble(p.getString("lat","")),Double.parseDouble(p.getString("lon","")),p.getString("label","Saved location")));}catch(RuntimeException ignored){}refreshStatus();}
 void startMock(){if(selected==null)return;
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},20);return;}
  launchMock();
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] grants){super.onRequestPermissionsResult(r,p,grants);if(r==20){if(grants.length>0&&grants[0]==0)launchMock();else new AlertDialog.Builder(this).setMessage("Notifications are off. Android may only show the running service in Active apps. You can still stop here.").setPositiveButton("Start anyway",(d,w)->launchMock()).setNegativeButton("Cancel",null).show();}}
 void launchMock(){if(selected==null)return;try{startForegroundService(new Intent(this,MockService.class).putExtra("lat",selected.lat).putExtra("lon",selected.lon).putExtra("label",selected.label));ui.postDelayed(this::refreshStatus,250);}catch(RuntimeException e){new AlertDialog.Builder(this).setMessage("Android could not start the service. Keep this screen open and try again.").setPositiveButton("OK",null).show();}}
 void refreshStatus(){boolean live=MockService.running;state.setText(live?"●  Mock location active":"○  Stopped");state.setTextColor(live?TEAL:INK);android.content.SharedPreferences p=MockService.prefs(this);String error=p.getString("error","");active.setText(live?p.getString("activeLabel","")+"\n"+p.getString("activeCoords",""):error.isEmpty()?"Your real location is not being replaced.":error);active.setTextColor(error.isEmpty()?MUTED:Color.rgb(157,54,38));start.setText(live?"Update mock location":"Set mock location");start.setEnabled(selected!=null);stop.setEnabled(live);stop.setAlpha(live?1f:0.45f);}
 @Override protected void onResume(){super.onResume();ui.removeCallbacks(statusTick);ui.post(statusTick);}
 @Override protected void onPause(){super.onPause();ui.removeCallbacks(statusTick);}
 @Override protected void onDestroy(){searchGeneration++;worker.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy();}
 TextView text(String t,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(null,Typeface.BOLD);v.setPadding(0,dp(3),0,dp(5));root.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;}
 EditText input(String hint,int type){EditText v=new EditText(this);v.setHint(hint);v.setTextSize(16);v.setTextColor(INK);v.setInputType(type);root.addView(v,new LinearLayout.LayoutParams(-1,dp(56)));return v;}
 EditText inputInto(LinearLayout into,String hint){EditText v=new EditText(this);v.setHint(hint);v.setTextSize(16);v.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);into.addView(v,new LinearLayout.LayoutParams(-1,dp(52)));return v;}
 Button button(String label,boolean primary,Runnable click){Button v=new Button(this);v.setText(label);v.setTextSize(14);v.setAllCaps(false);v.setTextColor(primary?Color.WHITE:TEAL);v.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?TEAL:Color.rgb(226,237,235)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);v.setMinHeight(dp(52));lp.topMargin=dp(7);root.addView(v,lp);v.setOnClickListener(w->click.run());return v;}
 GradientDrawable background(int c){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(12));return g;}
 void space(int d){View v=new View(this);root.addView(v,new LinearLayout.LayoutParams(1,dp(d)));}
}
