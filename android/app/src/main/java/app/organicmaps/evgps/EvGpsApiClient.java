package app.organicmaps.evgps;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cliente HTTP leve baseado exclusivamente em java.net.HttpURLConnection (sem dependências extras no Gradle).
 */
public final class EvGpsApiClient
{
  public static final int CONNECT_TIMEOUT_MS = 5000;
  public static final int READ_TIMEOUT_VEHICLE_MS = 8000;
  public static final int READ_TIMEOUT_ROUTE_MS = 25000;
  private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

  public interface ApiCallback
  {
    void onSuccess(@NonNull String responseBody);
    void onError(int httpCode, @NonNull String message);
  }

  private final EvGpsPrefs mPrefs;
  private final ExecutorService mExecutor;
  private final Handler mMainHandler;

  public EvGpsApiClient(@NonNull EvGpsPrefs prefs)
  {
    mPrefs = prefs;
    mExecutor = Executors.newSingleThreadExecutor(runnable -> {
      final Thread thread = new Thread(runnable, "ev-gps-plus-http");
      thread.setDaemon(true);
      return thread;
    });
    mMainHandler = new Handler(Looper.getMainLooper());
  }

  public void fetchVehicle(@NonNull ApiCallback callback)
  {
    final String url = mPrefs.getBackendUrl() + "/api/vehicle";
    final String token = mPrefs.getApiToken();
    executeRequest("GET", url, token, null, READ_TIMEOUT_VEHICLE_MS, callback);
  }

  public void estimateRoute(@NonNull String jsonBody, @NonNull ApiCallback callback)
  {
    final String url = mPrefs.getBackendUrl() + "/api/route/estimate";
    final String token = mPrefs.getApiToken();
    executeRequest("POST", url, token, jsonBody, READ_TIMEOUT_ROUTE_MS, callback);
  }

  public void testConnection(@NonNull String backendUrl, @NonNull String apiToken, @NonNull ApiCallback callback)
  {
    final String url = EvGpsPrefs.normalizeUrl(backendUrl) + "/api/vehicle";
    executeRequest("GET", url, apiToken.trim(), null, READ_TIMEOUT_VEHICLE_MS, callback);
  }

  public void downloadOfflineChargers(double radiusKm, boolean refresh, @NonNull ApiCallback callback)
  {
    final String url = mPrefs.getBackendUrl() + "/api/chargers/offline?radius_km="
        + Math.round(radiusKm) + "&refresh=" + (refresh ? "true" : "false");
    executeRequest("GET", url, mPrefs.getApiToken(), null, 60000, callback);
  }

  private void executeRequest(@NonNull String method, @NonNull String targetUrl, @NonNull String token,
                              @Nullable String jsonBody, int readTimeoutMs, @NonNull ApiCallback callback)
  {
    mExecutor.execute(() -> {
      HttpURLConnection connection = null;
      try
      {
        final URL url = new URL(targetUrl);
        connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(readTimeoutMs);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (!token.isEmpty())
          connection.setRequestProperty("Authorization", "Bearer " + token);

        if (jsonBody != null)
        {
          connection.setDoOutput(true);
          final byte[] payload = jsonBody.getBytes(StandardCharsets.UTF_8);
          connection.setFixedLengthStreamingMode(payload.length);
          try (OutputStream out = connection.getOutputStream())
          {
            out.write(payload);
            out.flush();
          }
        }

        final int statusCode = connection.getResponseCode();
        final InputStream stream = statusCode >= 200 && statusCode < 300
            ? connection.getInputStream()
            : connection.getErrorStream();
        final String responseBody = readStream(stream);

        if (statusCode >= 200 && statusCode < 300)
        {
          postSuccess(callback, responseBody);
        }
        else
        {
          final String detail = responseBody.isEmpty() ? connection.getResponseMessage() : responseBody;
          postError(callback, statusCode, "HTTP " + statusCode + (detail != null && !detail.isEmpty() ? ": " + detail : ""));
        }
      }
      catch (Exception e)
      {
        final String message = e.getMessage() != null && !e.getMessage().isEmpty()
            ? e.getMessage()
            : e.getClass().getSimpleName();
        postError(callback, -1, message);
      }
      finally
      {
        if (connection != null)
          connection.disconnect();
      }
    });
  }

  @NonNull
  private static String readStream(@Nullable InputStream inputStream) throws IOException
  {
    if (inputStream == null)
      return "";
    try (InputStream in = inputStream; ByteArrayOutputStream out = new ByteArrayOutputStream())
    {
      final byte[] buffer = new byte[4096];
      int total = 0;
      int read;
      while ((read = in.read(buffer)) != -1)
      {
        total += read;
        if (total > MAX_RESPONSE_BYTES)
          throw new IOException("Resposta excedeu limite de " + MAX_RESPONSE_BYTES + " bytes");
        out.write(buffer, 0, read);
      }
      return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
  }

  private void postSuccess(@NonNull ApiCallback callback, @NonNull String body)
  {
    mMainHandler.post(() -> callback.onSuccess(body));
  }

  private void postError(@NonNull ApiCallback callback, int httpCode, @NonNull String message)
  {
    mMainHandler.post(() -> callback.onError(httpCode, message));
  }
}
