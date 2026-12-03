package com.google.android.gms.maps;

import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;

public class CameraUpdate {
  final LatLng         latLng;
  final float          zoom;
  final float          bearing;
  final float          tilt;
  final CameraPosition cameraPosition;

  CameraUpdate(LatLng latLng, float zoom) {
    this(latLng, zoom, 0f, 0f);
  }

  CameraUpdate(LatLng latLng, float zoom, float bearing, float tilt) {
    this.latLng         = latLng;
    this.zoom           = zoom;
    this.bearing        = bearing;
    this.tilt           = tilt;
    this.cameraPosition = new CameraPosition(latLng, zoom, bearing, tilt);
  }

  CameraUpdate(CameraPosition position) {
    this.latLng         = position.target;
    this.zoom           = position.zoom;
    this.bearing        = position.bearing;
    this.tilt           = position.tilt;
    this.cameraPosition = position;
  }
}
