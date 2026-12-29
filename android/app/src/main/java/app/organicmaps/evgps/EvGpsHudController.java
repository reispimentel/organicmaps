package app.organicmaps.evgps;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.ColorInt;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import app.organicmaps.R;
import java.util.Locale;

/**
 * Controla o overlay discreto EV GPS Plus sobre o mapa no MwmActivity.
 */
public final class EvGpsHudController implements EvGpsManager.Listener
{
  @ColorInt
  private static final int SOC_COLOR_HIGH = 0xFF34D399;
  @ColorInt
  private static final int SOC_COLOR_MEDIUM = 0xFFFBBF24;
  @ColorInt
  private static final int SOC_COLOR_LOW = 0xFFF87171;
  @ColorInt
  private static final int SOC_COLOR_DEFAULT = 0xFFFFFFFF;

  private final Activity mActivity;
  private final EvGpsManager mManager;
  private final View mRoot;
  private final TextView mSocView;
  private final TextView mOfflineBadge;
  private final TextView mSubtitleView;
  private final TextView mAiInsightView;
  private final int mBaseMarginTop;
  private final int mBaseMarginStart;

  private boolean mSuppressed;

  public EvGpsHudController(@NonNull Activity activity, @NonNull View hudRoot)
  {
    mActivity = activity;
    mManager = EvGpsManager.getInstance(activity);
    mRoot = hudRoot;
    mSocView = hudRoot.findViewById(R.id.ev_gps_hud_soc);
    mOfflineBadge = hudRoot.findViewById(R.id.ev_gps_hud_offline);
    mSubtitleView = hudRoot.findViewById(R.id.ev_gps_hud_subtitle);
    mAiInsightView = hudRoot.findViewById(R.id.ev_gps_hud_ai_insight);

    final ViewGroup.LayoutParams lp = mRoot.getLayoutParams();
    if (lp instanceof ViewGroup.MarginLayoutParams mlp)
    {
      mBaseMarginTop = mlp.topMargin;
      mBaseMarginStart = mlp.getMarginStart();
    }
    else
    {
      mBaseMarginTop = 0;
      mBaseMarginStart = 0;
    }

    mRoot.setOnClickListener(v -> {
      final Intent intent = new Intent(mActivity, EvGpsSettingsActivity.class);
      mActivity.startActivity(intent);
    });
    mRoot.setOnLongClickListener(v -> {
      mManager.refreshAll(true);
      return true;
    });
  }

  public void onResume()
  {
    mManager.addListener(this);
    mManager.refreshAll(false);
    mManager.reRenderChargersIfNeeded();
  }

  public void onPause()
  {
    mManager.removeListener(this);
  }

  public void setSuppressed(boolean suppressed)
  {
    if (mSuppressed == suppressed)
      return;
    mSuppressed = suppressed;
    applyVisibility();
  }

  public void applyInsets(int topInset, int leftInset)
  {
    final ViewGroup.LayoutParams lp = mRoot.getLayoutParams();
    if (lp instanceof ViewGroup.MarginLayoutParams mlp)
    {
      mlp.topMargin = mBaseMarginTop + Math.max(0, topInset);
      mlp.setMarginStart(mBaseMarginStart + Math.max(0, leftInset));
      mRoot.setLayoutParams(mlp);
    }
  }

  @Override
  @MainThread
  public void onEvGpsStateChanged(@Nullable EvGpsModels.VehicleState vehicleState,
                                  @Nullable EvGpsModels.RouteEstimateResult routeEstimate,
                                  boolean isLoading,
                                  @Nullable String lastError)
  {
    applyVisibility();
    if (!mManager.getPrefs().isEnabled())
      return;

    final Double currentSoc = vehicleState != null && vehicleState.socPercent != null
        ? vehicleState.socPercent
        : (routeEstimate != null ? routeEstimate.currentSocPercent : null);

    if (currentSoc != null)
    {
      final String socText = String.format(Locale.US, "⚡ %.0f%%", currentSoc);
      mSocView.setText(socText);
      mSocView.setTextColor(colorForSoc(currentSoc));
    }
    else
    {
      mSocView.setText(isLoading ? R.string.ev_gps_hud_loading : R.string.ev_gps_hud_no_soc);
      mSocView.setTextColor(SOC_COLOR_DEFAULT);
    }

    final boolean isCacheOrOffline = (vehicleState != null && vehicleState.fromCache)
        || (routeEstimate != null && routeEstimate.fromCache)
        || (lastError != null && !lastError.isEmpty() && !isLoading);
    mOfflineBadge.setVisibility(isCacheOrOffline ? View.VISIBLE : View.GONE);

    final String subtitle = buildSubtitle(vehicleState, routeEstimate, isLoading, lastError);
    if (subtitle.isEmpty())
    {
      mSubtitleView.setVisibility(View.GONE);
    }
    else
    {
      mSubtitleView.setText(subtitle);
      mSubtitleView.setVisibility(View.VISIBLE);
    }

    final String aiText = buildAiInsightText(routeEstimate);
    if (aiText.isEmpty())
    {
      mAiInsightView.setVisibility(View.GONE);
    }
    else
    {
      mAiInsightView.setText(aiText);
      mAiInsightView.setVisibility(View.VISIBLE);
    }
  }

  @NonNull
  private static String buildAiInsightText(@Nullable EvGpsModels.RouteEstimateResult routeEstimate)
  {
    if (routeEstimate == null || routeEstimate.aiInsights == null)
      return "";
    final EvGpsModels.AiInsights insights = routeEstimate.aiInsights;
    if (!insights.roadAlerts.isEmpty())
      return "⚠ " + insights.roadAlerts.get(0);
    if (insights.summary != null && !insights.summary.isEmpty())
      return "✦ " + insights.summary;
    if (!insights.routeRecommendations.isEmpty())
      return "✦ " + insights.routeRecommendations.get(0);
    return "";
  }

  private void applyVisibility()
  {
    final boolean visible = mManager.getPrefs().isEnabled() && !mSuppressed;
    mRoot.setVisibility(visible ? View.VISIBLE : View.GONE);
  }

  @NonNull
  private String buildSubtitle(@Nullable EvGpsModels.VehicleState vehicleState,
                               @Nullable EvGpsModels.RouteEstimateResult routeEstimate,
                               boolean isLoading,
                               @Nullable String lastError)
  {
    if (routeEstimate != null)
    {
      final StringBuilder sb = new StringBuilder();
      int stopCounter = 0;
      for (EvGpsModels.StopEstimate stop : routeEstimate.stops)
      {
        if (stop.isDestination || stop.arrivalSocPercent == null)
          continue;
        stopCounter++;
        if (sb.length() > 0)
          sb.append(" · ");
        sb.append(mActivity.getString(R.string.ev_gps_hud_stop_fmt, stopCounter,
                                      Math.round(stop.arrivalSocPercent)));
        if (stopCounter >= 2)
          break;
      }

      if (routeEstimate.destinationSocPercent != null)
      {
        if (sb.length() > 0)
          sb.append(" · ");
        sb.append(mActivity.getString(R.string.ev_gps_hud_dest_fmt,
                                      Math.round(routeEstimate.destinationSocPercent)));
      }

      if (!routeEstimate.recommendedChargingStops.isEmpty())
      {
        if (sb.length() > 0)
          sb.append(" · ");
        sb.append(mActivity.getString(R.string.ev_gps_hud_rec_stops_fmt,
                                      routeEstimate.recommendedChargingStops.size()));
      }
      else if (!routeEstimate.chargers.isEmpty())
      {
        if (sb.length() > 0)
          sb.append(" · ");
        sb.append(mActivity.getString(R.string.ev_gps_hud_chargers_fmt, routeEstimate.chargers.size()));
      }

      if (sb.length() > 0)
        return sb.toString();
    }

    if (vehicleState != null && vehicleState.rangeKm != null && vehicleState.rangeKm > 0)
      return String.format(Locale.US, "%.0f km", vehicleState.rangeKm);

    if (!mManager.getPrefs().hasApiToken())
      return mActivity.getString(R.string.ev_gps_hud_tap_to_configure);
    if (isLoading)
      return mActivity.getString(R.string.ev_gps_hud_updating);
    if (lastError != null && !lastError.isEmpty())
      return mActivity.getString(R.string.ev_gps_hud_tap_to_configure);
    return "";
  }

  @ColorInt
  private static int colorForSoc(double socPercent)
  {
    if (socPercent >= 50.0)
      return SOC_COLOR_HIGH;
    if (socPercent >= 20.0)
      return SOC_COLOR_MEDIUM;
    return SOC_COLOR_LOW;
  }
}
