package app.organicmaps.evgps;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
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

  private static final long CHANGE_CARD_AUTO_DISMISS_MS = 14_000L;

  private final Activity mActivity;
  private final EvGpsManager mManager;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final View mRoot;
  private final View mBadgeView;
  private final TextView mSocView;
  private final TextView mOfflineBadge;
  private final TextView mSubtitleView;
  private final TextView mAiInsightView;
  private final TextView mAiRefreshBtn;
  private final View mChangeCard;
  private final TextView mChangeTitleView;
  private final TextView mChangeReasonView;
  private final int mBaseMarginTop;
  private final int mBaseMarginStart;
  private final Runnable mDismissChangeCard = this::dismissChangeCard;

  private boolean mSuppressed;

  public EvGpsHudController(@NonNull Activity activity, @NonNull View hudRoot)
  {
    mActivity = activity;
    mManager = EvGpsManager.getInstance(activity);
    mRoot = hudRoot;
    mBadgeView = hudRoot.findViewById(R.id.ev_gps_hud_badge);
    mSocView = hudRoot.findViewById(R.id.ev_gps_hud_soc);
    mOfflineBadge = hudRoot.findViewById(R.id.ev_gps_hud_offline);
    mSubtitleView = hudRoot.findViewById(R.id.ev_gps_hud_subtitle);
    mAiInsightView = hudRoot.findViewById(R.id.ev_gps_hud_ai_insight);
    mAiRefreshBtn = hudRoot.findViewById(R.id.ev_gps_btn_ai_refresh);
    mChangeCard = hudRoot.findViewById(R.id.ev_gps_change_card);
    mChangeTitleView = hudRoot.findViewById(R.id.ev_gps_change_title);
    mChangeReasonView = hudRoot.findViewById(R.id.ev_gps_change_reason);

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

    final View clickTarget = mBadgeView != null ? mBadgeView : mRoot;
    clickTarget.setOnClickListener(v -> {
      final Intent intent = new Intent(mActivity, EvGpsSettingsActivity.class);
      mActivity.startActivity(intent);
    });
    clickTarget.setOnLongClickListener(v -> {
      mManager.refreshAll(true);
      return true;
    });
    if (mChangeCard != null)
      mChangeCard.setOnClickListener(v -> dismissChangeCard());
    if (mAiRefreshBtn != null)
    {
      mAiRefreshBtn.setOnClickListener(v -> {
        if (mManager.requestFreshAiResearch())
        {
          showChangeCard(
              R.drawable.ev_gps_change_card_pos_bg,
              mActivity.getString(R.string.ev_gps_ai_refreshing_title),
              0xFFC4B5FD,
              mActivity.getString(R.string.ev_gps_ai_refreshing_body),
              28_000L);
        }
      });
    }
  }

  public void onResume()
  {
    mManager.addListener(this);
    mManager.setForegroundActive(true);
    mManager.refreshAll(false);
    mManager.reRenderChargersIfNeeded();
  }

  public void onPause()
  {
    mHandler.removeCallbacks(mDismissChangeCard);
    mManager.setForegroundActive(false);
    mManager.removeListener(this);
  }

  @Override
  @MainThread
  public void onEstimateChanged(@NonNull EvGpsModels.EstimateChangeEvent event)
  {
    showChangeCard(
        event.isNegative ? R.drawable.ev_gps_change_card_neg_bg : R.drawable.ev_gps_change_card_pos_bg,
        event.title,
        event.isNegative ? 0xFFFCD34D : 0xFF34D399,
        event.reason,
        CHANGE_CARD_AUTO_DISMISS_MS);
  }

  private void showChangeCard(int bgResId, @NonNull String title, @ColorInt int titleColor,
                              @NonNull String reason, long autoDismissMs)
  {
    if (mChangeCard == null || !mManager.getPrefs().isEnabled() || mSuppressed)
      return;
    mHandler.removeCallbacks(mDismissChangeCard);
    mChangeCard.setBackgroundResource(bgResId);
    mChangeTitleView.setText(title);
    mChangeTitleView.setTextColor(titleColor);
    mChangeReasonView.setText(reason);
    mChangeCard.setAlpha(0f);
    mChangeCard.setVisibility(View.VISIBLE);
    mChangeCard.animate().alpha(1f).setDuration(220L).start();
    mHandler.postDelayed(mDismissChangeCard, autoDismissMs);
  }

  private void dismissChangeCard()
  {
    mHandler.removeCallbacks(mDismissChangeCard);
    if (mChangeCard == null || mChangeCard.getVisibility() != View.VISIBLE)
      return;
    mChangeCard.animate().alpha(0f).setDuration(180L).withEndAction(() -> {
      mChangeCard.setVisibility(View.GONE);
      mChangeCard.setAlpha(1f);
    }).start();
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

    if (mAiRefreshBtn != null)
    {
      final boolean showAiBtn = routeEstimate != null || mManager.hasActiveRoute();
      mAiRefreshBtn.setVisibility(showAiBtn ? View.VISIBLE : View.GONE);
      final boolean aiBusy = mManager.isAiRefreshing();
      mAiRefreshBtn.setEnabled(!aiBusy);
      mAiRefreshBtn.setText(aiBusy ? "…" : "✦");
      mAiRefreshBtn.setAlpha(aiBusy ? 0.65f : 1.0f);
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
