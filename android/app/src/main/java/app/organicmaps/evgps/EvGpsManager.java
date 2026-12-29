package app.organicmaps.evgps;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import androidx.annotation.ColorInt;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import app.organicmaps.MwmApplication;
import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.BookmarkCategory;
import app.organicmaps.sdk.bookmarks.data.BookmarkInfo;
import app.organicmaps.sdk.bookmarks.data.BookmarkManager;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RouteMarkData;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;
import app.organicmaps.sdk.routing.RoutingInfo;
import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.util.Distance;
import app.organicmaps.sdk.util.log.Logger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Orquestrador thread-safe do EV GPS Plus.
 * - Consulta /api/vehicle com throttle e fallback automático para cache offline.
 * - Envia a rota ativa (origem, paradas intermediárias, destino e distância) para
 *   /api/route/estimate com debounce/throttle e fallback para cache offline.
 * - Renderiza os eletropostos retornados em uma categoria dedicada de Bookmarks
 *   ("EV GPS Plus — Eletropostos") sem duplicação.
 */
public final class EvGpsManager
{
  private static final String TAG = "EvGpsManager";
  public static final String CHARGERS_CATEGORY_NAME = "EV GPS Plus — Eletropostos";

  private static final long VEHICLE_THROTTLE_MS = 30_000L;
  private static final long ROUTE_THROTTLE_MS = 15_000L;
  private static final long ROUTE_DEBOUNCE_MS = 600L;
  private static final long CHANGE_CARD_COOLDOWN_MS = 45_000L;
  private static final long NAVIGATION_WEATHER_POLL_MS = 5 * 60_000L;
  private static final int MAX_MAP_CHARGER_MARKERS = 2000;

  @ColorInt
  private static final int CHARGER_COLOR_FAST = 0xFF0E9F6E; // >= 50 kW
  @ColorInt
  private static final int CHARGER_COLOR_STANDARD = 0xFF1A56DB; // < 50 kW ou desconhecido

  public interface Listener
  {
    @MainThread
    void onEvGpsStateChanged(@Nullable EvGpsModels.VehicleState vehicleState,
                             @Nullable EvGpsModels.RouteEstimateResult routeEstimate,
                             boolean isLoading,
                             @Nullable String lastError);

    @MainThread
    default void onEstimateChanged(@NonNull EvGpsModels.EstimateChangeEvent event)
    {}
  }

  private static volatile EvGpsManager sInstance;

  private final Context mAppContext;
  private final EvGpsPrefs mPrefs;
  private final EvGpsCache mCache;
  private final EvGpsApiClient mApiClient;
  private final Handler mMainHandler;
  private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();

  @Nullable
  private EvGpsModels.VehicleState mVehicleState;
  @Nullable
  private EvGpsModels.RouteEstimateResult mRouteEstimate;
  @NonNull
  private List<EvGpsModels.ChargerInfo> mOfflineChargers = new ArrayList<>();
  @Nullable
  private String mLastError;
  private boolean mVehicleLoading;
  private boolean mRouteLoading;
  private boolean mAiRefreshing;
  private boolean mForegroundActive;
  private boolean mOfflineFetchStarted;
  private boolean mBookmarksListenerRegistered;

  private final BookmarkManager.BookmarksLoadingListener mBookmarksLoadingListener =
      new BookmarkManager.BookmarksLoadingListener() {
        @Override
        public void onBookmarksLoadingFinished()
        {
          mLastRenderedChargersSignature = null;
          syncEvChargersForSearch();
          reRenderChargersIfNeeded();
        }
      };

  private long mLastVehicleFetchMs;
  private long mLastRouteFetchMs;
  @Nullable
  private String mLastRouteKey;
  @Nullable
  private String mAutoInsertedBaseRouteKey;
  @Nullable
  private String mLastRenderedChargersSignature;
  @Nullable
  private String mLastSearchChargersSignature;
  private int mRenderedChargersCount;
  @Nullable
  private EvGpsModels.RouteEstimateResult mPreviousNavEstimate;
  @Nullable
  private String mPreviousNavBaseRouteKey;
  private long mLastChangeCardMs;

  private final Runnable mDebouncedRouteEstimate = () -> estimateActiveRoute(false);
  private final Runnable mNavigationWeatherTick = new Runnable() {
    @Override
    public void run()
    {
      if (!mForegroundActive || !mPrefs.isEnabled())
        return;
      if (Map.isEngineCreated() && RoutingController.get().isNavigating())
      {
        estimateActiveRouteInternal(true, false, true, false);
        mMainHandler.postDelayed(this, NAVIGATION_WEATHER_POLL_MS);
      }
    }
  };

  public static EvGpsManager getInstance(@NonNull Context context)
  {
    EvGpsManager local = sInstance;
    if (local == null)
    {
      synchronized (EvGpsManager.class)
      {
        local = sInstance;
        if (local == null)
        {
          local = new EvGpsManager(context.getApplicationContext());
          sInstance = local;
        }
      }
    }
    return local;
  }

  private EvGpsManager(@NonNull Context appContext)
  {
    mAppContext = appContext;
    mPrefs = new EvGpsPrefs(appContext);
    mCache = new EvGpsCache(appContext);
    mApiClient = new EvGpsApiClient(mPrefs);
    mMainHandler = new Handler(Looper.getMainLooper());
    hydrateFromCache();
  }

  @NonNull
  public EvGpsPrefs getPrefs()
  {
    return mPrefs;
  }

  @NonNull
  public EvGpsCache getCache()
  {
    return mCache;
  }

  @NonNull
  public EvGpsApiClient getApiClient()
  {
    return mApiClient;
  }

  @Nullable
  public EvGpsModels.VehicleState getVehicleState()
  {
    return mVehicleState;
  }

  @Nullable
  public EvGpsModels.RouteEstimateResult getRouteEstimate()
  {
    return mRouteEstimate;
  }

  @Nullable
  public String getLastError()
  {
    return mLastError;
  }

  public boolean isLoading()
  {
    return mVehicleLoading || mRouteLoading;
  }

  public boolean isAiRefreshing()
  {
    return mAiRefreshing;
  }

  public boolean hasActiveRoute()
  {
    if (!Map.isEngineCreated())
      return false;
    final RoutingController routing = RoutingController.get();
    return routing.isPlanning() || routing.isBuilt() || routing.isNavigating();
  }

  public void setForegroundActive(boolean active)
  {
    mForegroundActive = active;
    syncNavigationWeatherMonitor();
    if (active)
    {
      ensureBookmarksListenerRegistered();
      syncEvChargersForSearch();
      reRenderChargersIfNeeded();
      maybeAutoFetchOfflineChargers();
    }
  }

  private void ensureBookmarksListenerRegistered()
  {
    if (mBookmarksListenerRegistered || !Map.isEngineCreated())
      return;
    try
    {
      BookmarkManager.INSTANCE.addLoadingListener(mBookmarksLoadingListener);
      mBookmarksListenerRegistered = true;
    }
    catch (Throwable t)
    {
      Logger.w(TAG, "Não foi possível registrar BookmarksLoadingListener", t);
    }
  }

  private void maybeAutoFetchOfflineChargers()
  {
    if (mOfflineFetchStarted || !mOfflineChargers.isEmpty() || !mPrefs.isEnabled() || !mPrefs.hasApiToken())
      return;
    mOfflineFetchStarted = true;
    mApiClient.downloadOfflineChargers(150.0, false, new EvGpsApiClient.ApiCallback() {
      @Override
      public void onSuccess(@NonNull String responseBody)
      {
        try
        {
          final List<EvGpsModels.ChargerInfo> list = EvGpsModels.parseChargersList(responseBody);
          if (!list.isEmpty())
          {
            mCache.saveOfflineChargers(responseBody);
            mOfflineChargers = list;
            mLastRenderedChargersSignature = null;
            mLastSearchChargersSignature = null;
            syncEvChargersForSearch();
            reRenderChargersIfNeeded();
          }
        }
        catch (JSONException e)
        {
          Logger.w(TAG, "Falha ao ler resposta de /api/chargers/offline", e);
        }
      }

      @Override
      public void onError(int httpCode, @NonNull String message)
      {
        mOfflineFetchStarted = false;
        Logger.w(TAG, "Falha ao buscar eletropostos offline automaticamente: " + message);
      }
    });
  }

  private void syncNavigationWeatherMonitor()
  {
    mMainHandler.removeCallbacks(mNavigationWeatherTick);
    if (mForegroundActive && mPrefs.isEnabled() && Map.isEngineCreated()
        && RoutingController.get().isNavigating())
      mMainHandler.postDelayed(mNavigationWeatherTick, NAVIGATION_WEATHER_POLL_MS);
  }

  public boolean requestFreshAiResearch()
  {
    if (!mPrefs.isEnabled() || !hasActiveRoute() || mAiRefreshing)
      return false;
    estimateActiveRouteInternal(true, true, true, true);
    return true;
  }

  public void addListener(@NonNull Listener listener)
  {
    mListeners.addIfAbsent(listener);
    notifyListenerOnMain(listener);
  }

  public void removeListener(@NonNull Listener listener)
  {
    mListeners.remove(listener);
  }

  public void onPreferencesChanged()
  {
    mMainHandler.removeCallbacks(mDebouncedRouteEstimate);
    mLastVehicleFetchMs = 0L;
    mLastRouteFetchMs = 0L;
    mLastRouteKey = null;
    mAutoInsertedBaseRouteKey = null;
    mLastRenderedChargersSignature = null;
    if (!mPrefs.isEnabled())
    {
      mMainHandler.removeCallbacks(mNavigationWeatherTick);
      mVehicleLoading = false;
      mRouteLoading = false;
      mAiRefreshing = false;
      mLastError = null;
      clearChargersFromMap();
      notifyAllListeners();
      return;
    }
    if (!mPrefs.isShowChargersOnMap())
      clearChargersFromMap();
    else
    {
      reRenderChargersIfNeeded();
      maybeAutoFetchOfflineChargers();
    }
    syncEvChargersForSearch();
    refreshAll(true);
    syncNavigationWeatherMonitor();
  }

  public void clearCache()
  {
    mCache.clear();
    mLastRouteKey = null;
    mAutoInsertedBaseRouteKey = null;
    mLastRouteFetchMs = 0L;
    mLastVehicleFetchMs = 0L;
    mLastRenderedChargersSignature = null;
    mLastSearchChargersSignature = null;
    mOfflineFetchStarted = false;
    mVehicleState = null;
    mRouteEstimate = null;
    mOfflineChargers = new ArrayList<>();
    mLastError = null;
    clearChargersFromMap();
    syncEvChargersForSearch();
    notifyAllListeners();
  }

  public void refreshAll(boolean force)
  {
    if (!mPrefs.isEnabled())
      return;
    refreshVehicle(force);
    estimateActiveRoute(force);
  }

  public void onRoutingUpdated()
  {
    if (!mPrefs.isEnabled())
      return;
    syncNavigationWeatherMonitor();
    mMainHandler.removeCallbacks(mDebouncedRouteEstimate);
    mMainHandler.postDelayed(mDebouncedRouteEstimate, ROUTE_DEBOUNCE_MS);
  }

  public void refreshVehicle(boolean force)
  {
    if (!mPrefs.isEnabled())
      return;

    final long now = System.currentTimeMillis();
    if (!force && (mVehicleLoading || (mLastVehicleFetchMs > 0L && now - mLastVehicleFetchMs < VEHICLE_THROTTLE_MS)))
      return;

    mVehicleLoading = true;
    mLastVehicleFetchMs = now;
    notifyAllListeners();

    mApiClient.fetchVehicle(new EvGpsApiClient.ApiCallback() {
      @Override
      public void onSuccess(@NonNull String responseBody)
      {
        mVehicleLoading = false;
        try
        {
          final EvGpsModels.VehicleState parsed = EvGpsModels.parseVehicle(responseBody, false,
                                                                           System.currentTimeMillis(), null);
          mCache.saveVehicle(responseBody);
          mVehicleState = parsed;
          mLastError = null;
        }
        catch (JSONException e)
        {
          Logger.w(TAG, "Falha ao interpretar resposta de /api/vehicle", e);
          applyVehicleCacheFallback("Resposta inválida do servidor");
        }
        notifyAllListeners();
      }

      @Override
      public void onError(int httpCode, @NonNull String message)
      {
        mVehicleLoading = false;
        Logger.w(TAG, "Erro ao consultar /api/vehicle (" + httpCode + "): " + message);
        applyVehicleCacheFallback(message);
        notifyAllListeners();
      }
    });
  }

  public void estimateActiveRoute(boolean force)
  {
    estimateActiveRouteInternal(force, true, false, false);
  }

  private void estimateActiveRouteInternal(boolean force, boolean includeAi,
                                           boolean forceRefreshWeather, boolean forceRefreshAi)
  {
    if (!mPrefs.isEnabled())
      return;

    if (!Map.isEngineCreated())
      return;

    final RouteSnapshot snapshot = readActiveRoute();
    if (snapshot == null)
    {
      mMainHandler.removeCallbacks(mNavigationWeatherTick);
      if (mRouteEstimate != null || mLastRouteKey != null)
      {
        mRouteEstimate = null;
        mLastRouteKey = null;
        mAutoInsertedBaseRouteKey = null;
        mPreviousNavEstimate = null;
        mPreviousNavBaseRouteKey = null;
        notifyAllListeners();
      }
      return;
    }

    final long now = System.currentTimeMillis();
    final boolean routeChanged = !snapshot.routeKey.equals(mLastRouteKey);
    if (!force && (mRouteLoading || (!routeChanged && mLastRouteFetchMs > 0L
        && now - mLastRouteFetchMs < ROUTE_THROTTLE_MS)))
      return;

    final String requestBody;
    try
    {
      requestBody = buildEstimateRequestJson(snapshot, includeAi, forceRefreshWeather, forceRefreshAi);
    }
    catch (JSONException e)
    {
      Logger.w(TAG, "Falha ao montar JSON de /api/route/estimate", e);
      return;
    }

    mRouteLoading = true;
    if (forceRefreshAi)
      mAiRefreshing = true;
    mLastRouteKey = snapshot.routeKey;
    mLastRouteFetchMs = now;
    notifyAllListeners();

    mApiClient.estimateRoute(requestBody, new EvGpsApiClient.ApiCallback() {
      @Override
      public void onSuccess(@NonNull String responseBody)
      {
        mRouteLoading = false;
        final boolean wasAiRefresh = forceRefreshAi;
        if (forceRefreshAi)
          mAiRefreshing = false;
        try
        {
          EvGpsModels.RouteEstimateResult parsed =
              EvGpsModels.parseRouteEstimate(responseBody, false, System.currentTimeMillis(), null);
          if (!includeAi && parsed.aiInsights == null
              && mRouteEstimate != null && snapshot.baseRouteKey.equals(mPreviousNavBaseRouteKey))
            parsed = parsed.withAiInsights(mRouteEstimate.aiInsights);
          mCache.saveRouteEstimate(responseBody, snapshot.routeKey);
          if (wasAiRefresh)
            emitAiRefreshCard(parsed);
          else
            evaluateNavigationEstimateChange(snapshot, parsed);
          mRouteEstimate = parsed;
          mLastError = null;
          final List<EvGpsModels.ChargerInfo> merged = mergeWithOfflineChargers(parsed.chargers);
          syncEvChargersForSearch(merged);
          if (mPrefs.isShowChargersOnMap())
            renderChargersOnMap(merged);
          else
            clearChargersFromMap();
          maybeAutoInsertRecommendedChargers(snapshot, parsed);
        }
        catch (JSONException e)
        {
          Logger.w(TAG, "Falha ao interpretar resposta de /api/route/estimate", e);
          applyRouteCacheFallback("Resposta inválida do servidor");
        }
        notifyAllListeners();
      }

      @Override
      public void onError(int httpCode, @NonNull String message)
      {
        mRouteLoading = false;
        if (forceRefreshAi)
        {
          mAiRefreshing = false;
          emitEstimateCard(new EvGpsModels.EstimateChangeEvent(
              0.0,
              mRouteEstimate != null && mRouteEstimate.destinationSocPercent != null
                  ? mRouteEstimate.destinationSocPercent
                  : 0.0,
              "⚠ Nova pesquisa da IA falhou",
              message,
              System.currentTimeMillis(),
              true));
        }
        Logger.w(TAG, "Erro ao consultar /api/route/estimate (" + httpCode + "): " + message);
        applyRouteCacheFallback(message);
        notifyAllListeners();
      }
    });
  }

  private void emitAiRefreshCard(@NonNull EvGpsModels.RouteEstimateResult result)
  {
    final double destSoc = result.destinationSocPercent != null ? result.destinationSocPercent : 0.0;
    final EvGpsModels.AiInsights ai = result.aiInsights;
    final String body;
    final boolean isNegative;
    if (ai != null && !ai.roadAlerts.isEmpty() && !isEmptyNegativeAlert(ai.roadAlerts.get(0)))
    {
      body = ai.roadAlerts.get(0);
      isNegative = true;
    }
    else if (ai != null && ai.summary != null && !ai.summary.isEmpty())
    {
      body = ai.summary;
      isNegative = false;
    }
    else if (ai != null && !ai.routeRecommendations.isEmpty())
    {
      body = ai.routeRecommendations.get(0);
      isNegative = false;
    }
    else
    {
      body = String.format(Locale.US, "Previsão atualizada. Chegada estimada com %.0f%% de bateria.", destSoc);
      isNegative = false;
    }
    emitEstimateCard(new EvGpsModels.EstimateChangeEvent(
        0.0, destSoc, "✦ Análise da IA atualizada", body, System.currentTimeMillis(), isNegative));
  }

  private static boolean isEmptyNegativeAlert(@Nullable String text)
  {
    if (text == null)
      return true;
    final String lower = text.toLowerCase(Locale.ROOT);
    return lower.contains("nenhum alerta específico") || lower.contains("sem alertas específicos");
  }

  private void emitEstimateCard(@NonNull EvGpsModels.EstimateChangeEvent event)
  {
    mMainHandler.post(() -> {
      for (Listener listener : mListeners)
        listener.onEstimateChanged(event);
    });
  }

  public interface DownloadChargersCallback
  {
    void onSuccess(int count);
    void onError(@NonNull String message);
  }

  public void downloadOfflineChargers(@NonNull DownloadChargersCallback callback)
  {
    mApiClient.downloadOfflineChargers(150.0, true, new EvGpsApiClient.ApiCallback() {
      @Override
      public void onSuccess(@NonNull String responseBody)
      {
        try
        {
          final List<EvGpsModels.ChargerInfo> list = EvGpsModels.parseChargersList(responseBody);
          mCache.saveOfflineChargers(responseBody);
          mOfflineChargers = list;
          mLastRenderedChargersSignature = null;
          mLastSearchChargersSignature = null;
          final List<EvGpsModels.ChargerInfo> merged =
              mergeWithOfflineChargers(mRouteEstimate != null ? mRouteEstimate.chargers : null);
          syncEvChargersForSearch(merged);
          if (mPrefs.isShowChargersOnMap())
            renderChargersOnMap(merged);
          callback.onSuccess(list.size());
        }
        catch (JSONException e)
        {
          callback.onError("Resposta inválida do servidor");
        }
      }

      @Override
      public void onError(int httpCode, @NonNull String message)
      {
        callback.onError(message);
      }
    });
  }

  @NonNull
  private List<EvGpsModels.ChargerInfo> mergeWithOfflineChargers(
      @Nullable List<EvGpsModels.ChargerInfo> routeChargers)
  {
    final List<EvGpsModels.ChargerInfo> merged = new ArrayList<>();
    if (routeChargers != null)
      merged.addAll(routeChargers);
    for (EvGpsModels.ChargerInfo off : mOfflineChargers)
    {
      boolean dup = false;
      for (EvGpsModels.ChargerInfo ex : merged)
      {
        if (ex.id.equals(off.id) || haversineKm(ex.lat, ex.lon, off.lat, off.lon) < 0.08)
        {
          dup = true;
          break;
        }
      }
      if (!dup)
        merged.add(off);
    }
    return merged;
  }

  @NonNull
  public List<EvGpsModels.ChargerInfo> getAllKnownChargers()
  {
    return mergeWithOfflineChargers(mRouteEstimate != null ? mRouteEstimate.chargers : null);
  }

  public int getOfflineChargersCount()
  {
    return mOfflineChargers.size();
  }

  public int getRenderedChargersCount()
  {
    if (Map.isEngineCreated() && !BookmarkManager.INSTANCE.isAsyncBookmarksLoadingInProgress())
    {
      try
      {
        final List<BookmarkCategory> categories = BookmarkManager.INSTANCE.getCategories();
        for (BookmarkCategory category : categories)
        {
          if (CHARGERS_CATEGORY_NAME.equals(category.getName()))
            return category.isVisible() ? category.getBookmarksCount() : 0;
        }
      }
      catch (Throwable ignored)
      {}
    }
    return mRenderedChargersCount;
  }

  public void syncEvChargersForSearch()
  {
    syncEvChargersForSearch(getAllKnownChargers());
  }

  private void syncEvChargersForSearch(@NonNull List<EvGpsModels.ChargerInfo> chargers)
  {
    final List<EvGpsModels.ChargerInfo> limited = limitChargersForMap(chargers);
    final String signature = buildChargersSignature(limited);
    if (signature.equals(mLastSearchChargersSignature))
      return;

    mMainHandler.post(() -> {
      try
      {
        if (!Map.isEngineCreated())
          return;
        final int n = limited.size();
        final double[] lats = new double[n];
        final double[] lons = new double[n];
        final String[] names = new String[n];
        for (int i = 0; i < n; i++)
        {
          final EvGpsModels.ChargerInfo c = limited.get(i);
          lats[i] = c.lat;
          lons[i] = c.lon;
          names[i] = formatChargerTitle(c);
        }
        SearchEngine.INSTANCE.setEvSearchChargers(lats, lons, names);
        mLastSearchChargersSignature = signature;
      }
      catch (Throwable t)
      {
        Logger.w(TAG, "Falha ao sincronizar eletropostos na busca nativa", t);
      }
    });
  }

  public void openChargerOnMap(double lat, double lon, @NonNull String title, @NonNull String subtitle)
  {
    if (!Map.isEngineCreated())
      return;
    try
    {
      if (!BookmarkManager.INSTANCE.isAsyncBookmarksLoadingInProgress())
      {
        final long catId = findOrCreateChargersCategory(false);
        if (catId >= 0)
        {
          final BookmarkCategory category = BookmarkManager.INSTANCE.getCategoryById(catId);
          if (category.isVisible())
          {
            final long[] ids = category.getBookmarkIds();
            for (long bmkId : ids)
            {
              final BookmarkInfo info = BookmarkManager.INSTANCE.getBookmarkInfo(bmkId);
              if (info != null && haversineKm(info.getLat(), info.getLon(), lat, lon) < 0.08)
              {
                BookmarkManager.INSTANCE.showBookmarkOnMap(bmkId);
                return;
              }
            }
          }
        }
      }
    }
    catch (Throwable t)
    {
      Logger.w(TAG, "Fallback ao abrir bookmark de eletroposto no mapa", t);
    }
    SearchEngine.INSTANCE.selectEvChargerPoint(lat, lon, title, subtitle);
  }

  public void reRenderChargersIfNeeded()
  {
    if (!mPrefs.isEnabled() || !mPrefs.isShowChargersOnMap())
    {
      clearChargersFromMap();
      return;
    }
    final List<EvGpsModels.ChargerInfo> all = getAllKnownChargers();
    if (!all.isEmpty())
      renderChargersOnMap(all);
  }

  private void clearChargersFromMap()
  {
    renderChargersOnMap(new ArrayList<>());
  }

  private void hydrateFromCache()
  {
    final EvGpsCache.Entry vehicleEntry = mCache.loadVehicle();
    if (vehicleEntry != null)
    {
      try
      {
        mVehicleState = EvGpsModels.parseVehicle(vehicleEntry.json, true, vehicleEntry.timestampMs, null);
      }
      catch (JSONException e)
      {
        Logger.w(TAG, "Cache de veículo inválido", e);
      }
    }

    final EvGpsCache.Entry routeEntry = mCache.loadRouteEstimate();
    if (routeEntry != null)
    {
      try
      {
        mRouteEstimate = EvGpsModels.parseRouteEstimate(routeEntry.json, true, routeEntry.timestampMs, null);
      }
      catch (JSONException e)
      {
        Logger.w(TAG, "Cache de estimativa de rota inválido", e);
      }
    }

    final EvGpsCache.Entry chargersEntry = mCache.loadOfflineChargers();
    if (chargersEntry != null)
    {
      try
      {
        mOfflineChargers = EvGpsModels.parseChargersList(chargersEntry.json);
      }
      catch (JSONException e)
      {
        Logger.w(TAG, "Cache de eletropostos offline inválido", e);
      }
    }
  }

  private void applyVehicleCacheFallback(@NonNull String errorMessage)
  {
    mLastError = errorMessage;
    final EvGpsCache.Entry cached = mCache.loadVehicle();
    if (cached != null)
    {
      try
      {
        mVehicleState = EvGpsModels.parseVehicle(cached.json, true, cached.timestampMs, errorMessage);
        return;
      }
      catch (JSONException e)
      {
        Logger.w(TAG, "Falha ao ler cache de veículo", e);
      }
    }
    if (mVehicleState != null)
      mVehicleState = mVehicleState.withCacheState(true, mVehicleState.cacheTimestampMs, errorMessage);
  }

  private void applyRouteCacheFallback(@NonNull String errorMessage)
  {
    mLastError = errorMessage;
    final EvGpsCache.Entry cached = mCache.loadRouteEstimate();
    if (cached != null)
    {
      try
      {
        final EvGpsModels.RouteEstimateResult parsed =
            EvGpsModels.parseRouteEstimate(cached.json, true, cached.timestampMs, errorMessage);
        mRouteEstimate = parsed;
        final List<EvGpsModels.ChargerInfo> merged = mergeWithOfflineChargers(parsed.chargers);
        syncEvChargersForSearch(merged);
        if (mPrefs.isShowChargersOnMap())
          renderChargersOnMap(merged);
        return;
      }
      catch (JSONException e)
      {
        Logger.w(TAG, "Falha ao ler cache de rota", e);
      }
    }
    if (mRouteEstimate != null)
      mRouteEstimate = mRouteEstimate.withCacheState(true, mRouteEstimate.cacheTimestampMs, errorMessage);
  }

  @Nullable
  private RouteSnapshot readActiveRoute()
  {
    final RoutingController routing = RoutingController.get();
    if (!routing.isPlanning() && !routing.isNavigating() && !routing.isBuilt())
      return null;

    final RouteMarkData[] marks;
    try
    {
      marks = Framework.nativeGetRoutePoints();
    }
    catch (Throwable t)
    {
      Logger.w(TAG, "Não foi possível ler pontos da rota", t);
      return null;
    }

    if (marks == null || marks.length < 2)
      return null;

    RouteMarkData origin = null;
    RouteMarkData destination = null;
    final List<RouteMarkData> intermediates = new ArrayList<>();

    for (RouteMarkData mark : marks)
    {
      if (mark == null)
        continue;
      if (mark.mPointType == RouteMarkType.Start)
        origin = mark;
      else if (mark.mPointType == RouteMarkType.Finish)
        destination = mark;
      else if (mark.mPointType == RouteMarkType.Intermediate)
        intermediates.add(mark);
    }

    if (origin == null || destination == null)
      return null;

    intermediates.sort(Comparator.comparingInt(m -> m.mIntermediateIndex));

    double distanceKm = -1.0;
    try
    {
      final RoutingInfo info = routing.isNavigating()
          ? Framework.nativeGetRouteFollowingInfo()
          : routing.getCachedRoutingInfo();
      if (info != null && info.distToTarget != null && info.distToTarget.isValid())
        distanceKm = distanceToKm(info.distToTarget);
    }
    catch (Throwable t)
    {
      Logger.w(TAG, "Não foi possível obter distância da rota do core", t);
    }

    if (distanceKm <= 0.0)
      distanceKm = computePolylineHaversineKm(origin, intermediates, destination);

    final StringBuilder keyBuilder = new StringBuilder();
    appendCoordKey(keyBuilder, origin.mLat, origin.mLon);
    for (RouteMarkData stop : intermediates)
    {
      keyBuilder.append('|');
      appendCoordKey(keyBuilder, stop.mLat, stop.mLon);
    }
    keyBuilder.append('|');
    appendCoordKey(keyBuilder, destination.mLat, destination.mLon);
    keyBuilder.append('|').append(Math.round(distanceKm));
    keyBuilder.append('|').append(String.format(Locale.US, "%.1f", mPrefs.getChargerCorridorKm()));
    keyBuilder.append('|').append(mPrefs.isShowChargersOnMap() ? 1 : 0);
    keyBuilder.append('|').append(mPrefs.isAutoAddChargersToRoute() ? 1 : 0);

    final StringBuilder baseKeyBuilder = new StringBuilder();
    appendCoordKey(baseKeyBuilder, origin.mLat, origin.mLon);
    baseKeyBuilder.append('|');
    appendCoordKey(baseKeyBuilder, destination.mLat, destination.mLon);

    return new RouteSnapshot(origin, intermediates, destination, distanceKm, keyBuilder.toString(),
                             baseKeyBuilder.toString());
  }

  @NonNull
  private String buildEstimateRequestJson(@NonNull RouteSnapshot snapshot, boolean includeAi,
                                          boolean forceRefreshWeather, boolean forceRefreshAi) throws JSONException
  {
    final JSONObject root = new JSONObject();
    root.put("origin", toPointJson(snapshot.origin, null));

    final JSONArray stopsArray = new JSONArray();
    for (int i = 0; i < snapshot.intermediates.size(); i++)
      stopsArray.put(toPointJson(snapshot.intermediates.get(i), i + 1));
    root.put("stops", stopsArray);

    root.put("destination", toPointJson(snapshot.destination, null));
    final boolean needChargers = mPrefs.isShowChargersOnMap() || mPrefs.isAutoAddChargersToRoute();
    root.put("include_chargers", needChargers);
    root.put("include_ai_insights", includeAi);
    root.put("force_refresh_weather", forceRefreshWeather);
    root.put("force_refresh_ai", forceRefreshAi);
    root.put("charger_corridor_km", mPrefs.getChargerCorridorKm());
    if (mVehicleState != null && mVehicleState.socPercent != null)
      root.put("current_soc_percent", mVehicleState.socPercent);
    return root.toString();
  }

  @NonNull
  private static JSONObject toPointJson(@NonNull RouteMarkData mark, @Nullable Integer order) throws JSONException
  {
    final JSONObject obj = new JSONObject();
    obj.put("latitude", mark.mLat);
    obj.put("longitude", mark.mLon);
    if (!TextUtils.isEmpty(mark.mTitle))
      obj.put("name", mark.mTitle);
    if (order != null)
      obj.put("order", order);
    return obj;
  }

  private void evaluateNavigationEstimateChange(@NonNull RouteSnapshot snapshot,
                                                @NonNull EvGpsModels.RouteEstimateResult current)
  {
    final RoutingController routing = RoutingController.get();
    final boolean isNavigating = routing.isNavigating();
    if (!isNavigating || current.destinationSocPercent == null)
    {
      if (!isNavigating)
      {
        mPreviousNavEstimate = current;
        mPreviousNavBaseRouteKey = snapshot.baseRouteKey;
      }
      return;
    }

    final EvGpsModels.RouteEstimateResult prev = mPreviousNavEstimate;
    final String prevKey = mPreviousNavBaseRouteKey;
    mPreviousNavEstimate = current;
    mPreviousNavBaseRouteKey = snapshot.baseRouteKey;

    if (prev == null || prev.destinationSocPercent == null || !snapshot.baseRouteKey.equals(prevKey))
      return;

    final double deltaSoc = current.destinationSocPercent - prev.destinationSocPercent;
    final double absDelta = Math.abs(deltaSoc);
    final long now = System.currentTimeMillis();
    if (now - mLastChangeCardMs < CHANGE_CARD_COOLDOWN_MS)
      return;

    final boolean weatherShifted = hasSignificantWeatherShift(prev, current);
    if (absDelta < 1.5 && !(weatherShifted && absDelta >= 0.5))
      return;

    final String destLabel = current.destinationName != null && !current.destinationName.isEmpty()
        ? current.destinationName
        : "destino";
    final long roundedAbs = Math.max(1L, Math.round(absDelta));
    final boolean isNegative = deltaSoc < 0.0;
    final String impactText = isNegative
        ? String.format(Locale.US, "menos %d%% de bateria", roundedAbs)
        : String.format(Locale.US, "mais %d%% de bateria", roundedAbs);

    final String reason = detectEstimateChangeReason(prev, current, destLabel, isNegative, impactText);
    final String title = isNegative
        ? String.format(Locale.US, "⚠ Estimativa alterada · −%d%%", roundedAbs)
        : String.format(Locale.US, "⚡ Estimativa melhorou · +%d%%", roundedAbs);

    mLastChangeCardMs = now;
    final EvGpsModels.EstimateChangeEvent event = new EvGpsModels.EstimateChangeEvent(
        deltaSoc, current.destinationSocPercent, title, reason, now, isNegative);
    mMainHandler.post(() -> {
      for (Listener listener : mListeners)
        listener.onEstimateChanged(event);
    });
  }

  private static boolean hasSignificantWeatherShift(@NonNull EvGpsModels.RouteEstimateResult prev,
                                                    @NonNull EvGpsModels.RouteEstimateResult curr)
  {
    if (Math.abs(curr.destinationPrecipFactor - prev.destinationPrecipFactor) >= 0.02)
      return true;
    if (Math.abs(curr.destinationWindFactor - prev.destinationWindFactor) >= 0.03)
      return true;
    if (Math.abs(curr.destinationTempFactor - prev.destinationTempFactor) >= 0.02)
      return true;
    final int count = Math.min(prev.stops.size(), curr.stops.size());
    for (int i = 0; i < count; i++)
    {
      final EvGpsModels.StopEstimate ps = prev.stops.get(i);
      final EvGpsModels.StopEstimate cs = curr.stops.get(i);
      if (Math.abs(cs.precipFactor - ps.precipFactor) >= 0.02
          || Math.abs(cs.windFactor - ps.windFactor) >= 0.03
          || Math.abs(cs.tempFactor - ps.tempFactor) >= 0.02)
        return true;
    }
    return false;
  }

  @NonNull
  private static String detectEstimateChangeReason(@NonNull EvGpsModels.RouteEstimateResult prev,
                                                   @NonNull EvGpsModels.RouteEstimateResult curr,
                                                   @NonNull String destLabel,
                                                   boolean isNegative,
                                                   @NonNull String impactText)
  {
    // 1. Chuva em alguma parada ou no destino
    final int count = Math.min(prev.stops.size(), curr.stops.size());
    for (int i = 0; i < count; i++)
    {
      final EvGpsModels.StopEstimate ps = prev.stops.get(i);
      final EvGpsModels.StopEstimate cs = curr.stops.get(i);
      if (cs.precipFactor - ps.precipFactor >= 0.02
          || (mentionsRain(cs.weatherSummary) && !mentionsRain(ps.weatherSummary)))
        return String.format(Locale.US, "Previsão do tempo indica chuva em %s (%s)", cs.label, impactText);
      if (ps.precipFactor - cs.precipFactor >= 0.02
          || (mentionsRain(ps.weatherSummary) && !mentionsRain(cs.weatherSummary)))
        return String.format(Locale.US, "Previsão de chuva dissipada em %s (%s)", cs.label, impactText);
    }
    if (curr.destinationPrecipFactor - prev.destinationPrecipFactor >= 0.02
        || (mentionsRain(curr.destinationWeatherSummary) && !mentionsRain(prev.destinationWeatherSummary)))
      return String.format(Locale.US, "Previsão do tempo indica chuva em %s (%s)", destLabel, impactText);
    if (prev.destinationPrecipFactor - curr.destinationPrecipFactor >= 0.02
        || (mentionsRain(prev.destinationWeatherSummary) && !mentionsRain(curr.destinationWeatherSummary)))
      return String.format(Locale.US, "Previsão de chuva dissipada em %s (%s)", destLabel, impactText);

    // 2. Vento contrário / favorável
    for (int i = 0; i < count; i++)
    {
      final EvGpsModels.StopEstimate ps = prev.stops.get(i);
      final EvGpsModels.StopEstimate cs = curr.stops.get(i);
      if (cs.windFactor - ps.windFactor >= 0.03)
        return String.format(Locale.US, "Vento contrário previsto próximo a %s (%s)", cs.label, impactText);
      if (ps.windFactor - cs.windFactor >= 0.03)
        return String.format(Locale.US, "Vento favorável previsto próximo a %s (%s)", cs.label, impactText);
    }
    if (curr.destinationWindFactor - prev.destinationWindFactor >= 0.03)
      return String.format(Locale.US, "Vento contrário previsto até %s (%s)", destLabel, impactText);
    if (prev.destinationWindFactor - curr.destinationWindFactor >= 0.03)
      return String.format(Locale.US, "Vento favorável previsto até %s (%s)", destLabel, impactText);

    // 3. Temperatura
    if (curr.destinationTempFactor - prev.destinationTempFactor >= 0.02)
      return String.format(Locale.US, "Temperatura fora da faixa ideal até %s (%s)", destLabel, impactText);
    if (prev.destinationTempFactor - curr.destinationTempFactor >= 0.02)
      return String.format(Locale.US, "Temperatura mais favorável até %s (%s)", destLabel, impactText);

    // 4. Recálculo de rota / distância / relevo
    if (prev.totalDistanceKm != null && curr.totalDistanceKm != null
        && Math.abs(curr.totalDistanceKm - prev.totalDistanceKm) >= 2.0)
      return String.format(Locale.US, "Distância recalculada até %s (%s)", destLabel, impactText);
    if (Math.abs(curr.destinationElevationDeltaM - prev.destinationElevationDeltaM) >= 40.0)
      return String.format(Locale.US, "Alteração de relevo no trajeto até %s (%s)", destLabel, impactText);

    // 5. Fallback claro
    return isNegative
        ? String.format(Locale.US, "Consumo real acima do esperado até %s (%s)", destLabel, impactText)
        : String.format(Locale.US, "Consumo real abaixo do esperado até %s (%s)", destLabel, impactText);
  }

  private static boolean mentionsRain(@Nullable String summary)
  {
    if (summary == null)
      return false;
    final String lower = summary.toLowerCase(Locale.ROOT);
    return lower.contains("chuva") || lower.contains("rain") || lower.contains("precipit");
  }

  private void maybeAutoInsertRecommendedChargers(@NonNull RouteSnapshot snapshot,
                                                  @NonNull EvGpsModels.RouteEstimateResult estimate)
  {
    if (!mPrefs.isAutoAddChargersToRoute())
      return;
    if (estimate.recommendedChargingStops.isEmpty())
      return;
    if (snapshot.baseRouteKey.equals(mAutoInsertedBaseRouteKey))
      return;

    mAutoInsertedBaseRouteKey = snapshot.baseRouteKey;
    mMainHandler.post(() -> {
      try
      {
        final RoutingController routing = RoutingController.get();
        if (!routing.isPlanning() && !routing.isBuilt())
          return;
        for (EvGpsModels.RecommendedChargingStop stop : estimate.recommendedChargingStops)
        {
          boolean alreadyPresent = false;
          for (RouteMarkData existing : snapshot.intermediates)
          {
            if (haversineKm(existing.mLat, existing.mLon, stop.lat, stop.lon) < 1.0)
            {
              alreadyPresent = true;
              break;
            }
          }
          if (alreadyPresent)
            continue;
          final String title = stop.powerKw != null && stop.powerKw > 0
              ? String.format(Locale.US, "⚡ %s (%.0f kW)", stop.name, stop.powerKw)
              : "⚡ " + stop.name;
          final String subtitle = stop.estimatedChargeMinutes != null && stop.estimatedChargeMinutes > 0
              ? String.format(Locale.US, "Recarga EV ~%d min", stop.estimatedChargeMinutes)
              : "Parada de recarga EV";
          final MapObject point = MapObject.createMapObject(MapObject.POI, title, subtitle, stop.lat, stop.lon);
          routing.addStop(point);
          Logger.i(TAG, "Parada de recarga adicionada automaticamente à rota: " + title);
        }
      }
      catch (Throwable t)
      {
        Logger.w(TAG, "Falha ao adicionar paradas de recarga automaticamente na rota", t);
      }
    });
  }

  private void renderChargersOnMap(@NonNull List<EvGpsModels.ChargerInfo> chargers)
  {
    final String signature = buildChargersSignature(chargers);
    if (signature.equals(mLastRenderedChargersSignature))
      return;

    mMainHandler.post(() -> {
      try
      {
        if (!Map.isEngineCreated() || BookmarkManager.INSTANCE.isAsyncBookmarksLoadingInProgress())
          return;

        final long categoryId = findOrCreateChargersCategory(!chargers.isEmpty());
        if (categoryId < 0)
        {
          mRenderedChargersCount = 0;
          mLastRenderedChargersSignature = signature;
          return;
        }

        final List<EvGpsModels.ChargerInfo> limited = limitChargersForMap(chargers);
        final int n = limited.size();
        final double[] lats = new double[n];
        final double[] lons = new double[n];
        final String[] names = new String[n];
        final String[] descriptions = new String[n];
        final int[] colors = new int[n];

        for (int i = 0; i < n; i++)
        {
          final EvGpsModels.ChargerInfo charger = limited.get(i);
          final boolean isFast = charger.powerKw != null && charger.powerKw >= 50.0;
          lats[i] = charger.lat;
          lons[i] = charger.lon;
          names[i] = formatChargerTitle(charger);
          descriptions[i] = formatChargerDescription(charger);
          colors[i] = isFast ? CHARGER_COLOR_FAST : CHARGER_COLOR_STANDARD;
        }

        final int created = BookmarkManager.INSTANCE.replaceCategoryChargers(
            categoryId, lats, lons, names, descriptions, colors, n > 0);
        mRenderedChargersCount = created;

        if (n == 0 || created > 0)
          mLastRenderedChargersSignature = signature;
        Logger.i(TAG, "Eletropostos renderizados no mapa: " + created + "/" + chargers.size());
      }
      catch (Throwable t)
      {
        Logger.w(TAG, "Falha ao atualizar bookmarks de eletropostos", t);
      }
    });
  }

  @NonNull
  private List<EvGpsModels.ChargerInfo> limitChargersForMap(@NonNull List<EvGpsModels.ChargerInfo> chargers)
  {
    if (chargers.size() <= MAX_MAP_CHARGER_MARKERS)
      return chargers;
    final List<EvGpsModels.ChargerInfo> copy = new ArrayList<>(chargers);
    double refLat = Double.NaN;
    double refLon = Double.NaN;
    try
    {
      final Location saved = MwmApplication.from(mAppContext).getLocationHelper().getSavedLocation();
      if (saved != null)
      {
        refLat = saved.getLatitude();
        refLon = saved.getLongitude();
      }
    }
    catch (Throwable ignored)
    {}
    if (Double.isNaN(refLat))
    {
      final EvGpsModels.RouteEstimateResult route = mRouteEstimate;
      if (route != null && !route.stops.isEmpty())
      {
        refLat = route.stops.get(0).lat;
        refLon = route.stops.get(0).lon;
      }
    }
    if (!Double.isNaN(refLat))
    {
      final double lat0 = refLat;
      final double lon0 = refLon;
      copy.sort(Comparator.comparingDouble(c -> haversineKm(lat0, lon0, c.lat, c.lon)));
    }
    return copy.subList(0, MAX_MAP_CHARGER_MARKERS);
  }

  private static long findOrCreateChargersCategory(boolean createIfMissing)
  {
    final List<BookmarkCategory> categories = BookmarkManager.INSTANCE.getCategories();
    for (BookmarkCategory category : categories)
    {
      if (CHARGERS_CATEGORY_NAME.equals(category.getName()))
        return category.getId();
    }
    if (!createIfMissing)
      return -1L;
    return BookmarkManager.INSTANCE.createCategory(CHARGERS_CATEGORY_NAME);
  }

  @NonNull
  private static String buildChargersSignature(@NonNull List<EvGpsModels.ChargerInfo> chargers)
  {
    final StringBuilder sb = new StringBuilder();
    sb.append(chargers.size());
    for (EvGpsModels.ChargerInfo c : chargers)
    {
      sb.append('|').append(c.id)
          .append(':').append(String.format(Locale.US, "%.4f,%.4f", c.lat, c.lon))
          .append(':').append(c.name)
          .append(':').append(c.powerKw == null ? "" : Math.round(c.powerKw));
    }
    return sb.toString();
  }

  @NonNull
  public static String formatChargerTitle(@NonNull EvGpsModels.ChargerInfo charger)
  {
    if (charger.powerKw != null && charger.powerKw > 0)
      return String.format(Locale.US, "⚡ %s (%.0f kW)", charger.name, charger.powerKw);
    return "⚡ " + charger.name;
  }

  @NonNull
  private static String formatChargerDescription(@NonNull EvGpsModels.ChargerInfo charger)
  {
    final StringBuilder sb = new StringBuilder("Eletroposto · EV GPS Plus");
    if (charger.operator != null)
      sb.append("\nOperador: ").append(charger.operator);
    if (charger.powerKw != null && charger.powerKw > 0)
      sb.append("\nPotência: ").append(String.format(Locale.US, "%.0f kW", charger.powerKw));
    if (charger.connectors != null)
      sb.append("\nConectores: ").append(charger.connectors);
    if (charger.distanceFromRouteKm != null)
      sb.append("\nDesvio da rota: ").append(String.format(Locale.US, "%.1f km", charger.distanceFromRouteKm));
    if (charger.status != null)
      sb.append("\nStatus: ").append(charger.status);
    if (charger.address != null)
      sb.append("\nEndereço: ").append(charger.address);
    return sb.toString();
  }

  private static double distanceToKm(@NonNull Distance distance)
  {
    final double value = distance.mDistance;
    if (distance.mUnits == null)
      return value / 1000.0;
    return switch (distance.mUnits)
    {
      case Meters -> value / 1000.0;
      case Kilometers -> value;
      case Feet -> value * 0.0003048;
      case Miles -> value * 1.609344;
    };
  }

  private static double computePolylineHaversineKm(@NonNull RouteMarkData origin,
                                                   @NonNull List<RouteMarkData> intermediates,
                                                   @NonNull RouteMarkData destination)
  {
    double total = 0.0;
    RouteMarkData prev = origin;
    for (RouteMarkData stop : intermediates)
    {
      total += haversineKm(prev.mLat, prev.mLon, stop.mLat, stop.mLon);
      prev = stop;
    }
    total += haversineKm(prev.mLat, prev.mLon, destination.mLat, destination.mLon);
    return total;
  }

  private static double haversineKm(double lat1, double lon1, double lat2, double lon2)
  {
    final double r = 6371.0;
    final double dLat = Math.toRadians(lat2 - lat1);
    final double dLon = Math.toRadians(lon2 - lon1);
    final double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
        + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
        * Math.sin(dLon / 2.0) * Math.sin(dLon / 2.0);
    final double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    return r * c;
  }

  private static void appendCoordKey(@NonNull StringBuilder sb, double lat, double lon)
  {
    sb.append(String.format(Locale.US, "%.3f,%.3f", lat, lon));
  }

  private void notifyAllListeners()
  {
    mMainHandler.post(() -> {
      for (Listener listener : mListeners)
        notifyListener(listener);
    });
  }

  private void notifyListenerOnMain(@NonNull Listener listener)
  {
    if (Looper.myLooper() == Looper.getMainLooper())
      notifyListener(listener);
    else
      mMainHandler.post(() -> notifyListener(listener));
  }

  private void notifyListener(@NonNull Listener listener)
  {
    listener.onEvGpsStateChanged(mVehicleState, mRouteEstimate, isLoading(), mLastError);
  }

  private static final class RouteSnapshot
  {
    @NonNull
    final RouteMarkData origin;
    @NonNull
    final List<RouteMarkData> intermediates;
    @NonNull
    final RouteMarkData destination;
    final double distanceKm;
    @NonNull
    final String routeKey;
    @NonNull
    final String baseRouteKey;

    RouteSnapshot(@NonNull RouteMarkData origin, @NonNull List<RouteMarkData> intermediates,
                  @NonNull RouteMarkData destination, double distanceKm, @NonNull String routeKey,
                  @NonNull String baseRouteKey)
    {
      this.origin = origin;
      this.intermediates = intermediates;
      this.destination = destination;
      this.distanceKm = distanceKm;
      this.routeKey = routeKey;
      this.baseRouteKey = baseRouteKey;
    }
  }
}
