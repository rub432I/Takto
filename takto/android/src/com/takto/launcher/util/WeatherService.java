package com.takto.launcher.util;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * WeatherService: Zero-key, zero-telemetry meteorological & AQI client using Open-Meteo.
 * Caches last reading in TaktoPrefs for instant offline-first rendering.
 */
public class WeatherService {

    public static class WeatherData {
        public final String locationName;
        public final double tempC;
        public final double feelsLikeC;
        public final int humidityPct;
        public final double windKmh;
        public final int weatherCode;
        public final int aqiUs;
        public final double pm25;
        public final double uvMax;
        public final String sunrise;
        public final String sunset;
        public final long updatedAtMs;
        public final double[] hourlyTemps;

        public WeatherData(
                String locationName,
                double tempC,
                double feelsLikeC,
                int humidityPct,
                double windKmh,
                int weatherCode,
                int aqiUs,
                double pm25,
                double uvMax,
                String sunrise,
                String sunset,
                long updatedAtMs) {
            this(locationName, tempC, feelsLikeC, humidityPct, windKmh, weatherCode,
                    aqiUs, pm25, uvMax, sunrise, sunset, updatedAtMs, new double[0]);
        }

        public WeatherData(
                String locationName,
                double tempC,
                double feelsLikeC,
                int humidityPct,
                double windKmh,
                int weatherCode,
                int aqiUs,
                double pm25,
                double uvMax,
                String sunrise,
                String sunset,
                long updatedAtMs,
                double[] hourlyTemps) {
            this.locationName = locationName;
            this.tempC = tempC;
            this.feelsLikeC = feelsLikeC;
            this.humidityPct = humidityPct;
            this.windKmh = windKmh;
            this.weatherCode = weatherCode;
            this.aqiUs = aqiUs;
            this.pm25 = pm25;
            this.uvMax = uvMax;
            this.sunrise = sunrise;
            this.sunset = sunset;
            this.updatedAtMs = updatedAtMs;
            this.hourlyTemps = hourlyTemps != null ? hourlyTemps : new double[0];
        }
    }

    public interface WeatherCallback {
        void onWeatherResult(WeatherData data, String error);
    }

    public static final String[] CITY_NAMES = new String[]{
            "Dhaka", "London", "New York", "Tokyo", "Singapore", "Dubai", "Berlin", "Delhi"
    };
    public static final double[] CITY_LATS = new double[]{
            23.8103, 51.5072, 40.7128, 35.6762, 1.3521, 25.2048, 52.5200, 28.6139
    };
    public static final double[] CITY_LONS = new double[]{
            90.4125, -0.1276, -74.0060, 139.6503, 103.8198, 55.2708, 13.4050, 77.2090
    };

    public static String weatherCodeToLabel(int code) {
        if (code == 0) return "Clear";
        if (code == 1 || code == 2) return "Partly Cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 95) return "Thunderstorm";
        return "Cloudy";
    }

    public static String aqiCategory(int aqiUs) {
        if (aqiUs <= 50) return "Good";
        if (aqiUs <= 100) return "Mod";
        if (aqiUs <= 150) return "USG";
        if (aqiUs <= 200) return "Unhealthy";
        if (aqiUs <= 300) return "Very Bad";
        return "Hazardous";
    }

    public static String formatHeroPrimary(WeatherData d) {
        if (d == null) return "Weather · Tap";
        return String.format(Locale.US, "%d°C · %s", Math.round(d.tempC), weatherCodeToLabel(d.weatherCode));
    }

    public static String formatHeroMeta(WeatherData d) {
        if (d == null) return "Tap to set location & fetch AQI";
        String aqiStr = d.aqiUs >= 0 ? ("AQI " + d.aqiUs + " (" + aqiCategory(d.aqiUs) + ")") : "AQI --";
        return String.format(Locale.US, "%s · HUM %d%% · %d km/h",
                aqiStr, d.humidityPct, Math.round(d.windKmh));
    }

    public static String formatFullDetails(WeatherData d) {
        if (d == null) return "No cached weather data yet.";
        StringBuilder sb = new StringBuilder();
        sb.append("Location: ").append(d.locationName).append('\n');
        sb.append(String.format(Locale.US, "Temperature: %.1f°C (Feels %.1f°C)\n", d.tempC, d.feelsLikeC));
        sb.append("Condition: ").append(weatherCodeToLabel(d.weatherCode)).append('\n');
        if (d.aqiUs >= 0) {
            sb.append(String.format(Locale.US, "US AQI: %d (%s)  ·  PM2.5: %.1f µg/m³\n",
                    d.aqiUs, aqiCategory(d.aqiUs), d.pm25));
        }
        sb.append(String.format(Locale.US, "Humidity: %d%%  ·  Wind: %.1f km/h\n", d.humidityPct, d.windKmh));
        sb.append(String.format(Locale.US, "UV Max: %.1f\n", d.uvMax));
        if (d.sunrise != null && !d.sunrise.isEmpty() && d.sunset != null && !d.sunset.isEmpty()) {
            sb.append("Sun: ").append(extractTime(d.sunrise)).append(" ↑  ·  ").append(extractTime(d.sunset)).append(" ↓");
        }
        return sb.toString().trim();
    }

    private static String extractTime(String iso) {
        int t = iso.indexOf('T');
        return (t >= 0 && t + 6 <= iso.length()) ? iso.substring(t + 1, t + 6) : iso;
    }

    public static void fetchWeatherAsync(final Context ctx, final double lat, final double lon,
                                         final String locationName, final WeatherCallback callback) {
        AppExecutors.getInstance().networkIO().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String forecastUrl = String.format(Locale.US,
                            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                                    + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m"
                                    + "&hourly=temperature_2m"
                                    + "&daily=sunrise,sunset,uv_index_max&timezone=auto&forecast_days=1",
                            lat, lon);
                    String aqiUrl = String.format(Locale.US,
                            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.2f&longitude=%.2f"
                                    + "&current=us_aqi,pm2_5",
                            lat, lon);

                    String forecastStr = httpGet(forecastUrl);
                    String aqiStr = null;
                    try {
                        aqiStr = httpGet(aqiUrl);
                    } catch (Exception ignored) {
                    }

                    WeatherData data = parseOpenMeteo(locationName, forecastStr, aqiStr);
                    TaktoPrefs.saveWeatherCache(ctx, data);
                    postResult(callback, data, null);
                } catch (Exception e) {
                    postResult(callback, null, e.getMessage());
                }
            }
        });
    }

    private static void postResult(final WeatherCallback cb, final WeatherData data, final String err) {
        if (cb == null) return;
        AppExecutors.getInstance().mainThread().execute(new Runnable() {
            @Override
            public void run() {
                cb.onWeatherResult(data, err);
            }
        });
    }

    private static WeatherData parseOpenMeteo(String locationName, String forecastStr, String aqiStr) throws Exception {
        JSONObject f = new JSONObject(forecastStr);
        JSONObject cur = f.getJSONObject("current");
        double tempC = cur.optDouble("temperature_2m", 0.0);
        double feelsC = cur.optDouble("apparent_temperature", tempC);
        int hum = cur.optInt("relative_humidity_2m", 0);
        int code = cur.optInt("weather_code", 0);
        double wind = cur.optDouble("wind_speed_10m", 0.0);

        double uvMax = 0.0;
        String sunrise = "";
        String sunset = "";
        JSONObject daily = f.optJSONObject("daily");
        if (daily != null) {
            JSONArray uvArr = daily.optJSONArray("uv_index_max");
            if (uvArr != null && uvArr.length() > 0) uvMax = uvArr.optDouble(0, 0.0);
            JSONArray srArr = daily.optJSONArray("sunrise");
            if (srArr != null && srArr.length() > 0) sunrise = srArr.optString(0, "");
            JSONArray ssArr = daily.optJSONArray("sunset");
            if (ssArr != null && ssArr.length() > 0) sunset = ssArr.optString(0, "");
        }

        double[] hourlyTemps = new double[0];
        JSONObject hourly = f.optJSONObject("hourly");
        if (hourly != null) {
            JSONArray tArr = hourly.optJSONArray("temperature_2m");
            if (tArr != null && tArr.length() > 0) {
                int len = Math.min(24, tArr.length());
                hourlyTemps = new double[len];
                for (int i = 0; i < len; i++) {
                    hourlyTemps[i] = tArr.optDouble(i, tempC);
                }
            }
        }

        int aqiUs = -1;
        double pm25 = 0.0;
        if (aqiStr != null && !aqiStr.isEmpty()) {
            JSONObject a = new JSONObject(aqiStr);
            JSONObject aCur = a.optJSONObject("current");
            if (aCur != null) {
                aqiUs = aCur.optInt("us_aqi", -1);
                pm25 = aCur.optDouble("pm2_5", 0.0);
            }
        }

        return new WeatherData(locationName, tempC, feelsC, hum, wind, code, aqiUs, pm25, uvMax,
                sunrise, sunset, System.currentTimeMillis(), hourlyTemps);
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestMethod("GET");
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }
}
