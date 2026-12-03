# NZ journey / location sharing (Petasos)

OpenStreetMap-backed location and driving for New Zealand. Designed for **GrapheneOS**
(no Google Maps SDK, memory-safe Java/Kotlin paths, encrypted offline tiles).

## Send a location (text only)

Attachment → Location opens the place picker (OSM tiles):

- Drop a pin, or
- Search a New Zealand address (Nominatim, `countrycodes=nz`)

**No map JPEG is uploaded.** The outgoing message is Signal-readable text only:

```
📍 <address>
geo:<lat>,<lon>?q=<address>
OpenStreetMap: https://www.openstreetmap.org/?mlat=…&mlon=…&zoom=16
\u2063CJ1:<base64url waiting payload>
```

Plain Signal clients see the address and links. Petasos peers hide the invisible
trailer and draw a **client-side minimap** from the coordinates.

## In-chat minimaps

Petasos recognizes:

1. Journey / location bodies with the `CJ1` trailer
2. Structured `geo:` / OpenStreetMap / Google lat,lon links
3. Conservative NZ free-text street addresses (number + road type + locality or postcode)

Tapping a card opens journey preview (ETA + **Start route** / **Exit**).

## In-app directions (Organic Maps–inspired)

Route planning and live turn-by-turn stay inside Petasos on the OSM map. Nothing
else needs to be installed. UX borrows Organic Maps patterns: full-bleed map,
compact turn banner, bottom sheet with destination + ETA.

1. Preview driving ETA + route polyline via OSRM (online when needed)
2. **Start route** begins the foreground tracker and sends `On my way. N minutes away`
3. When ETA first drops to **≤ 5 minutes**, a second en-route message is sent
4. Near the destination (~100 m), **Confirm arrival** appears — tap to send
   arrived/parked status **plus one client-rendered parking minimap JPEG**
5. **Cancel route** at any time sends `Journey cancelled.`

Live GPS is never streamed. Only ETA minutes, destination coords, and (on confirm)
optional parking coords + one image travel on the wire.

## Offline maps

**Settings → Petasos → Offline maps**:

- Download a New Zealand tile pack (overview + Auckland street zoom)
- Tiles are stored encrypted under app-private storage
- Optional **Prefer offline tiles only** skips live tile fetches when a pack is installed

Routing still uses OSRM while online. Fully offline GraphHopper routing is a later pack.

## GrapheneOS notes

- Uses the local osmdroid Maps API shim — **not** Play Services Maps
- Compatible with hardened memory tagging / exploit mitigations
- External Google Maps / OSMAnd intents are not required for Start route

## Feature layer

Commits for this work use `Layer: journey-nav` (see `tooling/layers.toml`).
