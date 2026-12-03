package org.thoughtcrime.securesms.maps;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapStyleOptions;

import org.signal.core.util.bitmaps.BitmapUtil;
import org.signal.core.util.concurrent.ListenableFuture;
import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.components.location.SignalMapView;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.journey.NominatimNzClient;
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme;
import org.thoughtcrime.securesms.util.DynamicTheme;
import org.thoughtcrime.securesms.util.MediaUtil;
import org.thoughtcrime.securesms.util.views.SimpleProgressDialog;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/**
 * Allows selection of an address from a google map.
 * <p>
 * Based on https://github.com/suchoX/PlacePicker
 */
public final class PlacePickerActivity extends AppCompatActivity {

  private static final String TAG = Log.tag(PlacePickerActivity.class);

  // NZ-focused default when GPS is unavailable (Auckland CBD).
  private static final LatLng DEFAULT_NZ = new LatLng(-36.8485, 174.7633);
  private static final String ADDRESS_INTENT = "ADDRESS";
  private static final float  ZOOM           = 17.0f;

  private static final int                   ANIMATION_DURATION     = 250;
  private static final OvershootInterpolator OVERSHOOT_INTERPOLATOR = new OvershootInterpolator();
  public  static final String                KEY_CHAT_COLOR         = "chat_color";

  private final DynamicTheme dynamicTheme = new DynamicNoActionBarTheme();

  private SingleAddressBottomSheet bottomSheet;
  private Address                  currentAddress;
  private LatLng                   initialLocation;
  private LatLng                   currentLocation = new LatLng(0, 0);
  private AddressLookup            addressLookup;
  private GoogleMap                googleMap;
  private Insets                   systemBarInsets;
  private EditText                 searchInput;
  private RecyclerView             searchResultsList;
  private PlaceSearchAdapter       searchAdapter;
  /** When true, the next camera-idle reverse-geocode is skipped (search already filled the sheet). */
  private boolean                  suppressNextCameraIdleLookup;
  /** When true, TextWatcher ignores setText from a search-result selection. */
  private boolean                  suppressSearchWatcher;

  public static void startActivityForResultAtCurrentLocation(@NonNull Fragment fragment, int requestCode, @ColorInt int chatColor) {
    fragment.startActivityForResult(new Intent(fragment.requireActivity(), PlacePickerActivity.class).putExtra(KEY_CHAT_COLOR, chatColor), requestCode);
  }

  public static @Nullable AddressData addressFromData(@NonNull Intent data) {
    return data.getParcelableExtra(ADDRESS_INTENT);
  }

  @SuppressLint("MissingInflatedId")
  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    EdgeToEdge.enable(this);
    super.onCreate(savedInstanceState);
    dynamicTheme.onCreate(this);

    setContentView(R.layout.activity_place_picker);

    bottomSheet      = findViewById(R.id.bottom_sheet);
    View markerImage = findViewById(R.id.marker_image_view);
    MaterialButton sendButton = findViewById(R.id.place_chosen_button);

    ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
      systemBarInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
      int bottomPad = Math.max(systemBarInsets.bottom, imeInsets.bottom);
      bottomSheet.setPadding(systemBarInsets.left, 0, systemBarInsets.right, bottomPad);
      applyMapPadding();
      float markerOffsetX = (systemBarInsets.left - systemBarInsets.right) / 2f;
      float markerOffsetY = getMapMarkerOffsetY();
      markerImage.setTranslationX(markerOffsetX);
      markerImage.setTranslationY(markerOffsetY);
      View markerShadow = findViewById(R.id.marker_shadow_image_view);
      markerShadow.setTranslationX(markerOffsetX);
      markerShadow.setTranslationY(markerOffsetY);
      return insets;
    });

    sendButton.setBackgroundTintList(ColorStateList.valueOf(getIntent().getIntExtra(KEY_CHAT_COLOR, Color.RED)));
    sendButton.setOnClickListener(v -> finishWithAddress());

    searchInput = findViewById(R.id.place_search);
    searchResultsList = findViewById(R.id.place_search_results);
    MaterialButton searchButton = findViewById(R.id.place_search_button);
    searchButton.setOnClickListener(v -> runNzSearch(searchInput.getText().toString()));
    // Cap results height so they don't cover the send sheet.
    int maxResultsPx = (int) (220 * getResources().getDisplayMetrics().density);
    ViewGroup.LayoutParams resultsLp = searchResultsList.getLayoutParams();
    resultsLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
    searchResultsList.setLayoutParams(resultsLp);
    searchResultsList.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
    searchAdapter = new PlaceSearchAdapter(result -> {
      hideKeyboardAndClearSearchFocus();
      searchResultsList.setVisibility(View.GONE);
      suppressSearchWatcher = true;
      searchInput.setText(result.getDisplayName());
      suppressSearchWatcher = false;
      LatLng target = new LatLng(result.getLat(), result.getLon());
      // Show send immediately from Nominatim — don't wait on reverse-geocode / keep IME open.
      applySelectedSearchResult(target, result.getDisplayName());
      if (googleMap != null) {
        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(target, ZOOM));
      }
    });
    searchResultsList.setLayoutManager(new LinearLayoutManager(this));
    searchResultsList.setAdapter(searchAdapter);
    // Keep a hard max height when results appear.
    searchResultsList.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
      if (v.getHeight() > maxResultsPx) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        lp.height = maxResultsPx;
        v.setLayoutParams(lp);
      }
    });
    searchInput.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_SEARCH ||
          (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN))
      {
        runNzSearch(searchInput.getText().toString());
        return true;
      }
      return false;
    });
    // Explicit search only (IME action or Search button). No search-as-you-type.
    // Nominatim forbids client-side autocomplete and limits the app to 1 req/s.
    searchInput.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override
      public void afterTextChanged(Editable s) {
        if (s.toString().trim().isEmpty()) {
          searchResultsList.setVisibility(View.GONE);
        }
      }
    });

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)   == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    {
      new LocationRetriever(this, this, location -> {
        setInitialLocation(new LatLng(location.getLatitude(), location.getLongitude()));
      }, () -> {
        Log.w(TAG, "Failed to get location.");
        setInitialLocation(DEFAULT_NZ);
      });
    } else {
      Log.w(TAG, "No location permissions");
      setInitialLocation(DEFAULT_NZ);
    }

    SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.map);
    if (mapFragment == null) throw new AssertionError("No map fragment");

    mapFragment.getMapAsync(googleMap -> {
      setMap(googleMap);
      if (DynamicTheme.isDarkTheme(this)) {
        try {
          boolean success = googleMap.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.map_style));

          if (!success) {
            Log.e(TAG, "Style parsing failed.");
          }
        } catch (Resources.NotFoundException e) {
          Log.e(TAG, "Can't find style. Error: ", e);
        }
      }

      enableMyLocationButtonIfHaveThePermission(googleMap);

      googleMap.setOnCameraMoveStartedListener(i -> {
        markerImage.animate()
                   .translationY(getMapMarkerOffsetY() - 75f)
                   .setInterpolator(OVERSHOOT_INTERPOLATOR)
                   .setDuration(ANIMATION_DURATION)
                   .start();

        bottomSheet.hide();
      });

      googleMap.setOnCameraIdleListener(() -> {
        markerImage.animate()
                   .translationY(getMapMarkerOffsetY())
                   .setInterpolator(OVERSHOOT_INTERPOLATOR)
                   .setDuration(ANIMATION_DURATION)
                   .start();

        if (suppressNextCameraIdleLookup) {
          suppressNextCameraIdleLookup = false;
          return;
        }

        setCurrentLocation(googleMap.getCameraPosition().target);
      });
    });
  }

  @Override
  protected void onResume() {
    super.onResume();
    dynamicTheme.onResume(this);
    if (googleMap != null) {
      enableMyLocationButtonIfHaveThePermission(googleMap);
    }
  }

  private void setInitialLocation(@NonNull LatLng latLng) {
    initialLocation = latLng;

    moveMapToInitialIfPossible();
  }

  private void setMap(GoogleMap googleMap) {
    this.googleMap = googleMap;

    applyMapPadding();
    moveMapToInitialIfPossible();
  }

  private void applyMapPadding() {
    if (googleMap != null && systemBarInsets != null) {
      googleMap.setPadding(systemBarInsets.left, systemBarInsets.top, systemBarInsets.right, systemBarInsets.bottom);
    }
  }

  private float getMapMarkerOffsetY() {
    return systemBarInsets == null ? 0f : (systemBarInsets.top - systemBarInsets.bottom) / 2f;
  }

  private void moveMapToInitialIfPossible() {
    if (initialLocation != null && googleMap != null) {
      Log.d(TAG, "Moving map to initial location");
      googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(initialLocation, ZOOM));
      setCurrentLocation(initialLocation);
    }
  }

  private void setCurrentLocation(LatLng location) {
    currentLocation = location;
    bottomSheet.showLoading();
    lookupAddress(location);
  }

  /** Apply a Nominatim hit immediately so Send is on-screen without waiting for Geocoder. */
  private void applySelectedSearchResult(@NonNull LatLng location, @NonNull String displayName) {
    suppressNextCameraIdleLookup = true;
    currentLocation = location;
    Address address = new Address(Locale.getDefault());
    address.setLatitude(location.latitude);
    address.setLongitude(location.longitude);
    address.setAddressLine(0, displayName);
    currentAddress = address;
    String shortName = displayName.contains(",") ? displayName.substring(0, displayName.indexOf(',')).trim() : displayName;
    bottomSheet.showResult(location.latitude, location.longitude, shortName, displayName);
  }

  private void hideKeyboardAndClearSearchFocus() {
    searchInput.clearFocus();
    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    if (imm != null) {
      imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
    }
  }

  private void finishWithAddress() {
    // Text-only share: peers render a client-side minimap from address/coords.
    // No map JPEG is uploaded (Signal-readable body only).
    Intent      returnIntent = new Intent();
    String      address      = currentAddress != null && currentAddress.getAddressLine(0) != null ? currentAddress.getAddressLine(0) : "";
    AddressData addressData  = new AddressData(currentLocation.latitude, currentLocation.longitude, address);
    returnIntent.putExtra(ADDRESS_INTENT, addressData);
    setResult(RESULT_OK, returnIntent);
    finish();
  }

  private void enableMyLocationButtonIfHaveThePermission(GoogleMap googleMap) {
    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
      googleMap.setMyLocationEnabled(true);
    }
  }

  private void lookupAddress(@Nullable LatLng target) {
    if (addressLookup != null) {
      addressLookup.cancel(true);
    }
    addressLookup = new AddressLookup();
    addressLookup.execute(target);
  }

  @SuppressLint("MissingPermission")
  @Override
  protected void onPause() {
    super.onPause();
    if (googleMap != null && (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)) {
      googleMap.setMyLocationEnabled(false);
    }
    if (addressLookup != null) {
      addressLookup.cancel(true);
    }
  }

  @SuppressLint("StaticFieldLeak")
  private class AddressLookup extends AsyncTask<LatLng, Void, Address> {

    private final String TAG = Log.tag(AddressLookup.class);
    private final Geocoder geocoder;

    AddressLookup() {
      geocoder = new Geocoder(getApplicationContext(), Locale.getDefault());
    }

    @Override
    protected Address doInBackground(LatLng... latLngs) {
      if (latLngs.length == 0) return null;
      LatLng latLng = latLngs[0];
      if (latLng == null) return null;
      try {
        List<Address> result = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1);
        if (result != null && !result.isEmpty()) {
          return result.get(0);
        }
      } catch (IOException e) {
        Log.w(TAG, "Failed to get address from Geocoder", e);
      }
      // No automatic Nominatim reverse on camera idle (rate limit).
      // GrapheneOS may have no Geocoder; allow Send with coordinates.
      // The user can still run an explicit address search.
      // Still allow Send with bare coordinates.
      Address fallback = new Address(Locale.getDefault());
      fallback.setLatitude(latLng.latitude);
      fallback.setLongitude(latLng.longitude);
      String coords = String.format(Locale.US, "%.5f, %.5f", latLng.latitude, latLng.longitude);
      fallback.setAddressLine(0, coords);
      return fallback;
    }

    @Override
    protected void onPostExecute(@Nullable Address address) {
      currentAddress = address;
      if (address != null) {
        bottomSheet.showResult(address.getLatitude(), address.getLongitude(), addressToShortString(address), addressToString(address));
      } else {
        bottomSheet.hide();
      }
    }
  }

  private void runNzSearch(@NonNull String query) {
    SignalExecutors.BOUNDED.execute(() -> {
      try {
        List<NominatimNzClient.PlaceResult> results = NominatimNzClient.search(query, 6);
        runOnUiThread(() -> {
          searchAdapter.submit(results);
          searchResultsList.setVisibility(results.isEmpty() ? View.GONE : View.VISIBLE);
        });
      } catch (Exception e) {
        Log.w(TAG, "NZ address search failed", e);
        runOnUiThread(() -> searchResultsList.setVisibility(View.GONE));
      }
    });
  }

  private static @NonNull String addressToString(@Nullable Address address) {
    return address != null ? address.getAddressLine(0) : "";
  }

  private static @NonNull String addressToShortString(@Nullable Address address) {
    if (address == null) return "";

    String   addressLine = Objects.requireNonNullElse(address.getAddressLine(0), "");
    String[] split       = addressLine.split(",");

    if (split.length >= 3) {
      return split[1].trim() + ", " + split[2].trim();
    } else if (split.length == 2) {
      return split[1].trim();
    } else return split[0].trim();
  }

  private static final class PlaceSearchAdapter extends RecyclerView.Adapter<PlaceSearchAdapter.Holder> {
    interface Listener {
      void onSelected(@NonNull NominatimNzClient.PlaceResult result);
    }

    private final Listener listener;
    private final List<NominatimNzClient.PlaceResult> items = new ArrayList<>();

    PlaceSearchAdapter(@NonNull Listener listener) {
      this.listener = listener;
    }

    void submit(@NonNull List<NominatimNzClient.PlaceResult> results) {
      items.clear();
      items.addAll(results);
      notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
      TextView view = new TextView(parent.getContext());
      int pad = (int) (14 * parent.getResources().getDisplayMetrics().density);
      view.setPadding(pad, pad, pad, pad);
      view.setLayoutParams(new RecyclerView.LayoutParams(
          RecyclerView.LayoutParams.MATCH_PARENT,
          RecyclerView.LayoutParams.WRAP_CONTENT));
      return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
      NominatimNzClient.PlaceResult item = items.get(position);
      holder.text.setText(item.getDisplayName());
      holder.itemView.setOnClickListener(v -> listener.onSelected(item));
    }

    @Override
    public int getItemCount() {
      return items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
      final TextView text;
      Holder(@NonNull View itemView) {
        super(itemView);
        text = (TextView) itemView;
      }
    }
  }
}
