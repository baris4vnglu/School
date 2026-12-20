/**
 * Campus Map Page (/pages/map)
 * Shows faculties and classrooms on the Near East University campus,
 * finds the student's location and the nearest faculty.
 * Owner: Barış Avanoğlu (20220194)
 */
import { useCallback, useEffect, useMemo, useState } from "react";
import Router, { useRouter } from "next/router";
import Layout from "../components/Layout";
import CampusMap from "../components/CampusMap";
import { apiRequest, getDashboardUser } from "../lib/api";
import { buildingCodeFor, buildingPosition, distanceInMetres, formatDistance } from "../lib/campus";

const LOCATION_ERRORS = {
  1: "Location permission was denied. Allow location access in your browser and try again.",
  2: "Your location is not available right now.",
  3: "Finding your location took too long. Please try again.",
};

export default function CampusMapPage() {
  const router = useRouter();
  const [user, setUser] = useState(null);
  const [buildings, setBuildings] = useState([]);
  const [courses, setCourses] = useState([]);
  const [exams, setExams] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [selectedCode, setSelectedCode] = useState("");
  const [userLocation, setUserLocation] = useState(null);
  const [locating, setLocating] = useState(false);
  const [locationError, setLocationError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    async function load() {
      try {
        const profile = await getDashboardUser(signal);
        if (signal.aborted) return;
        if (profile === null) {
          await Router.replace("/pages/login");
          return;
        }
        setUser(profile);

        const [buildingData, courseData, examData] = await Promise.all([
          apiRequest("/buildings/", { signal }),
          apiRequest("/courses/", { signal }),
          apiRequest("/exams/", { signal }),
        ]);
        if (signal.aborted) return;
        setBuildings(buildingData);
        setCourses(courseData);
        setExams(examData);
      } catch (error) {
        if (!signal.aborted && error?.name !== "AbortError") {
          setLoadError(error?.message || "Please try again.");
        }
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    load();
    return () => controller.abort();
  }, []);

  // /pages/map?building=FE opens the map on that building.
  useEffect(() => {
    if (!router.isReady) return;
    const requested = router.query.building;
    if (typeof requested === "string" && requested) setSelectedCode(requested.toUpperCase());
  }, [router.isReady, router.query.building]);

  const buildingsByCode = useMemo(
    () => Object.fromEntries(buildings.map((building) => [building.code, building])),
    [buildings]
  );

  // Buildings sorted by distance once the student's location is known.
  const distances = useMemo(() => {
    if (!userLocation) return {};
    const here = [userLocation.latitude, userLocation.longitude];
    return Object.fromEntries(
      buildings.map((building) => [building.code, distanceInMetres(here, buildingPosition(building))])
    );
  }, [buildings, userLocation]);

  const sortedBuildings = useMemo(() => {
    if (!userLocation) return buildings;
    return [...buildings].sort((a, b) => distances[a.code] - distances[b.code]);
  }, [buildings, distances, userLocation]);

  const nearest = userLocation ? sortedBuildings[0] : null;

  const places = useMemo(
    () => [
      ...courses.map((course) => ({
        key: `course-${course.id}`,
        title: `${course.code} – ${course.name}`,
        detail: `${course.day} ${course.start_time}-${course.end_time}`,
        classroom: course.classroom,
      })),
      ...exams.map((exam) => ({
        key: `exam-${exam.id}`,
        title: `${exam.course_code} ${exam.exam_type} exam`,
        detail: `${exam.exam_date} ${exam.exam_time}`,
        classroom: exam.classroom,
      })),
    ],
    [courses, exams]
  );

  const selectBuilding = useCallback((code) => setSelectedCode(code), []);

  const findMyLocation = () => {
    setLocationError("");
    if (!("geolocation" in navigator)) {
      setLocationError("Your browser does not support location.");
      return;
    }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setUserLocation({
          latitude: coords.latitude,
          longitude: coords.longitude,
          accuracy: coords.accuracy,
        });
        setLocating(false);
      },
      (error) => {
        setLocationError(LOCATION_ERRORS[error.code] || "Could not find your location.");
        setLocating(false);
      },
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 }
    );
  };

  if (!user) {
    return loadError ? (
      <Layout>
        <p role="alert" className="rounded-lg border border-red-300 bg-red-50 p-4 text-red-800">
          Could not load the campus map. {loadError}
        </p>
      </Layout>
    ) : null;
  }

  return (
    <Layout user={user}>
      <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Campus Map</h1>
          <p className="mt-1 text-sm text-slate-500">
            Faculties and classrooms on the Near East University campus.
          </p>
        </div>
        <button
          type="button"
          onClick={findMyLocation}
          disabled={locating || loading}
          className="rounded-lg bg-red-700 px-4 py-2.5 text-sm font-semibold text-white hover:bg-red-800 disabled:opacity-50"
        >
          {locating ? "Finding your location..." : "📍 Find my location"}
        </button>
      </div>

      {loadError && (
        <p role="alert" className="mb-4 rounded-lg border border-red-300 bg-red-50 p-3 text-sm text-red-800">
          Could not load the campus map. {loadError}
        </p>
      )}
      {locationError && (
        <p role="alert" className="mb-4 rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm text-amber-800">
          {locationError}
        </p>
      )}
      {nearest && (
        <p role="status" className="mb-4 rounded-lg border border-emerald-300 bg-emerald-50 p-3 text-sm text-emerald-800">
          Nearest to you: <strong>{nearest.name}</strong> ({nearest.faculty || nearest.code}),
          about {formatDistance(distances[nearest.code])} away.
          {distances[nearest.code] > 2000 && " You seem to be off campus."}
        </p>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <div className="lg:col-span-2">
          <CampusMap
            buildings={buildings}
            selectedCode={selectedCode}
            userLocation={userLocation}
            onSelect={selectBuilding}
          />
          <p className="mt-2 text-xs text-slate-500">
            Marker positions are approximate. Admins can correct them in the Django admin (Buildings).
          </p>
        </div>

        <div className="space-y-6">
          <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="mb-3 text-base font-bold text-slate-900">My classes &amp; exams</h2>
            {loading ? (
              <p className="text-sm text-slate-500">Loading...</p>
            ) : places.length === 0 ? (
              <p className="text-sm text-slate-500">No classes or exams yet.</p>
            ) : (
              <ul className="max-h-64 space-y-2 overflow-y-auto pr-1">
                {places.map((place) => {
                  const building = buildingsByCode[buildingCodeFor(place.classroom)];
                  return (
                    <li key={place.key}>
                      <button
                        type="button"
                        disabled={!building}
                        onClick={() => building && selectBuilding(building.code)}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-left text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        <span className="block font-semibold text-slate-800">{place.title}</span>
                        <span className="block text-xs text-slate-500">
                          {place.detail} · {place.classroom}
                          {building ? ` · ${building.name}` : " · not on the map"}
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>

          <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="mb-3 text-base font-bold text-slate-900">
              {userLocation ? "Faculties by distance" : "Faculties & buildings"}
            </h2>
            <ul className="max-h-72 space-y-1 overflow-y-auto pr-1">
              {sortedBuildings.map((building) => (
                <li key={building.code}>
                  <button
                    type="button"
                    aria-pressed={building.code === selectedCode}
                    onClick={() => selectBuilding(building.code)}
                    className={`flex w-full items-center justify-between gap-3 rounded-lg px-3 py-2 text-left text-sm ${
                      building.code === selectedCode ? "bg-amber-100 text-amber-900" : "hover:bg-slate-50"
                    }`}
                  >
                    <span>
                      <span className="font-semibold">{building.code}</span> · {building.name}
                    </span>
                    {userLocation && (
                      <span className="shrink-0 text-xs text-slate-500">
                        {formatDistance(distances[building.code])}
                      </span>
                    )}
                  </button>
                </li>
              ))}
            </ul>
          </section>
        </div>
      </div>
    </Layout>
  );
}
