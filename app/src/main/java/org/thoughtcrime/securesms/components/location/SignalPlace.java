package org.thoughtcrime.securesms.components.location;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.android.gms.maps.model.LatLng;

import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.maps.AddressData;
import org.signal.core.util.JsonUtils;

import java.io.IOException;
import java.util.Locale;

public class SignalPlace {

  private static final String OSM_URL = "https://www.openstreetmap.org/";

  private static final String TAG = Log.tag(SignalPlace.class);

  @JsonProperty
  private CharSequence name;

  @JsonProperty
  private CharSequence address;

  @JsonProperty
  private double latitude;

  @JsonProperty
  private double longitude;

  public SignalPlace(@NonNull AddressData place) {
    this.name      = "";
    this.address   = place.getAddress();
    this.latitude  = place.getLatitude();
    this.longitude = place.getLongitude();
  }

  @JsonCreator
  @SuppressWarnings("unused")
  public SignalPlace() {}

  @JsonIgnore
  public LatLng getLatLong() {
    return new LatLng(latitude, longitude);
  }

  @JsonIgnore
  public String getDescription() {
    // Standardized Petasos location body: label + geo URI + OSM link (NZ-friendly).
    final String label;
    if (!TextUtils.isEmpty(name) && !TextUtils.isEmpty(address)) {
      label = name + "\n" + address;
    } else if (!TextUtils.isEmpty(address)) {
      label = address.toString();
    } else if (!TextUtils.isEmpty(name)) {
      label = name.toString();
    } else {
      label = "";
    }

    String lat = String.format(Locale.US, "%.6f", latitude);
    String lon = String.format(Locale.US, "%.6f", longitude);

    final StringBuilder description = new StringBuilder();
    description.append("📍 ");
    if (!TextUtils.isEmpty(label)) {
      description.append(label);
    } else {
      description.append(lat).append(", ").append(lon);
    }
    description.append('\n')
               .append("geo:").append(lat).append(',').append(lon);
    if (!TextUtils.isEmpty(address)) {
      description.append("?q=").append(Uri.encode(address.toString()));
    }
    description.append('\n')
               .append("OpenStreetMap: ")
               .append(Uri.parse(OSM_URL)
                          .buildUpon()
                          .appendQueryParameter("mlat", lat)
                          .appendQueryParameter("mlon", lon)
                          .appendQueryParameter("zoom", "16")
                          .build().toString());

    // Petasos Privacy: WAITING trailer so peers render an interactive map card
    // (no Google Maps handoff; directions stay in-app after Start route).
    final String labelForJourney = !TextUtils.isEmpty(label) ? label : (lat + ", " + lon);
    return org.thoughtcrime.securesms.journey.PetasosJourneyCodec.appendWaitingTrailer(
        description.toString(),
        latitude,
        longitude,
        labelForJourney
    );
  }

  public @Nullable String serialize() {
    try {
      return JsonUtils.toJson(this);
    } catch (IOException e) {
      Log.w(TAG, e);
      return null;
    }
  }

  public static SignalPlace deserialize(@NonNull  String serialized) throws IOException {
    return JsonUtils.fromJson(serialized, SignalPlace.class);
  }
}
