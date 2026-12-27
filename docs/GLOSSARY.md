# Organic Maps glossary

**Organic Maps (OM)** is an offline maps app built on **OpenStreetMap (OSM)**, a community-maintained geographic database.
Prefer OpenStreetMap in user-facing text. OSM is fine in short Android release notes.

Use these terms in code, comments, documentation and discussions. Name the platform in reports.
This glossary uses **bold** for terms, quotes for [UI labels](../data/strings/strings.txt) and `code` for identifiers.

- [Places and edits](#places-and-edits) · [Bookmarks and tracks](#bookmarks-and-tracks)
- [Routing and navigation](#routing-and-navigation) · [Location and direction](#location-and-direction)
- [Map features and search](#map-features-and-search) · [Map downloads and terrain](#map-downloads-and-terrain)
- [Settings and rendering](#settings-and-rendering) · [Code and contributions](#code-and-contributions)

## Places and edits

- **Place** — any location. A **point of interest (POI)** is a place such as a café, mapped as a point or an area.
- **Place page (PP)** — details of the [selection](../libs/map/place_page_info.hpp), including places, bookmarks, tracks, route points or “My Position”.
  The compact panel is the **place page preview**.
- **Track Place Page (TPP)** — details of a [selected track](../iphone/Maps/UI/PlacePage/PlacePageBuilder.swift), including a saved recording.
- **Recorded Track Place Page (RTPP)** — the [live panel](../iphone/Maps/UI/PlacePage/PlacePageLayout/Layouts/PlacePageTrackRecordingLayout.swift) for a recording in progress.
- **Pin** or **marker** — a visible symbol. A [user mark](../libs/map/user_mark.hpp) can represent a bookmark, search result, route point or warning.
- On Android, “Edit Bookmark” changes your saved place. “Edit Place” changes the underlying map feature in the [OSM editor](../libs/editor/osm_editor.hpp).
- **Changeset** — a group of local edits uploaded to OpenStreetMap.
  An **OSM note** reports a map problem separately. A **bookmark description** belongs to your saved place.

## Bookmarks and tracks

- **List** (folder, group) — a collection in “Bookmarks and Tracks”.
  The bookmark manager calls a list a **category** ([`BookmarkCategory`](../libs/map/bookmark.hpp), [`kml::CategoryData`](../libs/kml/types.hpp)).
- **Bookmark** (favorite) — a saved point.
- **Area** ([`kml::AreaData`](../libs/kml/area_data.hpp)) — one or more polygons. Use **saved area** for an area in a list.
- **Track** — a path defined by ordered points, possibly with gaps between sections. Tracks can be recorded or imported.
- **Relation track** — a [temporary track](../libs/map/relation_track.hpp) built from a selected OSM route relation, such as a hiking or bus route.
- **Track recording** — “Record Track” starts the [recorder](../libs/map/gps_tracker.hpp), which collects location fixes independently of navigation.
- **Track statistics** include distance and ascent. [Track duration](../libs/map/track_statistics.hpp) comes from timestamps.
  **Estimated travel time** comes from route planning.
- “Hide” (Android) or “Hide from map” (iOS) hides a list's contents on the map without deleting them.
  On iOS, “Recover” restores a list from [“Recently Deleted Lists”](../libs/map/bookmark_manager.hpp) before permanent deletion.
- The [bookmark manager](../libs/map/bookmark_manager.cpp) stores lists in **KML** (Keyhole Markup Language). **KMZ** is a zipped KML archive.
  **Backup** preserves a recovery copy. **Sync** reconciles changes between copies.

| [GPX imports](../libs/kml/serdes_gpx.cpp) (GPS Exchange Format) | Organic Maps result |
| --- | --- |
| Waypoint `<wpt>` | Bookmark |
| Track `<trk>` | Track |
| Route `<rte>` | Track through the route points |
| Named intermediate route point `<rtept>` | Track stop |

## Routing and navigation

- **Route planning** sets the **itinerary**, an ordered list of **route points**.
  In A → B → C, A is the start (origin), B an intermediate stop (“Add Stop”) and C the finish (destination).
- **Saved route** (planned) — a route you can [reopen in the planner](https://github.com/organicmaps/organicmaps/issues/13524) with its itinerary, profile and routing options.
  Ideally, another OM user could restore a shared copy too.
  Today, [`RoutingManager::SaveRoute`](../libs/map/routing_manager.cpp) saves the calculated path as a track. Opening it does not restore the itinerary in the planner.
- **Route recovery** — [`SaveRoutePoints`](../libs/map/routing_manager.cpp) stores points to resume a trip after a restart.
- **Checkpoints** — [positions passed to the router](../libs/routing/checkpoints.hpp), including both endpoints.
  A **leg** (`subroute`) joins consecutive checkpoints. A → B → C has two legs.
- **Intermediate stop** — a route point between start and finish. A [**track stop**](../libs/kml/types.hpp) is a point stored with a track.
- **Transit stop** — a place to board or leave public transport (PT).
- **Routing** calculates a **route** through the checkpoints. Each leg can contain many directed [road segments](../libs/routing/segment.hpp).
- **Routing profile** — travel mode. [Qt](../qt/routing_settings_dialog.cpp) maps “Driving” to `Vehicle`, “Walking” to `Pedestrian`, “Cycling” to `Bicycle` and “Public transport” to `Transit` in [`RouterType`](../libs/routing/router.hpp).
  “Ruler” measures straight lines.
- “Routing options” (`RoutingOptions`) include “Avoid tolls”. “Route optimization” can reorder intermediate stops.
  [`RoutingSettings`](../libs/routing/routing_settings.hpp) controls matching and rerouting.
- **Alternative route** — another path for the same request. [Distance-biased routing](../libs/routing/routing_options.hpp) favors shorter paths on reasonably fast roads. Slower roads keep their normal cost.
- **Weight** — [routing cost](../libs/routing/edge_estimator.hpp), including penalties that may leave travel time unchanged.
- **ETA** (estimated time of arrival) — when you expect to arrive (14:30). **Time remaining** is a duration (20 minutes).
  Routing code also uses `ETA` for estimated travel time in seconds, as in [`EdgeEstimator::Purpose::ETA`](../libs/routing/edge_estimator.hpp).
- **Route preview** shows the planned trip. **Navigation** follows it. **Guidance** includes turn and lane instructions.
  **Rerouting** recalculates the route during navigation.
- **Track navigation** — on mobile, “Navigate” opens a track session in preview. “Start” requests navigation.
  The [track router](../libs/routing/track_router.hpp) draws a straight **approach** to the **entry** (where you join the track) and follows the connected section.
  Qt's [“Route Along Track”](../qt/draw_widget.cpp) sets a guide for debug routing.
- **Route relation** — an OSM object grouping the paths, roads or stops of a mapped route.

The camera can follow “My Position” (the user's location) independently of navigation.
For session state, see [`RoutingManager`](../libs/map/routing_manager.hpp) (`IsRoutingActive()`, `IsFollowingTrack()`, `IsRoutingFollowing()`).

## Location and direction

- **Location fix** — measured position. A [matched position](../libs/map/routing_manager.cpp) is projected onto a route or road.
  An **extrapolated position** is an estimate between fixes.
- **Course** — direction of travel (`GpsInfo::m_bearing`, degrees). **Heading** — device orientation ([`CompassInfo::m_bearing`](../libs/platform/location.hpp), radians).
  **Bearing to a target** (target bearing) — direction from one position to another. Specify true or magnetic north.
- **Coordinates** — `ms::LatLon` uses latitude then longitude in degrees. `m2::PointD` can hold [Mercator](../libs/geometry/mercator.hpp) coordinates or screen pixels.
  A **bounding box** (bbox) is a rectangle in the given coordinate space.
- **Elevation** — height from terrain, GPS altitude or OSM `ele`. **Ascent** and **descent** are cumulative gains and losses.

## Map features and search

An **OSM element** is a node (point), way (ordered nodes) or relation (members with roles), identified by kind and ID.
The [generator](../generator/CLAUDE.md) converts elements and their **tags** (key-value pairs) into **map features**.
Each feature has point, line or area geometry and can have several **types** in OM's type hierarchy, the [classificator](../libs/indexer/classificator.hpp).

| Context | Café example |
| --- | --- |
| OSM tag | `amenity=cafe` |
| [Classificator path](../data/mapcss-mapping.csv) | `amenity\|cafe` |
| [Editor type](../data/editor.config) | `amenity-cafe` |
| [Localized type name](../data/strings/types_strings.txt) | `[type.amenity.cafe]` → “Cafe” |
| [Search category](../data/categories.txt) | `@category_eat` → “Where to eat” |

- [`FeatureType`](../libs/indexer/feature.hpp) represents a feature. [`FeatureID`](../libs/indexer/feature_decl.hpp) pairs its `MwmId` with an index that can change across map updates.
  A **type index** identifies a classification shared by many features.
- **Category** — use **place types** in the editor, **search categories** for groups of types and **lists** in bookmarks.
  Search synonyms, displayed type names and icons have separate sources.
- [Search modes](../libs/map/search_api.cpp) — `Everywhere` (list and suggestions), `Viewport` (map), `Downloader` (regions), `Bookmarks` (saved places).
  The **search viewport** is the map rectangle used by both `Viewport` and `Everywhere`.
- **Query** — input text. The [parser](../libs/search/processor.cpp) treats `cafe` as a prefix and `cafe` followed by a space as a complete token.
- **Suggestion** — a query completion. A [result](../libs/search/result.hpp) can also be a feature, coordinates or a postcode.

## Map downloads and terrain

- **Region** — a [map catalog](../data/countries.json) entry identified by `CountryId`, even for subdivisions. A **group** contains regions. A **leaf** represents one map.
  `World` and `WorldCoasts` are global maps.
- **MWM** (`.mwm`) — offline vector map. A **map diff** patches an older map.
  Distinguish **app version**, **map data version** (date) and [MWM format version](../libs/platform/mwm_version.hpp) (file layout).
- **Terrain block** (TWM, `.twm`) — elevation data for a rectangle. The [terrain grid](../libs/storage/terrain_grid.hpp) maps regions to blocks, which can be shared.
- **transitpack** (`.transitpack`) — planned file format for stops, routes and timetables in [offline public transport routing](https://github.com/organicmaps/organicmaps/issues/5331).
- **Installed** means on disk. [**Registered**](../libs/map/framework.cpp) means available to the core.
  **Up to date** ([`OnDisk`](../libs/storage/storage_defines.hpp)) means current in the catalog. `OnDiskOutOfDate` means an update is available.
- **Download status** — a region can show “Downloading” for terrain while its map is usable.
  See [`NodeAttrs`](../libs/storage/storage.hpp) for `m_mapStatus` and `m_status`.

## Settings and rendering

[Android settings](../android/app/src/main/res/xml/prefs_main.xml) and [iOS settings](../iphone/Maps/UI/Settings/Root/RootSettingsPresenter.swift) group controls differently.

- “Appearance” controls the theme. A [map style](../libs/indexer/map_style.hpp) combines Default, Outdoors or Vehicle with light or dark.
  [Android](../android/sdk/src/main/java/app/organicmaps/sdk/MapStyle.java) calls light variants `Clear`, `OutdoorsClear` and `VehicleClear`.
- “Map Styles and Layers” — “Outdoors” selects a style. “Subway” shows the transit diagram.
  “Hiking” and “Cycling” show mapped routes without changing the routing profile.
- “3D Terrain” — [`IsolinesManager`](../libs/map/isolines_manager.hpp) in the core, [`Mode.ISOLINES`](../android/sdk/src/main/java/app/organicmaps/sdk/maplayer/Mode.java) on Android.
  The [`IsolinesEnabled` preference](../libs/map/framework.cpp) can be on while the [layer state](../libs/map/isolines_manager.cpp) is `NoData`.
  **Contour lines** (isolines) connect equal elevations. **Hillshading** uses simulated light to show relief.
- “Perspective view” tilts the camera during navigation. The “3D buildings” setting gives buildings height.
- “Satellite Imagery” configures the background image source. “Satellite” toggles its **raster tiles**.
- “Map language” (Android and Qt) affects geographic names. The [default name](../libs/indexer/feature_utils.hpp) is OSM `name` without a language suffix.
  “Transliterate into Latin alphabet” changes script.
- **UI language** controls app text, **search input locale** helps interpret queries and “Voice Language” controls spoken instructions (**TTS**, text-to-speech).
- **Viewport** — the map view. The **visible viewport** excludes panels such as the place page.
- **Drape** renders the map using a graphics API (OpenGL, Vulkan or Metal).
  [**Drawing rules**](STYLES.md) (`drules`) are compiled from **MapCSS**.
  A [Drape tile](../libs/drape_frontend/tile_key.hpp) is a unit of rendering work at a zoom level.
- **Antialiasing** — smoothing jagged edges. Spell it out or name the specific technique, such as [SMAA](../libs/drape_frontend/postprocess_renderer.cpp) (subpixel morphological antialiasing).

## Code and contributions

- **Core** — shared C++ libraries in [`libs/`](../libs/) coordinated by [`Framework`](../libs/map/framework.hpp). `libs/platform/` provides OS services.
- **Platform UI** — the **Android app** (`android/app/`), **iOS** (`iphone/`) or **Qt** (desktop).
- [Android SDK](../android/sdk/README.md) — bridges to C++ via JNI. In `googleDebug`, `google` is the distribution flavor and `debug` the build type.
- [CoreApi](../iphone/CoreApi/) — iOS bridge to C++. The `MWM` prefix also appears on iOS UI and bridge classes.
- **Android Auto (AA)** and **CarPlay** project phone apps onto a car display.
  **Android Automotive OS (AAOS)** runs on the car itself.
- **Source** — editable [data](../data/CLAUDE.md) or [translations](TRANSLATIONS.md). **Generated** files include platform strings, drawing rules and `classificator.txt`.
- **Subsystem prefix** — e.g. `[routing]` in a [pull request (PR)](PR_GUIDE.md) or [commit title](COMMIT_MESSAGES.md).
  A GitHub **label** such as *Route Planning* or *Navigation* helps triage issues.
- **Status** — distinguish a proposal, an open PR, a change merged into `master` and a released version.
