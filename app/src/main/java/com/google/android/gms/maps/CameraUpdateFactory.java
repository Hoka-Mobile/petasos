package com.google.android.gms.maps;

import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;

public class CameraUpdateFactory {
  public static CameraUpdate newLatLngZoom(LatLng latLng, float zoom) {
    return new CameraUpdate(latLng, zoom);
  }

  public static CameraUpdate newCameraPosition(CameraPosition position) {
    return new CameraUpdate(position);
  }
}
