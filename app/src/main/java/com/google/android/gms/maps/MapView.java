package com.google.android.gms.maps;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.AttributeSet;

import androidx.core.content.res.ResourcesCompat;

import com.google.android.gms.maps.GoogleMap.OnMapLoadedCallback;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MarkerOptions;

import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.config.IConfigurationProvider;
import org.osmdroid.tileprovider.MapTileProviderBase;
import org.osmdroid.tileprovider.TileStates;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsDisplay;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.util.ArrayList;
import java.util.List;
import org.thoughtcrime.securesms.BuildConfig;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.net.Networking;
import org.thoughtcrime.securesms.osm.MapTileProvider;
import org.thoughtcrime.securesms.osm.OfflineMapStore;

import java.net.Proxy;

public class MapView extends org.osmdroid.views.MapView {
  private final List<Marker>   markers = new ArrayList<>();
  private Polyline             routePolyline;
  private boolean isMyLocationEnabled = false;
  private MyLocationNewOverlay myLocationNewOverlay;
  private OnMapLoadedCallback  onMapLoadedCallback;
  private boolean              isMapRenderWatcherRunning = false;
  private int                  paddingOffsetX = 0;
  private int                  paddingOffsetY = 0;
  private int                  lookAheadOffsetY = 0;

  static private MapTileProviderBase createTileProvider(Context context, boolean allowLiveTiles) {
    // Use the same mirror list as offline packs, not tile.openstreetmap.org.
    return new MapTileProvider(context, OfflineMapStore.INSTANCE.getOFFLINE_TILE_SOURCE(), allowLiveTiles);
  }

  public MapView(Context context) {
    this(context, true);
  }

  public MapView(Context context, boolean allowLiveTiles) {
    super(context, createTileProvider(context, allowLiveTiles));
  }

  public MapView(Context context, AttributeSet attrs) {
    super(context, createTileProvider(context, true), null, attrs);
  }

  public MapView(Context context, AttributeSet attrs, int defStyle) {
    super(context, createTileProvider(context, true), null, attrs);
  }

  public void getMapAsync(OnMapReadyCallback callback) {
    setDefaultConfiguration(getContext());
    this.setTilesScaledToDpi(true);

    GoogleMap googleMap = new GoogleMap(this);
    callback.onMapReady(googleMap);
  }

  private void setDefaultConfiguration(Context context) {
    final Proxy proxy = Networking.getProxy();
    final IConfigurationProvider config = Configuration.getInstance();
    config.setDebugMode(BuildConfig.DEBUG);
    // OSM tile policy: identify the app. Package-only UAs get throttled/blocked.
    config.setUserAgentValue("Petasos/1.0 (NZ journey; https://petasos.im)");
    config.setHttpProxy((proxy == Proxy.NO_PROXY) ? null : proxy);
    config.setTileDownloadThreads((short) 8);
    config.setTileDownloadMaxQueueSize((short) 64);
    config.setCacheMapTileCount((short) 36);
    config.setCacheMapTileOvershoot((short) 36);

    // Keep the tile source on the view in sync with our custom provider mirrors.
    setTileSource(OfflineMapStore.INSTANCE.getOFFLINE_TILE_SOURCE());

    getZoomController().getDisplay().setPositions(
        false,
        CustomZoomButtonsDisplay.HorizontalPosition.RIGHT,
        CustomZoomButtonsDisplay.VerticalPosition.TOP);
    setMultiTouchControls(true);
  }

  void addMarker(MarkerOptions markerOptions) {
    Marker next = new Marker(this);
    next.setPosition(toPoint(markerOptions.getPosition()));
    Drawable icon = ResourcesCompat.getDrawable(
        getContext().getResources(),
        R.drawable.ic_map_marker,
        getContext().getTheme());
    next.setIcon(icon);
    markers.add(next);
    getOverlays().add(next);
    invalidate();
  }

  void clearMarkers() {
    for (Marker existing : markers) {
      getOverlays().remove(existing);
    }
    markers.clear();
    invalidate();
  }

  void setMapPosition(CameraPosition position) {
    applyNavLookAheadOffset(position.tilt);
    IMapController mapController = getController();
    mapController.setCenter(toPoint(position.target));
    mapController.setZoom(position.zoom);
    setMapOrientation(position.bearing, false);
  }

  void animateMapPosition(CameraPosition position) {
    applyNavLookAheadOffset(position.tilt);
    IMapController mapController = getController();
    // Orientation rotates the map so travel direction faces up (heading-up nav).
    mapController.animateTo(
        toPoint(position.target),
        (double) position.zoom,
        450L,
        position.bearing,
        Boolean.FALSE);
  }

  /**
   * Fake a slight 3D “looking forward” view: shift the visual center downward so the
   * geographic target sits in the upper half of the screen (more road ahead visible).
   * tilt 0 keeps the classic top-down center; ~45–60 matches Google-style nav framing.
   */
  void setPaddingOffsets(int offsetX, int offsetY) {
    paddingOffsetX = offsetX;
    paddingOffsetY = offsetY;
    applyCombinedCenterOffset();
  }

  private void applyNavLookAheadOffset(float tilt) {
    float clamped = Math.max(0f, Math.min(tilt, 67.5f));
    // Forward bias so more road ahead stays on screen (pairs with mild rotationX).
    lookAheadOffsetY = (int) (getHeight() * (clamped / 67.5f) * 0.36f);
    applyCombinedCenterOffset();
  }

  private void applyCombinedCenterOffset() {
    setMapCenterOffset(paddingOffsetX, paddingOffsetY + lookAheadOffsetY);
  }

  void zoomToRoute(List<LatLng> points, int borderSizeInPixels) {
    if (points == null || points.size() < 2) return;
    List<GeoPoint> geoPoints = new ArrayList<>(points.size());
    for (LatLng p : points) {
      geoPoints.add(toPoint(p));
    }
    BoundingBox box = BoundingBox.fromGeoPoints(geoPoints);
    int border = Math.max(borderSizeInPixels, 48);
    post(() -> zoomToBoundingBox(box, true, border));
  }

  boolean animateToMyLocation() {
    if (myLocationNewOverlay == null) return false;
    GeoPoint mine = myLocationNewOverlay.getMyLocation();
    if (mine == null) return false;
    getController().animateTo(mine);
    return true;
  }

  void setRoutePolyline(List<LatLng> points, int colorArgb) {
    clearRoutePolyline();
    if (points == null || points.isEmpty()) return;
    routePolyline = new Polyline(this);
    List<GeoPoint> geoPoints = new ArrayList<>(points.size());
    for (LatLng p : points) {
      geoPoints.add(toPoint(p));
    }
    routePolyline.setPoints(geoPoints);
    routePolyline.getOutlinePaint().setColor(colorArgb);
    routePolyline.getOutlinePaint().setStrokeWidth(14f);
    getOverlays().add(0, routePolyline);
    invalidate();
  }

  void clearRoutePolyline() {
    if (routePolyline != null) {
      getOverlays().remove(routePolyline);
      routePolyline = null;
      invalidate();
    }
  }

  Bitmap snapshot() {
    Bitmap bitmap = Bitmap.createBitmap(getMeasuredWidth(), getMeasuredHeight(), Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bitmap);
    layout(getLeft(), getTop(), getRight(), getBottom());
    draw(canvas);
    return bitmap;
  }

  private void waitMapRender() {
    if(isMapRenderWatcherRunning) return;
    isMapRenderWatcherRunning = true;
    postDelayed(new Runnable() {
      @Override
      public void run() {
        TileStates tileStates = getOverlayManager().getTilesOverlay().getTileStates();
        if (tileStates.getTotal() > 0 && (tileStates.getTotal() == tileStates.getUpToDate())) {
          if (onMapLoadedCallback != null) onMapLoadedCallback.onMapLoaded();
          isMapRenderWatcherRunning = false;
        } else {
          // We are not done yet. wait for a few cycles and check again
          postDelayed(this, 72);
        }
      }
    }, 72);
  }

  void setOnMapLoadedCallback(OnMapLoadedCallback onMapLoadedCallback) {
    this.onMapLoadedCallback = onMapLoadedCallback;
    waitMapRender();
  }

  void setMyLocationEnabled(boolean isMyLocationEnabled) {
    this.isMyLocationEnabled = isMyLocationEnabled;
    if (isMyLocationEnabled) {
      if (myLocationNewOverlay == null) {
        myLocationNewOverlay = new MyLocationNewOverlay(this);
        myLocationNewOverlay.enableMyLocation();
      }
      if (!getOverlays().contains(myLocationNewOverlay)) {
        getOverlays().add(myLocationNewOverlay);
      }
    } else if (myLocationNewOverlay != null) {
      getOverlays().remove(myLocationNewOverlay);
      myLocationNewOverlay.disableMyLocation();
    }
  }

  public final void onCreate(Bundle savedInstanceState) { }

  public final void onStart() { }

  public final void onResume() {
    super.onResume();
    if (myLocationNewOverlay != null && isMyLocationEnabled) {
      myLocationNewOverlay.enableMyLocation();
    }
  }

  public final void onPause() {
    super.onPause();
    if (myLocationNewOverlay != null) {
      myLocationNewOverlay.disableMyLocation();
    }
  }

  public final void onStop() { }

  public final void onDestroy() {
    clearRoutePolyline();
    clearMarkers();
    if (myLocationNewOverlay != null) {
      myLocationNewOverlay.disableMyLocation();
      getOverlays().remove(myLocationNewOverlay);
      myLocationNewOverlay = null;
    }
    // osmdroid requires onDetach to tear down tile providers / HTTP clients.
    onDetach();
  }

  private GeoPoint toPoint(LatLng latLng) {
    return new GeoPoint(latLng.latitude, latLng.longitude);
  }
}
