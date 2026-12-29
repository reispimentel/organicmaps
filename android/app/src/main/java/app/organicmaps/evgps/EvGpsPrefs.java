package app.organicmaps.evgps;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import androidx.annotation.NonNull;

/**
 * Preferências locais do módulo EV GPS Plus.
 * Nenhum token é embutido no APK: o usuário informa URL e Bearer Token nas configurações do app.
 */
public final class EvGpsPrefs
{
  public static final String PREFS_NAME = "ev_gps_plus_prefs";

  public static final String DEFAULT_BACKEND_URL = "https://ev-gps-plus.tail70ce0f.ts.net";
  public static final float DEFAULT_CHARGER_CORRIDOR_KM = 5.0f;
  public static final float MIN_CHARGER_CORRIDOR_KM = 0.5f;
  public static final float MAX_CHARGER_CORRIDOR_KM = 50.0f;

  private static final String KEY_ENABLED = "enabled";
  private static final String KEY_SHOW_CHARGERS_ON_MAP = "show_chargers_on_map";
  private static final String KEY_AUTO_ADD_CHARGERS_TO_ROUTE = "auto_add_chargers_to_route";
  private static final String KEY_BACKEND_URL = "backend_url";
  private static final String KEY_API_TOKEN = "api_token";
  private static final String KEY_CHARGER_CORRIDOR_KM = "charger_corridor_km";

  private final SharedPreferences mPrefs;

  public EvGpsPrefs(@NonNull Context context)
  {
    mPrefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
  }

  public boolean isEnabled()
  {
    return mPrefs.getBoolean(KEY_ENABLED, true);
  }

  public void setEnabled(boolean enabled)
  {
    mPrefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
  }

  public boolean isShowChargersOnMap()
  {
    return mPrefs.getBoolean(KEY_SHOW_CHARGERS_ON_MAP, true);
  }

  public void setShowChargersOnMap(boolean show)
  {
    mPrefs.edit().putBoolean(KEY_SHOW_CHARGERS_ON_MAP, show).apply();
  }

  public boolean isAutoAddChargersToRoute()
  {
    return mPrefs.getBoolean(KEY_AUTO_ADD_CHARGERS_TO_ROUTE, true);
  }

  public void setAutoAddChargersToRoute(boolean autoAdd)
  {
    mPrefs.edit().putBoolean(KEY_AUTO_ADD_CHARGERS_TO_ROUTE, autoAdd).apply();
  }

  @NonNull
  public String getBackendUrl()
  {
    return normalizeUrl(mPrefs.getString(KEY_BACKEND_URL, DEFAULT_BACKEND_URL));
  }

  public void setBackendUrl(@NonNull String url)
  {
    mPrefs.edit().putString(KEY_BACKEND_URL, normalizeUrl(url)).apply();
  }

  @NonNull
  public String getApiToken()
  {
    final String token = mPrefs.getString(KEY_API_TOKEN, "");
    return token == null ? "" : token.trim();
  }

  public void setApiToken(@NonNull String token)
  {
    mPrefs.edit().putString(KEY_API_TOKEN, token.trim()).apply();
  }

  public boolean hasApiToken()
  {
    return !TextUtils.isEmpty(getApiToken());
  }

  public float getChargerCorridorKm()
  {
    final float value = mPrefs.getFloat(KEY_CHARGER_CORRIDOR_KM, DEFAULT_CHARGER_CORRIDOR_KM);
    return clampCorridorKm(value);
  }

  public void setChargerCorridorKm(float corridorKm)
  {
    mPrefs.edit().putFloat(KEY_CHARGER_CORRIDOR_KM, clampCorridorKm(corridorKm)).apply();
  }

  @NonNull
  public static String normalizeUrl(String rawUrl)
  {
    if (rawUrl == null)
      return DEFAULT_BACKEND_URL;
    String normalized = rawUrl.trim();
    if (normalized.isEmpty())
      return DEFAULT_BACKEND_URL;
    while (normalized.endsWith("/"))
      normalized = normalized.substring(0, normalized.length() - 1);
    return normalized;
  }

  public static float clampCorridorKm(float corridorKm)
  {
    if (Float.isNaN(corridorKm) || Float.isInfinite(corridorKm))
      return DEFAULT_CHARGER_CORRIDOR_KM;
    if (corridorKm < MIN_CHARGER_CORRIDOR_KM)
      return MIN_CHARGER_CORRIDOR_KM;
    if (corridorKm > MAX_CHARGER_CORRIDOR_KM)
      return MAX_CHARGER_CORRIDOR_KM;
    return corridorKm;
  }
}
