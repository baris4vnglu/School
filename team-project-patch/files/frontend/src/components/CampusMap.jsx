/**
 * Campus map (Leaflet + OpenStreetMap) with faculty markers and the student's location.
 * Owner: Barış Avanoğlu (20220194)
 */
import { useEffect, useRef, useState } from "react";
import { CAMPUS_CENTER, buildingPosition, distanceInMetres } from "../lib/campus";

export default function CampusMap({ buildings, selectedCode, userLocation, onSelect }) {
  const containerRef = useRef(null);
  const leafletRef = useRef(null);
  const [ready, setReady] = useState(false);

  // Leaflet needs `window`, so it is loaded only in the browser.
  useEffect(() => {
    let cancelled = false;

    import("leaflet").then(({ default: L }) => {
      if (cancelled || !containerRef.current) return;
      const map = L.map(containerRef.current, { scrollWheelZoom: false }).setView(CAMPUS_CENTER, 17);
      L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
        maxZoom: 19,
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
      }).addTo(map);

      leafletRef.current = {
        L,
        map,
        buildingLayer: L.layerGroup().addTo(map),
        userLayer: L.layerGroup().addTo(map),
      };
      setReady(true);
    });

    return () => {
      cancelled = true;
      leafletRef.current?.map.remove();
      leafletRef.current = null;
    };
  }, []);

  // Building markers; the selected one is bigger and gold.
  useEffect(() => {
    if (!ready) return;
    const { L, map, buildingLayer } = leafletRef.current;
    buildingLayer.clearLayers();

    buildings.forEach((building) => {
      const selected = building.code === selectedCode;
      const marker = L.circleMarker(buildingPosition(building), {
        radius: selected ? 13 : 9,
        color: "#ffffff",
        weight: 2,
        fillColor: selected ? "#d97706" : "#b91c1c",
        fillOpacity: 0.95,
      });

      const popup = document.createElement("div");
      const title = document.createElement("strong");
      title.textContent = `${building.name} (${building.code})`;
      popup.append(title);
      [building.faculty, building.description].filter(Boolean).forEach((line) => {
        const p = document.createElement("div");
        p.textContent = line;
        popup.append(p);
      });

      marker.bindPopup(popup).bindTooltip(building.code);
      marker.on("click", () => onSelect?.(building.code));
      marker.addTo(buildingLayer);
      if (selected) {
        // Open the popup once the map has finished moving to the building.
        map.once("moveend", () => marker.openPopup());
        map.flyTo(buildingPosition(building), 18, { duration: 0.6 });
      }
    });
  }, [ready, buildings, selectedCode, onSelect]);

  // Student location (blue dot + GPS accuracy circle).
  useEffect(() => {
    if (!ready) return;
    const { L, map, userLayer } = leafletRef.current;
    userLayer.clearLayers();
    if (!userLocation) return;

    const position = [userLocation.latitude, userLocation.longitude];
    L.circle(position, {
      radius: userLocation.accuracy,
      color: "#2563eb",
      weight: 1,
      fillOpacity: 0.1,
    }).addTo(userLayer);
    L.circleMarker(position, {
      radius: 8,
      color: "#ffffff",
      weight: 3,
      fillColor: "#2563eb",
      fillOpacity: 1,
    })
      .bindTooltip("You are here")
      .addTo(userLayer);

    // Show the student together with the nearest building.
    const nearest = buildings
      .map(buildingPosition)
      .sort((a, b) => distanceInMetres(position, a) - distanceInMetres(position, b))[0];
    map.fitBounds(nearest ? [position, nearest] : [position], { padding: [60, 60], maxZoom: 18 });
  }, [ready, userLocation, buildings]);

  return (
    <div
      ref={containerRef}
      role="region"
      aria-label="Campus map"
      className="h-[420px] sm:h-[560px] w-full rounded-xl border border-slate-200 z-0"
    />
  );
}
