package com.zerosoft.zeroradar.car;

/** Web Mercator: bütün dünya 0–1 arası bir karedir. */
final class Mercator {
    private static final double EARTH_M = 40_075_016.7;

    private Mercator() {}

    static double x(double lng) { return (lng + 180) / 360; }

    static double y(double lat) {
        double s = Math.sin(Math.toRadians(lat));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    /** Bu enlemde 1 birimin kaç metre olduğu. */
    static double meters(double lat) { return EARTH_M * Math.cos(Math.toRadians(lat)); }
}
