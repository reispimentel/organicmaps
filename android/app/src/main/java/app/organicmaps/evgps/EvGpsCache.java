package app.organicmaps.evgps;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Cache offline em SharedPreferences com o JSON bruto e timestamp da última resposta válida
 * de /api/vehicle e /api/route/estimate.
 */
public final class EvGpsCache
{
  private static final String CACHE_PREFS_NAME = "ev_gps_plus_cache";

  private static final String KEY_VEHICLE_JSON = "vehicle_json";
  private static final String KEY_VEHICLE_TS = "vehicle_ts";

  private static final String KEY_ROUTE_JSON = "route_json";
  private static final String KEY_ROUTE_TS = "route_ts";
  private static final String KEY_ROUTE_KEY = "route_key";

  private static final String KEY_CHARGERS_JSON = "offline_chargers_json";
  private static final String KEY_CHARGERS_TS = "offline_chargers_ts";

  private final SharedPreferences mPrefs;

  public static final class Entry
  {
    @NonNull
    public final String json;
    public final long timestampMs;
    @Nullable
    public final String routeKey;

    Entry(@NonNull String json, long timestampMs, @Nullable String routeKey)
    {
      this.json = json;
      this.timestampMs = timestampMs;
      this.routeKey = routeKey;
    }
  }

  public EvGpsCache(@NonNull Context context)
  {
    mPrefs = context.getApplicationContext().getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE);
  }

  public void saveVehicle(@NonNull String rawJson)
  {
    mPrefs.edit()
        .putString(KEY_VEHICLE_JSON, rawJson)
        .putLong(KEY_VEHICLE_TS, System.currentTimeMillis())
        .apply();
  }

  @Nullable
  public Entry loadVehicle()
  {
    final String json = mPrefs.getString(KEY_VEHICLE_JSON, null);
    final long ts = mPrefs.getLong(KEY_VEHICLE_TS, 0L);
    if (TextUtils.isEmpty(json) || ts <= 0L)
      return null;
    return new Entry(json, ts, null);
  }

  public void saveRouteEstimate(@NonNull String rawJson, @Nullable String routeKey)
  {
    mPrefs.edit()
        .putString(KEY_ROUTE_JSON, rawJson)
        .putLong(KEY_ROUTE_TS, System.currentTimeMillis())
        .putString(KEY_ROUTE_KEY, routeKey == null ? "" : routeKey)
        .apply();
  }

  @Nullable
  public Entry loadRouteEstimate()
  {
    final String json = mPrefs.getString(KEY_ROUTE_JSON, null);
    final long ts = mPrefs.getLong(KEY_ROUTE_TS, 0L);
    final String routeKey = mPrefs.getString(KEY_ROUTE_KEY, "");
    if (TextUtils.isEmpty(json) || ts <= 0L)
      return null;
    return new Entry(json, ts, routeKey);
  }

  public void saveOfflineChargers(@NonNull String rawJson)
  {
    mPrefs.edit()
        .putString(KEY_CHARGERS_JSON, rawJson)
        .putLong(KEY_CHARGERS_TS, System.currentTimeMillis())
        .apply();
  }

  @Nullable
  public Entry loadOfflineChargers()
  {
    final String json = mPrefs.getString(KEY_CHARGERS_JSON, null);
    final long ts = mPrefs.getLong(KEY_CHARGERS_TS, 0L);
    if (TextUtils.isEmpty(json) || ts <= 0L)
      return null;
    return new Entry(json, ts, null);
  }

  public void clear()
  {
    mPrefs.edit().clear().apply();
  }
}
