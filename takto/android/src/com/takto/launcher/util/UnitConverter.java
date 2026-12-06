package com.takto.launcher.util;

import java.text.DecimalFormat;
import java.util.Locale;

/**
 * UnitConverter: Deterministic offline unit converter for Metro utility tiles.
 */
public class UnitConverter {

    private static final DecimalFormat FMT = new DecimalFormat("#.####");

    public static final String[] MODES = new String[]{
            "km_mi", "mi_km",
            "kg_lb", "lb_kg",
            "c_f", "f_c",
            "cm_in", "in_cm"
    };

    public static final String[] LABELS = new String[]{
            "KM -> MI", "MI -> KM",
            "KG -> LB", "LB -> KG",
            "°C -> °F", "°F -> °C",
            "CM -> IN", "IN -> CM"
    };

    public static String convert(double value, String mode) {
        if (mode == null) {
            return "";
        }
        switch (mode.toLowerCase(Locale.US)) {
            case "km_mi":
                return FMT.format(value * 0.621371) + " mi";
            case "mi_km":
                return FMT.format(value / 0.621371) + " km";
            case "kg_lb":
                return FMT.format(value * 2.20462) + " lb";
            case "lb_kg":
                return FMT.format(value / 2.20462) + " kg";
            case "c_f":
                return FMT.format((value * 9.0 / 5.0) + 32.0) + " °F";
            case "f_c":
                return FMT.format((value - 32.0) * 5.0 / 9.0) + " °C";
            case "cm_in":
                return FMT.format(value / 2.54) + " in";
            case "in_cm":
                return FMT.format(value * 2.54) + " cm";
            default:
                return "";
        }
    }
}
