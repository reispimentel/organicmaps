package app.organicmaps.evgps;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import app.organicmaps.R;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONException;

/**
 * Tela de configuração do EV GPS Plus.
 * Nenhum token é incluído no APK; todos os dados ficam apenas em SharedPreferences locais.
 */
public class EvGpsSettingsActivity extends AppCompatActivity
{
  private EvGpsManager mManager;
  private EvGpsPrefs mPrefs;

  private SwitchCompat mEnabledSwitch;
  private SwitchCompat mShowChargersSwitch;
  private SwitchCompat mAutoAddChargersSwitch;
  private EditText mUrlInput;
  private EditText mTokenInput;
  private EditText mCorridorInput;
  private TextView mStatusView;
  private Button mTestButton;

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState)
  {
    EdgeToEdge.enable(this);
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_ev_gps_settings);

    mManager = EvGpsManager.getInstance(this);
    mPrefs = mManager.getPrefs();

    final View root = findViewById(R.id.ev_gps_settings_root);
    final Toolbar toolbar = findViewById(R.id.ev_gps_toolbar);
    toolbar.setTitle(R.string.ev_gps_settings_title);
    toolbar.setNavigationOnClickListener(v -> finish());

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
          | WindowInsetsCompat.Type.ime());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return insets;
    });

    mEnabledSwitch = findViewById(R.id.ev_gps_switch_enabled);
    mShowChargersSwitch = findViewById(R.id.ev_gps_switch_show_chargers);
    mAutoAddChargersSwitch = findViewById(R.id.ev_gps_switch_auto_add_chargers);
    mUrlInput = findViewById(R.id.ev_gps_input_url);
    mTokenInput = findViewById(R.id.ev_gps_input_token);
    mCorridorInput = findViewById(R.id.ev_gps_input_corridor);
    mStatusView = findViewById(R.id.ev_gps_status_text);
    mTestButton = findViewById(R.id.ev_gps_btn_test);

    final Button saveButton = findViewById(R.id.ev_gps_btn_save);
    final Button downloadChargersButton = findViewById(R.id.ev_gps_btn_download_chargers);
    final Button clearCacheButton = findViewById(R.id.ev_gps_btn_clear_cache);

    loadPrefsIntoForm();
    renderCurrentStatus(null);

    saveButton.setOnClickListener(v -> {
      saveFormToPrefs();
      mManager.onPreferencesChanged();
      Toast.makeText(this, R.string.ev_gps_saved_toast, Toast.LENGTH_SHORT).show();
      renderCurrentStatus(null);
      mStatusView.postDelayed(() -> renderCurrentStatus(null), 300);
    });

    mTestButton.setOnClickListener(v -> {
      saveFormToPrefs();
      testAndRefresh();
    });

    downloadChargersButton.setOnClickListener(v -> {
      saveFormToPrefs();
      downloadChargersButton.setEnabled(false);
      mStatusView.setText(R.string.ev_gps_downloading_chargers);
      mManager.downloadOfflineChargers(new EvGpsManager.DownloadChargersCallback() {
        @Override
        public void onSuccess(int count)
        {
          downloadChargersButton.setEnabled(true);
          final String msg = getString(R.string.ev_gps_downloaded_chargers_fmt, count);
          renderCurrentStatus(msg);
          mStatusView.postDelayed(() -> renderCurrentStatus(msg), 300);
        }

        @Override
        public void onError(@NonNull String message)
        {
          downloadChargersButton.setEnabled(true);
          renderCurrentStatus(getString(R.string.ev_gps_download_chargers_err_fmt, message));
        }
      });
    });

    clearCacheButton.setOnClickListener(v -> {
      mManager.clearCache();
      Toast.makeText(this, R.string.ev_gps_cache_cleared_toast, Toast.LENGTH_SHORT).show();
      renderCurrentStatus(null);
    });
  }

  private void loadPrefsIntoForm()
  {
    mEnabledSwitch.setChecked(mPrefs.isEnabled());
    mShowChargersSwitch.setChecked(mPrefs.isShowChargersOnMap());
    mAutoAddChargersSwitch.setChecked(mPrefs.isAutoAddChargersToRoute());
    mUrlInput.setText(mPrefs.getBackendUrl());
    mTokenInput.setText(mPrefs.getApiToken());
    mCorridorInput.setText(String.format(Locale.US, "%.1f", mPrefs.getChargerCorridorKm()));
  }

  private void saveFormToPrefs()
  {
    final boolean enabled = mEnabledSwitch.isChecked();
    final String url = textOf(mUrlInput);
    final String token = textOf(mTokenInput);
    final String corridorRaw = textOf(mCorridorInput).replace(',', '.');

    float corridorKm = EvGpsPrefs.DEFAULT_CHARGER_CORRIDOR_KM;
    if (!TextUtils.isEmpty(corridorRaw))
    {
      try
      {
        corridorKm = Float.parseFloat(corridorRaw);
      }
      catch (NumberFormatException ignored)
      {
        corridorKm = EvGpsPrefs.DEFAULT_CHARGER_CORRIDOR_KM;
      }
    }

    mPrefs.setEnabled(enabled);
    mPrefs.setShowChargersOnMap(mShowChargersSwitch.isChecked());
    mPrefs.setAutoAddChargersToRoute(mAutoAddChargersSwitch.isChecked());
    mPrefs.setBackendUrl(url);
    mPrefs.setApiToken(token);
    mPrefs.setChargerCorridorKm(corridorKm);

    mUrlInput.setText(mPrefs.getBackendUrl());
    mCorridorInput.setText(String.format(Locale.US, "%.1f", mPrefs.getChargerCorridorKm()));
  }

  private void testAndRefresh()
  {
    mTestButton.setEnabled(false);
    mStatusView.setText(R.string.ev_gps_testing_connection);

    final String url = mPrefs.getBackendUrl();
    final String token = mPrefs.getApiToken();

    mManager.getApiClient().testConnection(url, token, new EvGpsApiClient.ApiCallback() {
      @Override
      public void onSuccess(@NonNull String responseBody)
      {
        mTestButton.setEnabled(true);
        mManager.getCache().saveVehicle(responseBody);
        mManager.refreshAll(true);
        try
        {
          final EvGpsModels.VehicleState vehicle = EvGpsModels.parseVehicle(responseBody, false,
                                                                            System.currentTimeMillis(), null);
          final String soc = vehicle.socPercent != null
              ? String.format(Locale.US, "%.0f%%", vehicle.socPercent)
              : "N/D";
          renderCurrentStatus(getString(R.string.ev_gps_test_ok_fmt, soc));
        }
        catch (JSONException e)
        {
          renderCurrentStatus(getString(R.string.ev_gps_test_ok_fmt, "JSON inválido"));
        }
      }

      @Override
      public void onError(int httpCode, @NonNull String message)
      {
        mTestButton.setEnabled(true);
        renderCurrentStatus(getString(R.string.ev_gps_test_error_fmt, message));
      }
    });
  }

  private void renderCurrentStatus(@Nullable String headline)
  {
    final StringBuilder sb = new StringBuilder();
    if (!TextUtils.isEmpty(headline))
      sb.append(headline).append("\n\n");

    final EvGpsModels.VehicleState vehicle = mManager.getVehicleState();
    if (vehicle != null)
    {
      sb.append("Último SoC: ");
      sb.append(vehicle.socPercent != null ? String.format(Locale.US, "%.0f%%", vehicle.socPercent) : "N/D");
      if (vehicle.rangeKm != null)
        sb.append(String.format(Locale.US, " (%.0f km)", vehicle.rangeKm));
      if (vehicle.fromCache)
        sb.append(" [Cache]");
      if (vehicle.cacheTimestampMs > 0L)
        sb.append("\nAtualizado em: ").append(formatTimestamp(vehicle.cacheTimestampMs));
    }
    else
    {
      sb.append(getString(R.string.ev_gps_status_empty));
    }

    final EvGpsModels.RouteEstimateResult route = mManager.getRouteEstimate();
    if (route != null)
    {
      sb.append("\nRota: ");
      sb.append(route.destinationSocPercent != null
          ? String.format(Locale.US, "destino %.0f%%", route.destinationSocPercent)
          : "estimada");
      sb.append(" · ").append(route.chargers.size()).append(" eletroposto(s)");
      if (route.fromCache)
        sb.append(" [Cache]");
      if (route.aiInsights != null && route.aiInsights.summary != null)
        sb.append("\nIA: ").append(route.aiInsights.summary);
      if (route.aiInsights != null && !route.aiInsights.roadAlerts.isEmpty())
        sb.append("\nAlerta: ").append(route.aiInsights.roadAlerts.get(0));
    }

    final int offlineCount = mManager.getOfflineChargersCount();
    final int mapCount = mManager.getRenderedChargersCount();
    sb.append("\nEletropostos offline: ").append(offlineCount)
        .append(" · Marcadores no mapa: ").append(mapCount);

    final String lastError = mManager.getLastError();
    if (!TextUtils.isEmpty(lastError) && TextUtils.isEmpty(headline))
      sb.append("\nÚltimo erro: ").append(lastError);

    mStatusView.setText(sb.toString());
  }

  @NonNull
  private static String formatTimestamp(long timestampMs)
  {
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(timestampMs));
  }

  @NonNull
  private static String textOf(@NonNull EditText editText)
  {
    return editText.getText() == null ? "" : editText.getText().toString();
  }
}
