package com.barak.gpspoint;

public final class Point {
 public final double lat, lon;
 public final String label;
 public Point(double lat, double lon, String label) {
  if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) throw new IllegalArgumentException("Invalid coordinates");
  this.lat=lat; this.lon=lon; this.label=label;
 }
 public String coordinates() { return String.format(java.util.Locale.US,"%.6f, %.6f",lat,lon); }
 public static Point parse(String lat, String lon) { return new Point(Double.parseDouble(lat.trim()),Double.parseDouble(lon.trim()),"Coordinates"); }
}
