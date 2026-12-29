package app.organicmaps.evgps;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Modelos de dados e parsers resilientes (org.json) para as respostas de
 * GET /api/vehicle e POST /api/route/estimate.
 */
public final class EvGpsModels
{
  private EvGpsModels() {}

  public static final class VehicleState
  {
    @Nullable
    public final Double socPercent;
    @Nullable
    public final Double rangeKm;
    public final boolean isCharging;
    @Nullable
    public final Double batteryKwh;
    @Nullable
    public final Double odometerKm;
    @Nullable
    public final String modelName;
    @Nullable
    public final String updatedAt;
    @NonNull
    public final String rawJson;
    public final boolean fromCache;
    public final long cacheTimestampMs;
    @Nullable
    public final String offlineWarning;

    public VehicleState(@Nullable Double socPercent, @Nullable Double rangeKm, boolean isCharging,
                        @Nullable Double batteryKwh, @Nullable Double odometerKm, @Nullable String modelName,
                        @Nullable String updatedAt, @NonNull String rawJson, boolean fromCache,
                        long cacheTimestampMs, @Nullable String offlineWarning)
    {
      this.socPercent = socPercent;
      this.rangeKm = rangeKm;
      this.isCharging = isCharging;
      this.batteryKwh = batteryKwh;
      this.odometerKm = odometerKm;
      this.modelName = modelName;
      this.updatedAt = updatedAt;
      this.rawJson = rawJson;
      this.fromCache = fromCache;
      this.cacheTimestampMs = cacheTimestampMs;
      this.offlineWarning = offlineWarning;
    }

    @NonNull
    public VehicleState withCacheState(boolean fromCache, long cacheTimestampMs, @Nullable String offlineWarning)
    {
      return new VehicleState(socPercent, rangeKm, isCharging, batteryKwh, odometerKm, modelName, updatedAt, rawJson,
                              fromCache, cacheTimestampMs, offlineWarning);
    }
  }

  public static final class StopEstimate
  {
    public final int index;
    @NonNull
    public final String label;
    public final double lat;
    public final double lon;
    @Nullable
    public final Double arrivalSocPercent;
    @Nullable
    public final Double departureSocPercent;
    @Nullable
    public final Double distanceFromStartKm;
    @Nullable
    public final Integer recommendedChargeMinutes;
    public final boolean isDestination;
    public final double weatherFactor;
    public final double windFactor;
    public final double tempFactor;
    public final double precipFactor;
    @Nullable
    public final String weatherSummary;
    public final double elevationDeltaM;

    public StopEstimate(int index, @NonNull String label, double lat, double lon, @Nullable Double arrivalSocPercent,
                        @Nullable Double departureSocPercent, @Nullable Double distanceFromStartKm,
                        @Nullable Integer recommendedChargeMinutes, boolean isDestination,
                        double weatherFactor, double windFactor, double tempFactor, double precipFactor,
                        @Nullable String weatherSummary, double elevationDeltaM)
    {
      this.index = index;
      this.label = label;
      this.lat = lat;
      this.lon = lon;
      this.arrivalSocPercent = arrivalSocPercent;
      this.departureSocPercent = departureSocPercent;
      this.distanceFromStartKm = distanceFromStartKm;
      this.recommendedChargeMinutes = recommendedChargeMinutes;
      this.isDestination = isDestination;
      this.weatherFactor = weatherFactor;
      this.windFactor = windFactor;
      this.tempFactor = tempFactor;
      this.precipFactor = precipFactor;
      this.weatherSummary = weatherSummary;
      this.elevationDeltaM = elevationDeltaM;
    }
  }

  public static final class ChargerInfo
  {
    @NonNull
    public final String id;
    @NonNull
    public final String name;
    public final double lat;
    public final double lon;
    @Nullable
    public final Double powerKw;
    @Nullable
    public final String operator;
    @Nullable
    public final String connectors;
    @Nullable
    public final Double distanceFromRouteKm;
    @Nullable
    public final String status;
    @Nullable
    public final String address;

    public ChargerInfo(@NonNull String id, @NonNull String name, double lat, double lon, @Nullable Double powerKw,
                       @Nullable String operator, @Nullable String connectors, @Nullable Double distanceFromRouteKm,
                       @Nullable String status, @Nullable String address)
    {
      this.id = id;
      this.name = name;
      this.lat = lat;
      this.lon = lon;
      this.powerKw = powerKw;
      this.operator = operator;
      this.connectors = connectors;
      this.distanceFromRouteKm = distanceFromRouteKm;
      this.status = status;
      this.address = address;
    }
  }

  public static final class RecommendedChargingStop
  {
    @NonNull
    public final String chargerId;
    @NonNull
    public final String name;
    public final double lat;
    public final double lon;
    @Nullable
    public final Double powerKw;
    @Nullable
    public final String connectors;
    @Nullable
    public final Double distanceFromStartKm;
    @Nullable
    public final Double distanceFromRouteKm;
    @Nullable
    public final Double arrivalSocPercent;
    @Nullable
    public final Double targetSocPercent;
    @Nullable
    public final Integer estimatedChargeMinutes;

    public RecommendedChargingStop(@NonNull String chargerId, @NonNull String name, double lat, double lon,
                                   @Nullable Double powerKw, @Nullable String connectors,
                                   @Nullable Double distanceFromStartKm, @Nullable Double distanceFromRouteKm,
                                   @Nullable Double arrivalSocPercent, @Nullable Double targetSocPercent,
                                   @Nullable Integer estimatedChargeMinutes)
    {
      this.chargerId = chargerId;
      this.name = name;
      this.lat = lat;
      this.lon = lon;
      this.powerKw = powerKw;
      this.connectors = connectors;
      this.distanceFromStartKm = distanceFromStartKm;
      this.distanceFromRouteKm = distanceFromRouteKm;
      this.arrivalSocPercent = arrivalSocPercent;
      this.targetSocPercent = targetSocPercent;
      this.estimatedChargeMinutes = estimatedChargeMinutes;
    }
  }

  public static final class EstimateChangeEvent
  {
    public final double deltaSocPercent;
    public final double newDestinationSocPercent;
    @NonNull
    public final String title;
    @NonNull
    public final String reason;
    public final long timestampMs;
    public final boolean isNegative;

    public EstimateChangeEvent(double deltaSocPercent, double newDestinationSocPercent,
                               @NonNull String title, @NonNull String reason,
                               long timestampMs, boolean isNegative)
    {
      this.deltaSocPercent = deltaSocPercent;
      this.newDestinationSocPercent = newDestinationSocPercent;
      this.title = title;
      this.reason = reason;
      this.timestampMs = timestampMs;
      this.isNegative = isNegative;
    }
  }

  public static final class RouteEstimateResult
  {
    @Nullable
    public final Double currentSocPercent;
    @Nullable
    public final Double destinationSocPercent;
    @Nullable
    public final String destinationName;
    @Nullable
    public final String destinationWeatherSummary;
    public final double destinationWeatherFactor;
    public final double destinationWindFactor;
    public final double destinationTempFactor;
    public final double destinationPrecipFactor;
    public final double destinationElevationDeltaM;
    public final double weatherImpactSocPercent;
    @Nullable
    public final Double totalDistanceKm;
    @Nullable
    public final Double estimatedConsumptionKwh;
    @NonNull
    public final List<StopEstimate> stops;
    @NonNull
    public final List<ChargerInfo> chargers;
    @NonNull
    public final List<RecommendedChargingStop> recommendedChargingStops;
    @Nullable
    public final AiInsights aiInsights;
    @NonNull
    public final String rawJson;
    public final boolean fromCache;
    public final long cacheTimestampMs;
    @Nullable
    public final String offlineWarning;

    public RouteEstimateResult(@Nullable Double currentSocPercent, @Nullable Double destinationSocPercent,
                               @Nullable String destinationName, @Nullable String destinationWeatherSummary,
                               double destinationWeatherFactor, double destinationWindFactor,
                               double destinationTempFactor, double destinationPrecipFactor,
                               double destinationElevationDeltaM, double weatherImpactSocPercent,
                               @Nullable Double totalDistanceKm, @Nullable Double estimatedConsumptionKwh,
                               @NonNull List<StopEstimate> stops, @NonNull List<ChargerInfo> chargers,
                               @NonNull List<RecommendedChargingStop> recommendedChargingStops,
                               @Nullable AiInsights aiInsights, @NonNull String rawJson, boolean fromCache,
                               long cacheTimestampMs, @Nullable String offlineWarning)
    {
      this.currentSocPercent = currentSocPercent;
      this.destinationSocPercent = destinationSocPercent;
      this.destinationName = destinationName;
      this.destinationWeatherSummary = destinationWeatherSummary;
      this.destinationWeatherFactor = destinationWeatherFactor;
      this.destinationWindFactor = destinationWindFactor;
      this.destinationTempFactor = destinationTempFactor;
      this.destinationPrecipFactor = destinationPrecipFactor;
      this.destinationElevationDeltaM = destinationElevationDeltaM;
      this.weatherImpactSocPercent = weatherImpactSocPercent;
      this.totalDistanceKm = totalDistanceKm;
      this.estimatedConsumptionKwh = estimatedConsumptionKwh;
      this.stops = Collections.unmodifiableList(new ArrayList<>(stops));
      this.chargers = Collections.unmodifiableList(new ArrayList<>(chargers));
      this.recommendedChargingStops = Collections.unmodifiableList(new ArrayList<>(recommendedChargingStops));
      this.aiInsights = aiInsights;
      this.rawJson = rawJson;
      this.fromCache = fromCache;
      this.cacheTimestampMs = cacheTimestampMs;
      this.offlineWarning = offlineWarning;
    }

    @NonNull
    public RouteEstimateResult withCacheState(boolean fromCache, long cacheTimestampMs,
                                              @Nullable String offlineWarning)
    {
      return new RouteEstimateResult(currentSocPercent, destinationSocPercent, destinationName,
                                     destinationWeatherSummary, destinationWeatherFactor, destinationWindFactor,
                                     destinationTempFactor, destinationPrecipFactor, destinationElevationDeltaM,
                                     weatherImpactSocPercent, totalDistanceKm, estimatedConsumptionKwh, stops,
                                     chargers, recommendedChargingStops, aiInsights, rawJson, fromCache,
                                     cacheTimestampMs, offlineWarning);
    }

    @NonNull
    public RouteEstimateResult withAiInsights(@Nullable AiInsights newInsights)
    {
      return new RouteEstimateResult(currentSocPercent, destinationSocPercent, destinationName,
                                     destinationWeatherSummary, destinationWeatherFactor, destinationWindFactor,
                                     destinationTempFactor, destinationPrecipFactor, destinationElevationDeltaM,
                                     weatherImpactSocPercent, totalDistanceKm, estimatedConsumptionKwh, stops,
                                     chargers, recommendedChargingStops, newInsights, rawJson, fromCache,
                                     cacheTimestampMs, offlineWarning);
    }
  }

  public static final class AiInsights
  {
    @Nullable
    public final String summary;
    @NonNull
    public final List<String> roadAlerts;
    @NonNull
    public final List<String> routeRecommendations;

    public AiInsights(@Nullable String summary, @NonNull List<String> roadAlerts,
                      @NonNull List<String> routeRecommendations)
    {
      this.summary = summary;
      this.roadAlerts = Collections.unmodifiableList(new ArrayList<>(roadAlerts));
      this.routeRecommendations = Collections.unmodifiableList(new ArrayList<>(routeRecommendations));
    }

    public boolean hasContent()
    {
      return (summary != null && !summary.isEmpty())
          || !roadAlerts.isEmpty()
          || !routeRecommendations.isEmpty();
    }
  }

  @NonNull
  public static VehicleState parseVehicle(@NonNull String rawJson, boolean fromCache, long cacheTimestampMs,
                                          @Nullable String offlineWarning) throws JSONException
  {
    final JSONObject root = new JSONObject(rawJson);
    final JSONObject obj = optNestedObject(root, "vehicle", "data", "state");

    final Double soc = optDouble(obj, "current_soc_percent", "soc_percent", "soc", "battery_percent",
                                 "battery_level", "socPercent", "batteryPercent");
    final Double rangeKm = optDouble(obj, "range_km", "estimated_range_km", "ev_range_km", "rangeKm");
    final boolean isCharging = optBoolean(obj, "is_charging", "charging", "isCharging");
    final Double batteryKwh = optDouble(obj, "battery_kwh", "battery_capacity_kwh", "usable_kwh", "batteryKwh");
    final Double odometerKm = optDouble(obj, "odometer_km", "odometer", "mileage_km", "odometerKm");
    final String modelName = optString(obj, "model", "name", "vehicle_name", "model_name", "modelName");
    final String updatedAt = optString(obj, "updated_at", "timestamp", "last_updated", "updatedAt");

    return new VehicleState(soc, rangeKm, isCharging, batteryKwh, odometerKm, modelName, updatedAt, rawJson, fromCache,
                            cacheTimestampMs, offlineWarning);
  }

  @NonNull
  public static RouteEstimateResult parseRouteEstimate(@NonNull String rawJson, boolean fromCache,
                                                       long cacheTimestampMs, @Nullable String offlineWarning)
      throws JSONException
  {
    final JSONObject root = new JSONObject(rawJson);
    final JSONObject summary = optNestedObject(root, "estimate", "summary", "data");

    final Double currentSoc = optDouble(summary, "current_soc_percent", "start_soc_percent", "soc_percent",
                                        "current_soc", "start_soc", "currentSocPercent");
    Double destinationSoc = optDouble(summary, "destination_soc_percent", "arrival_soc_percent", "final_soc_percent",
                                      "destination_soc", "arrival_soc", "end_soc_percent", "destinationSocPercent");
    final JSONObject destObj = root.optJSONObject("destination");
    if (destinationSoc == null && destObj != null)
      destinationSoc = optDouble(destObj, "estimated_soc_percent", "arrival_soc_percent", "soc_percent", "arrival_soc",
                                 "soc", "final_soc");
    final String destName = destObj != null ? optString(destObj, "name", "label", "title") : null;
    final String destWeatherSummary = destObj != null ? optString(destObj, "weather_summary") : null;
    final double destWeatherFactor = destObj != null ? optDoubleOrDefault(destObj, 1.0, "weather_factor") : 1.0;
    final double destWindFactor = destObj != null ? optDoubleOrDefault(destObj, 1.0, "wind_factor") : 1.0;
    final double destTempFactor = destObj != null ? optDoubleOrDefault(destObj, 1.0, "temp_factor") : 1.0;
    final double destPrecipFactor = destObj != null ? optDoubleOrDefault(destObj, 1.0, "precip_factor") : 1.0;
    final double destElevDelta = destObj != null ? optDoubleOrDefault(destObj, 0.0, "elevation_delta_m") : 0.0;
    final double weatherImpactSoc = optDoubleOrDefault(summary, 0.0, "weather_impact_soc_percent");

    final Double totalDistanceKm = optDouble(summary, "total_distance_km", "distance_km", "totalDistanceKm");
    final Double consumptionKwh = optDouble(summary, "estimated_consumption_kwh", "consumption_kwh", "energy_kwh",
                                            "estimatedConsumptionKwh");

    final List<StopEstimate> stops = new ArrayList<>();
    final JSONArray stopsArray = optArray(root, "stops", "waypoints", "intermediates", "stop_estimates");
    if (stopsArray != null)
    {
      for (int i = 0; i < stopsArray.length(); i++)
      {
        final JSONObject s = stopsArray.optJSONObject(i);
        if (s == null)
          continue;
        final double lat = optCoordinate(s, "lat", "latitude");
        final double lon = optCoordinate(s, "lon", "lng", "longitude");
        final String label = optStringOrDefault(s, "P" + (i + 1), "label", "name", "title", "stop_name");
        final Double arrivalSoc = optDouble(s, "arrival_soc_percent", "estimated_soc_percent", "soc_percent",
                                            "arrival_soc", "soc", "arrivalSocPercent");
        final Double departureSoc = optDouble(s, "departure_soc_percent", "departure_soc", "target_soc_percent",
                                              "departureSocPercent");
        final Double distFromStart = optDouble(s, "distance_from_start_km", "distance_km", "cumulative_km");
        final Integer chargeMin = optInt(s, "recommended_charge_min", "charge_minutes", "charging_minutes");
        final boolean isDest = optBoolean(s, "is_destination", "destination", "isDestination")
            || "destination".equalsIgnoreCase(optString(s, "type", "kind", "role"));
        final double wFactor = optDoubleOrDefault(s, 1.0, "weather_factor");
        final double wiFactor = optDoubleOrDefault(s, 1.0, "wind_factor");
        final double tFactor = optDoubleOrDefault(s, 1.0, "temp_factor");
        final double pFactor = optDoubleOrDefault(s, 1.0, "precip_factor");
        final String wSummary = optString(s, "weather_summary");
        final double elevDelta = optDoubleOrDefault(s, 0.0, "elevation_delta_m");
        stops.add(new StopEstimate(i, label, lat, lon, arrivalSoc, departureSoc, distFromStart, chargeMin, isDest,
                                   wFactor, wiFactor, tFactor, pFactor, wSummary, elevDelta));
        if (isDest && destinationSoc == null && arrivalSoc != null)
          destinationSoc = arrivalSoc;
      }
    }

    final List<ChargerInfo> chargers = new ArrayList<>();
    final JSONArray chargersArray = optArray(root, "chargers", "charging_stations", "stations", "ev_chargers");
    if (chargersArray != null)
    {
      for (int i = 0; i < chargersArray.length(); i++)
      {
        final JSONObject c = chargersArray.optJSONObject(i);
        if (c == null)
          continue;
        final Double lat = optDouble(c, "lat", "latitude");
        final Double lon = optDouble(c, "lon", "lng", "longitude");
        if (lat == null || lon == null || (lat == 0.0 && lon == 0.0))
          continue;
        final String id = optStringOrDefault(c, "charger-" + i, "id", "station_id", "ocm_id", "uuid");
        final String name = optStringOrDefault(c, "Eletroposto " + (i + 1), "name", "title", "station_name");
        final Double powerKw = optDouble(c, "power_kw", "max_power_kw", "kw", "powerKw");
        final String operator = optString(c, "operator", "network", "operator_name", "provider");
        final String connectors = extractConnectors(c);
        final Double distKm = optDouble(c, "distance_from_route_km", "distance_km", "detour_km", "offset_km");
        final String status = optString(c, "status", "availability", "operational_status");
        final String address = optString(c, "address", "location_address", "vicinity");
        chargers.add(new ChargerInfo(id, name, lat, lon, powerKw, operator, connectors, distKm, status, address));
      }
    }

    final List<RecommendedChargingStop> recommendedStops = new ArrayList<>();
    final JSONArray recArray = optArray(root, "recommended_charging_stops");
    if (recArray != null)
    {
      for (int i = 0; i < recArray.length(); i++)
      {
        final JSONObject r = recArray.optJSONObject(i);
        if (r == null)
          continue;
        final Double lat = optDouble(r, "latitude", "lat");
        final Double lon = optDouble(r, "longitude", "lon", "lng");
        if (lat == null || lon == null || (lat == 0.0 && lon == 0.0))
          continue;
        final String id = optStringOrDefault(r, "rec-" + i, "charger_id", "id");
        final String name = optStringOrDefault(r, "Recarga " + (i + 1), "name", "title");
        final Double powerKw = optDouble(r, "power_kw", "max_power_kw");
        final String connectors = extractConnectors(r);
        final Double distStart = optDouble(r, "distance_from_start_km");
        final Double distRoute = optDouble(r, "distance_from_route_km");
        final Double arrSoc = optDouble(r, "arrival_soc_percent");
        final Double targetSoc = optDouble(r, "target_soc_percent");
        final Integer chargeMin = optInt(r, "estimated_charge_minutes");
        recommendedStops.add(new RecommendedChargingStop(id, name, lat, lon, powerKw, connectors, distStart,
                                                         distRoute, arrSoc, targetSoc, chargeMin));
      }
    }

    final AiInsights aiInsights = parseAiInsights(root.optJSONObject("ai_insights"));

    return new RouteEstimateResult(currentSoc, destinationSoc, destName, destWeatherSummary, destWeatherFactor,
                                   destWindFactor, destTempFactor, destPrecipFactor, destElevDelta, weatherImpactSoc,
                                   totalDistanceKm, consumptionKwh, stops, chargers, recommendedStops, aiInsights,
                                   rawJson, fromCache, cacheTimestampMs, offlineWarning);
  }

  @NonNull
  public static List<ChargerInfo> parseChargersList(@NonNull String rawJson) throws JSONException
  {
    final JSONObject root = new JSONObject(rawJson);
    final List<ChargerInfo> chargers = new ArrayList<>();
    final JSONArray chargersArray = optArray(root, "chargers", "charging_stations", "stations", "ev_chargers");
    if (chargersArray == null)
      return chargers;
    for (int i = 0; i < chargersArray.length(); i++)
    {
      final JSONObject c = chargersArray.optJSONObject(i);
      if (c == null)
        continue;
      final Double lat = optDouble(c, "lat", "latitude");
      final Double lon = optDouble(c, "lon", "lng", "longitude");
      if (lat == null || lon == null || (lat == 0.0 && lon == 0.0))
        continue;
      final String id = optStringOrDefault(c, "charger-" + i, "id", "station_id", "ocm_id", "uuid");
      final String name = optStringOrDefault(c, "Eletroposto " + (i + 1), "name", "title", "station_name");
      final Double powerKw = optDouble(c, "power_kw", "max_power_kw", "kw", "powerKw");
      final String operator = optString(c, "operator", "network", "operator_name", "provider");
      final String connectors = extractConnectors(c);
      final Double distKm = optDouble(c, "distance_from_route_km", "distance_km", "detour_km", "offset_km");
      final String status = optString(c, "status", "availability", "operational_status");
      final String address = optString(c, "address", "location_address", "vicinity");
      chargers.add(new ChargerInfo(id, name, lat, lon, powerKw, operator, connectors, distKm, status, address));
    }
    return chargers;
  }

  @Nullable
  private static AiInsights parseAiInsights(@Nullable JSONObject obj)
  {
    if (obj == null)
      return null;
    final String summary = optString(obj, "summary");
    final List<String> alerts = optStringList(obj.optJSONArray("road_alerts"));
    final List<String> recommendations = optStringList(obj.optJSONArray("route_recommendations"));
    final AiInsights insights = new AiInsights(summary, alerts, recommendations);
    return insights.hasContent() ? insights : null;
  }

  @NonNull
  private static List<String> optStringList(@Nullable JSONArray arr)
  {
    if (arr == null || arr.length() == 0)
      return Collections.emptyList();
    final List<String> list = new ArrayList<>();
    for (int i = 0; i < arr.length(); i++)
    {
      if (arr.isNull(i))
        continue;
      final String value = arr.optString(i, "").trim();
      if (!value.isEmpty())
        list.add(value);
    }
    return list;
  }

  @NonNull
  private static JSONObject optNestedObject(@NonNull JSONObject root, @NonNull String... keys)
  {
    for (String key : keys)
    {
      final JSONObject nested = root.optJSONObject(key);
      if (nested != null)
        return nested;
    }
    return root;
  }

  @Nullable
  private static JSONArray optArray(@NonNull JSONObject root, @NonNull String... keys)
  {
    for (String key : keys)
    {
      final JSONArray array = root.optJSONArray(key);
      if (array != null)
        return array;
    }
    return null;
  }

  @Nullable
  private static Double optDouble(@NonNull JSONObject obj, @NonNull String... keys)
  {
    for (String key : keys)
    {
      if (obj.has(key) && !obj.isNull(key))
      {
        final Object value = obj.opt(key);
        if (value instanceof Number number)
        {
          final double d = number.doubleValue();
          if (!Double.isNaN(d) && !Double.isInfinite(d))
            return d;
        }
        else if (value instanceof String s)
        {
          try
          {
            final double d = Double.parseDouble(s.trim());
            if (!Double.isNaN(d) && !Double.isInfinite(d))
              return d;
          }
          catch (NumberFormatException ignored)
          {}
        }
      }
    }
    return null;
  }

  private static double optCoordinate(@NonNull JSONObject obj, @NonNull String... keys)
  {
    final Double value = optDouble(obj, keys);
    return value == null ? 0.0 : value;
  }

  private static double optDoubleOrDefault(@NonNull JSONObject obj, double fallback, @NonNull String... keys)
  {
    final Double value = optDouble(obj, keys);
    return value == null ? fallback : value;
  }

  @Nullable
  private static Integer optInt(@NonNull JSONObject obj, @NonNull String... keys)
  {
    final Double d = optDouble(obj, keys);
    return d == null ? null : (int) Math.round(d);
  }

  private static boolean optBoolean(@NonNull JSONObject obj, @NonNull String... keys)
  {
    for (String key : keys)
    {
      if (obj.has(key) && !obj.isNull(key))
      {
        final Object value = obj.opt(key);
        if (value instanceof Boolean b)
          return b;
        if (value instanceof Number n)
          return n.intValue() != 0;
        if (value instanceof String s)
          return "true".equalsIgnoreCase(s.trim()) || "1".equals(s.trim());
      }
    }
    return false;
  }

  @Nullable
  private static String optString(@NonNull JSONObject obj, @NonNull String... keys)
  {
    for (String key : keys)
    {
      if (obj.has(key) && !obj.isNull(key))
      {
        final String s = obj.optString(key, "").trim();
        if (!s.isEmpty())
          return s;
      }
    }
    return null;
  }

  @NonNull
  private static String optStringOrDefault(@NonNull JSONObject obj, @NonNull String fallback, @NonNull String... keys)
  {
    final String value = optString(obj, keys);
    return value == null ? fallback : value;
  }

  @Nullable
  private static String extractConnectors(@NonNull JSONObject charger)
  {
    final JSONArray arr = charger.optJSONArray("connectors");
    if (arr != null && arr.length() > 0)
    {
      final StringBuilder sb = new StringBuilder();
      for (int i = 0; i < arr.length(); i++)
      {
        final Object item = arr.opt(i);
        final String text;
        if (item instanceof JSONObject obj)
          text = optString(obj, "type", "standard", "name");
        else if (item != null)
          text = item.toString().trim();
        else
          text = null;
        if (text != null && !text.isEmpty())
        {
          if (sb.length() > 0)
            sb.append(", ");
          sb.append(text);
        }
      }
      if (sb.length() > 0)
        return sb.toString();
    }
    return optString(charger, "connectors", "connector_type", "plug_type", "connector");
  }
}
