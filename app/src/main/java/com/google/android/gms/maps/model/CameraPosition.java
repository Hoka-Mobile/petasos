package com.google.android.gms.maps.model;

public final class CameraPosition {
  public final LatLng target;
  public final float  zoom;
  /** Degrees clockwise from north; map rotates so this heading faces up. */
  public final float  bearing;
  /**
   * Approximate “tilt” for the osmdroid shim (0 = flat top-down).
   * Higher values push the camera target toward the top of the screen so more road ahead is visible.
   */
  public final float  tilt;

  public CameraPosition(LatLng target, float zoom) {
    this(target, zoom, 0f, 0f);
  }

  public CameraPosition(LatLng target, float zoom, float bearing, float tilt) {
    this.target  = target;
    this.zoom    = zoom;
    this.bearing = bearing;
    this.tilt    = tilt;
  }

  public static Builder builder() {
    return new Builder();
  }

  public static final class Builder {
    private LatLng target;
    private float  zoom;
    private float  bearing;
    private float  tilt;

    public Builder target(LatLng target) {
      this.target = target;
      return this;
    }

    public Builder zoom(float zoom) {
      this.zoom = zoom;
      return this;
    }

    public Builder bearing(float bearing) {
      this.bearing = bearing;
      return this;
    }

    public Builder tilt(float tilt) {
      this.tilt = tilt;
      return this;
    }

    public CameraPosition build() {
      return new CameraPosition(target, zoom, bearing, tilt);
    }
  }
}
