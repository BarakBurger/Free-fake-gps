package com.barak.gpspoint;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.location.*;
import android.content.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, qualifiers="w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GpsPointTest {
 @Before public void reset(){MockService.running=false;RuntimeEnvironment.getApplication().getSharedPreferences("gpspoint",0).edit().clear().commit();}
 @Test public void coordinatesValid(){Point p=Point.parse(" 32.0853 ","34.7818");assertEquals(32.0853,p.lat,0);assertEquals("32.085300, 34.781800",p.coordinates());new Point(-90,-180,"SW");new Point(90,180,"NE");}
 @Test public void rejectsInvalidCoordinates(){for(double[] a:new double[][]{{91,0},{-91,0},{0,181},{0,-181},{Double.NaN,0},{0,Double.POSITIVE_INFINITY}}){try{new Point(a[0],a[1],"bad");fail();}catch(IllegalArgumentException expected){}}}
 @Test public void fixIsCompleteAndStationary(){Location l=MockService.fix("gps",new Point(32,34,"test"));assertEquals(32,l.getLatitude(),0);assertEquals(34,l.getLongitude(),0);assertEquals(0,l.getSpeed(),0);assertTrue(l.hasAccuracy());assertTrue(l.hasAltitude());assertTrue(l.getTime()>0);assertTrue(l.getElapsedRealtimeNanos()>0);}
 @Test public void noAutoStartAndStopDisabled(){try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){MainActivity a=c.get();assertFalse(a.start.isEnabled());assertFalse(a.stop.isEnabled());assertFalse(MockService.running);assertEquals("○  Stopped",a.state.getText().toString());}}
 @Test public void selectAndRememberWithoutStarting(){try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){MainActivity a=c.get();a.select(new Point(32.0853,34.7818,"Tel Aviv"));assertTrue(a.start.isEnabled());assertFalse(MockService.running);a.select(new Point(31.778,35.235,"Jerusalem"));assertEquals(31.778,a.selected.lat,0);a.recreate();assertEquals(31.778,a.selected.lat,0);assertFalse(MockService.running);}}
 @Test public void searchResultsRequireSelection(){try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){MainActivity a=c.get();a.showResults(Arrays.asList(new Point(32,34,"First"),new Point(31,35,"Second")),null);assertNull(a.selected);assertEquals(2,a.results.getChildCount());a.results.getChildAt(1).performClick();assertEquals("Second",a.selected.label);assertFalse(MockService.running);}}
 @Test public void errorsAreActionable(){try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){MainActivity a=c.get();a.showResults(Collections.emptyList(),null);assertTrue(a.feedback.getText().toString().contains("coordinates"));a.showResults(Collections.emptyList(),"No service");assertEquals("No service",a.feedback.getText().toString());}}
 @Test @Config(sdk={26,34,35}) public void serviceStartUpdateStop(){
  Context context=RuntimeEnvironment.getApplication();
  org.robolectric.android.controller.ServiceController<MockService> controller=Robolectric.buildService(MockService.class).create();
  MockService service=controller.get();
  Intent first=new Intent(context,MockService.class).putExtra("lat",32.0).putExtra("lon",34.0).putExtra("label","First");
  assertEquals(android.app.Service.START_NOT_STICKY,service.onStartCommand(first,0,1));
  assertTrue(MockService.running);
  assertEquals("First",MockService.prefs(context).getString("activeLabel",""));
  Intent next=new Intent(context,MockService.class).putExtra("lat",31.0).putExtra("lon",35.0).putExtra("label","Second");service.onStartCommand(next,0,2);
  assertTrue(MockService.running);assertEquals("Second",MockService.prefs(context).getString("activeLabel",""));
  controller.destroy();assertFalse(MockService.running);
 }
 @Test public void uiScreenshots() throws Exception {
  try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
   MainActivity a=c.get();a.query.setText("Dizengoff Square, Tel Aviv");a.showResults(Arrays.asList(new Point(32.0776,34.7739,"Dizengoff Square, Tel Aviv-Yafo, Israel"),new Point(32.078,34.774,"Dizengoff Street, Tel Aviv-Yafo, Israel")),null);render(a,"gps-point-search.png",1080,2350,false);a.select(new Point(32.0776,34.7739,"Dizengoff Square, Tel Aviv-Yafo, Israel"));render(a,"gps-point-ready.png",1080,2350,false);
   MockService.running=true;MockService.prefs(a).edit().putString("activeLabel",a.selected.label).putString("activeCoords",a.selected.coordinates()).commit();a.refreshStatus();render(a,"gps-point-active.png",1080,2350,false);MockService.running=false;
   render(a,"gps-point-full.png",1080,2350,true);
  }
 }
 static void render(MainActivity a,String name,int width,int height,boolean full) throws Exception {
  View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);
  View target=decor;if(full){target=a.root;target.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));target.layout(0,0,width,target.getMeasuredHeight());height=target.getHeight();}
  Bitmap bmp=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bmp);canvas.drawColor(Color.rgb(244,247,247));target.draw(canvas);File output = new File(System.getProperty("java.io.tmpdir"), name); try(FileOutputStream out=new FileOutputStream(output)){bmp.compress(Bitmap.CompressFormat.PNG,100,out);}
 }
}
