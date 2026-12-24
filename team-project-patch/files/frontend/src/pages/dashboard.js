/**
 * WBS 3.2 - Student Dashboard Page (/pages/dashboard)
 * Displays Weekly Course Schedule, Upcoming Exam Dates,
 * Announcements, Dashboard Statistics, Course Search,
 * Day Filtering and Integrated AI Chatbot Widget.
 * Owner: Rabia Basan (20230147)
 */

import { useEffect, useState } from "react";
import Link from "next/link";
import Router from "next/router";
import Layout from "../components/Layout";
import ChatbotWidget from "../components/ChatbotWidget";
import { apiRequest, getDashboardUser } from "../lib/api";
import { buildingCodeFor } from "../lib/campus";

export default function DashboardPage() {
  const [user, setUser] = useState(null);
  const [courses, setCourses] = useState([]);
  const [exams, setExams] = useState([]);
  const [announcements, setAnnouncements] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  // Controls the announcement filter
const [announcementFilter, setAnnouncementFilter] = useState("all");

  // Course search and day filter states
  const [searchQuery, setSearchQuery] = useState("");
  const [selectedDay, setSelectedDay] = useState("All Days");

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    async function fetchDashboardData() {
      try {
        const profile = await getDashboardUser(signal);
        if (signal.aborted) return;

        if (profile === null) {
          await Router.replace("/pages/login");
          return;
        }

        if (typeof profile !== "object" || Array.isArray(profile) || !Object.keys(profile).length) {
          throw new Error("The server returned an invalid profile.");
        }

        setUser(profile);

        const [coursesData, examsData, announcementsData] =
          await Promise.all([
            apiRequest("/courses/", { signal }),
            apiRequest("/exams/", { signal }),
            apiRequest("/announcements/", { signal }),
          ]);

        if (signal.aborted) return;

        setCourses(coursesData);
        setExams(examsData);
        setAnnouncements(announcementsData);
      } catch (error) {
        if (!signal.aborted && error?.name !== "AbortError") {
          setLoadError(error?.message || "Please try again.");
        }
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }

    fetchDashboardData();
    return () => controller.abort();
  }, []);

  const loadErrorAlert = loadError && (
    <p role="alert" className="mb-6 rounded-lg border border-red-300 bg-red-50 p-4 text-red-800">
      Could not load the dashboard. {loadError}
    </p>
  );

  if (!user) {
    return loadErrorAlert ? <Layout>{loadErrorAlert}</Layout> : null;
  }

  // Calculate dashboard statistics
  const totalCourses = courses.length;

  // Count exams that have not started yet
  const upcomingExams = exams.filter((exam) => {
    const examDateTime = new Date(
      `${exam.exam_date}T${exam.exam_time}`
    );

    return examDateTime >= new Date();
  }).length;

  // Count active announcements
  const activeAnnouncements = announcements.length;
  // Generate initials from the student's full name
const studentInitials = user?.full_name
  ? user.full_name
      .trim()
      .split(/\s+/)
      .map((name) => name.charAt(0))
      .slice(0, 2)
      .join("")
      .toUpperCase()
  : "ST";
  // Count important announcements
const importantAnnouncements = announcements.filter(
  (item) => item.is_important
).length;

// Count normal announcements
const normalAnnouncements = announcements.filter(
  (item) => !item.is_important
).length;

// Filter announcements based on the selected option
const filteredAnnouncements = announcements.filter((item) => {
  if (announcementFilter === "important") {
    return item.is_important;
  }

  if (announcementFilter === "normal") {
    return !item.is_important;
  }

  return true;
});
  // Calculate the remaining time until an exam
const getExamCountdown = (exam) => {
  const now = new Date();

  const examDate = new Date(
    `${exam.exam_date}T${exam.exam_time}`
  );

  // Check for invalid exam date
  if (Number.isNaN(examDate.getTime())) {
    return {
      text: "Date Unavailable",
      style: "bg-slate-100 text-slate-600",
    };
  }

  // Check if the scheduled exam time has passed
  if (examDate <= now) {
    return {
      text: "Exam Time Passed",
      style: "bg-slate-100 text-slate-600",
    };
  }

  // Calculate calendar days remaining
  const today = Date.UTC(
    now.getFullYear(),
    now.getMonth(),
    now.getDate()
  );

  const examDay = Date.UTC(
    examDate.getFullYear(),
    examDate.getMonth(),
    examDate.getDate()
  );

  const daysLeft = (examDay - today) / (1000 * 60 * 60 * 24);

  // Exam is today
  if (daysLeft === 0) {
    return {
      text: "Exam Today",
      style: "bg-red-100 text-red-700",
    };
  }

  // Exam is within 3 days
  if (daysLeft <= 3) {
    return {
      text: `${daysLeft} ${daysLeft === 1 ? "Day" : "Days"} Left`,
      style: "bg-red-100 text-red-700",
    };
  }

  // Exam is within 7 days
  if (daysLeft <= 7) {
    return {
      text: `${daysLeft} Days Left`,
      style: "bg-amber-100 text-amber-700",
    };
  }

  // Exam is more than 7 days away
  return {
    text: `${daysLeft} Days Left`,
    style: "bg-green-100 text-green-700",
  };
};

  // Filter courses by course name, code and day
  const filteredCourses = courses.filter((course) => {
    const query = searchQuery.trim().toLowerCase();

    const matchesSearch =
      course.code.toLowerCase().includes(query) ||
      course.name.toLowerCase().includes(query);

    const matchesDay =
      selectedDay === "All Days" ||
      course.day.toLowerCase() === selectedDay.toLowerCase();

    return matchesSearch && matchesDay;
  });

  // Reset search and day filters
  const resetFilters = () => {
    setSearchQuery("");
    setSelectedDay("All Days");
  };

  return (
    <Layout user={user}>
      {loadErrorAlert}
      {/* Student Profile Card */}
{user && (
  <section className="bg-slate-900 text-white rounded-xl shadow-sm p-6 mb-8">

    {/* Student Profile Header */}
    <div className="flex flex-wrap items-center gap-5">

      {/* Student Avatar */}
      <div className="w-20 h-20 rounded-full bg-red-700 flex items-center justify-center text-3xl font-bold shrink-0">
        {studentInitials}
      </div>

      {/* Welcome Message */}
      <div className="flex-1">
        <p className="text-sm text-slate-300">
          Welcome back,
        </p>

        <h1 className="text-2xl font-bold mt-1">
          {user.full_name}
        </h1>

        <p className="text-sm text-slate-300 mt-1">
          {user.department || "University"} Student
        </p>
      </div>

      {/* Account Type */}
      <span className="bg-green-900 text-green-200 text-xs font-medium px-3 py-1.5 rounded-lg">
        {user.is_staff ? "Admin Account" : "Student Account"}
      </span>

    </div>

    {/* Student Academic Information */}
    <div className="grid grid-cols-1 sm:grid-cols-3 gap-5 mt-6 pt-5 border-t border-slate-700">

      {/* Student Number */}
      <div>
        <p className="text-xs text-slate-400 mb-1">
          Student Number
        </p>

        <p className="text-sm font-semibold">
          {user.student_number || "Not available"}
        </p>
      </div>

      {/* Department */}
      <div>
        <p className="text-xs text-slate-400 mb-1">
          Department
        </p>

        <p className="text-sm font-semibold">
          {user.department || "Not available"}
        </p>
      </div>

      {/* Academic Year */}
      <div>
        <p className="text-xs text-slate-400 mb-1">
          Academic Year
        </p>

        <p className="text-sm font-semibold">
          {user.grade_year
            ? `Year ${user.grade_year}`
            : "Not available"}
        </p>
      </div>

    </div>
  </section>
)}

      {/* Dashboard Statistics Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-8">

        {/* Total Enrolled Courses */}
        <div className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">
          <div className="text-3xl mb-3">📚</div>

          <p className="text-sm font-medium text-slate-500">
            Total Enrolled Courses
          </p>

          <h2 className="text-3xl font-bold text-blue-700 mt-2">
            {loading ? "..." : totalCourses}
          </h2>
        </div>

        {/* Upcoming Exams */}
        <div className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">
          <div className="text-3xl mb-3">📅</div>

          <p className="text-sm font-medium text-slate-500">
            Upcoming Exams
          </p>

          <h2 className="text-3xl font-bold text-red-700 mt-2">
            {loading ? "..." : upcomingExams}
          </h2>
        </div>

        {/* Active Announcements */}
        <div className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">
          <div className="text-3xl mb-3">📢</div>

          <p className="text-sm font-medium text-slate-500">
            Active Announcements
          </p>

          <h2 className="text-3xl font-bold text-amber-600 mt-2">
            {loading ? "..." : activeAnnouncements}
          </h2>
        </div>

      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">

        {/* Left and Center Column */}
        <div className="lg:col-span-2 space-y-8">

          {/* Announcements Section */}
          <section className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">

            <h2 className="text-lg font-bold text-slate-900 mb-4">
              University Announcements
            </h2>
            {/* Announcement Filter Buttons */}
<div className="flex flex-wrap gap-2 mb-4">
  {[
    {
      value: "all",
      label: `All (${announcements.length})`,
    },
    {
      value: "important",
      label: `Important (${importantAnnouncements})`,
    },
    {
      value: "normal",
      label: `Normal (${normalAnnouncements})`,
    },
  ].map((filter) => (
    <button
      key={filter.value}
      type="button"
      onClick={() => setAnnouncementFilter(filter.value)}
      aria-pressed={announcementFilter === filter.value}
      className={`px-4 py-2 rounded-lg text-sm font-medium transition-colors ${
        announcementFilter === filter.value
          ? "bg-red-700 text-white"
          : "bg-slate-100 text-slate-600 hover:bg-slate-200"
      }`}
    >
      {filter.label}
    </button>
  ))}
</div>
{/* Display the number of filtered announcements */}
{!loading && (
  <p className="text-xs text-slate-500 mb-4">
    Showing {filteredAnnouncements.length} of{" "}
    {announcements.length} announcements
  </p>
)}

            {loading ? (
              <p className="text-sm text-slate-500">
                Loading announcements...
              </p>
            ) : filteredAnnouncements.length === 0 ? (
              <p className="text-sm text-slate-500">
                No announcements found for this filter.
              </p>
            ) : (
              <div className="space-y-3">
                {filteredAnnouncements.map((item) => (
                  <div
                    key={item.id}
                    className={`p-4 rounded-lg border ${
                      item.is_important
                        ? "bg-amber-50 border-amber-300"
                        : "bg-slate-50 border-slate-200"
                    }`}
                  >
                    <div className="flex items-center justify-between">

                      <h3 className="font-semibold text-slate-900 text-sm">
                        {item.title}
                      </h3>

                      {item.is_important && (
                        <span className="bg-amber-600 text-white text-xs px-2 py-0.5 rounded font-medium">
                          Important
                        </span>
                      )}

                    </div>

                    <p className="text-sm text-slate-600 mt-1">
                      {item.content}
                    </p>
                  </div>
                ))}
              </div>
            )}

          </section>

          {/* Weekly Course Schedule */}
          <section className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">

            <h2 className="text-lg font-bold text-slate-900 mb-4">
              Weekly Course Schedule
            </h2>

            {/* Course Search and Day Filter */}
            <div className="flex flex-col sm:flex-row gap-3 mb-4">

              {/* Search Input */}
              <div className="relative flex-1">

                <svg
                  className="absolute left-3 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400"
                  fill="none"
                  viewBox="0 0 24 24"
                  stroke="currentColor"
                  aria-hidden="true"
                >
                  <circle cx="11" cy="11" r="7" strokeWidth="2" />
                  <path
                    d="M16 16l5 5"
                    strokeWidth="2"
                    strokeLinecap="round"
                  />
                </svg>

                <input
                  type="text"
                  aria-label="Search courses"
                  placeholder="Search by course name or code..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="w-full pl-10 pr-3 py-2.5 border border-slate-300 rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-red-600"
                />

              </div>

              {/* Day Filter Dropdown */}
              <select
                aria-label="Filter courses by day"
                value={selectedDay}
                onChange={(e) => setSelectedDay(e.target.value)}
                className="px-3 py-2.5 border border-slate-300 rounded-lg bg-white text-sm text-slate-700 focus:outline-none focus:ring-2 focus:ring-red-600"
              >
                <option value="All Days">All Days</option>
                <option value="Monday">Monday</option>
                <option value="Tuesday">Tuesday</option>
                <option value="Wednesday">Wednesday</option>
                <option value="Thursday">Thursday</option>
                <option value="Friday">Friday</option>
                <option value="Saturday">Saturday</option>
                <option value="Sunday">Sunday</option>
              </select>

              {/* Reset Filters Button */}
              <button
                type="button"
                onClick={resetFilters}
                className="px-4 py-2.5 border border-slate-300 rounded-lg text-sm font-medium text-slate-600 hover:bg-slate-100 transition-colors"
              >
                Reset Filters
              </button>

            </div>

            {/* Display Filtered Course Count */}
            <p className="text-sm text-slate-500 mb-4">
              {loading
                ? "Loading courses..."
                : `Showing ${filteredCourses.length} of ${courses.length} courses`}
            </p>

            {/* Course Table */}
            {loading ? (
              <p className="text-sm text-slate-500">
                Please wait...
              </p>
            ) : filteredCourses.length === 0 ? (

              /* No Results Message */
              <div className="text-center py-10 bg-slate-50 rounded-lg border border-slate-200">

                <div className="text-3xl mb-3">🔍</div>

                <h3 className="font-semibold text-slate-800">
                  No Results Found
                </h3>

                <p className="text-sm text-slate-500 mt-2">
                  Try a different course name, code or day.
                </p>

                <button
                  type="button"
                  onClick={resetFilters}
                  className="mt-4 text-sm font-medium text-red-700 hover:underline"
                >
                  Clear all filters
                </button>

              </div>

            ) : (

              <div className="overflow-x-auto">

                <table className="w-full text-left border-collapse text-sm">

                  <thead>
                    <tr className="border-b border-slate-200 text-slate-500">
                      <th className="py-2.5 px-3">Code</th>
                      <th className="py-2.5 px-3">Course Name</th>
                      <th className="py-2.5 px-3">Day & Time</th>
                      <th className="py-2.5 px-3">Classroom</th>
                      <th className="py-2.5 px-3">Instructor</th>
                    </tr>
                  </thead>

                  <tbody className="divide-y divide-slate-100">

                    {filteredCourses.map((course) => (
                      <tr
                        key={course.id}
                        className="hover:bg-slate-50"
                      >
                        <td className="py-3 px-3 font-bold text-red-700">
                          {course.code}
                        </td>

                        <td className="py-3 px-3 font-medium text-slate-800">
                          {course.name}
                        </td>

                        <td className="py-3 px-3 text-slate-600">
                          {course.day} ({course.start_time} - {course.end_time})
                        </td>

                        <td className="py-3 px-3 text-slate-600">
                          <Link
                            href={`/pages/map?building=${encodeURIComponent(buildingCodeFor(course.classroom))}`}
                            className="text-red-700 hover:underline"
                            title="Show on campus map"
                          >
                            {course.classroom}
                          </Link>
                        </td>

                        <td className="py-3 px-3 text-slate-600">
                          {course.instructor}
                        </td>

                      </tr>
                    ))}

                  </tbody>
                </table>

              </div>

            )}

          </section>

          {/* Exam Timetable */}
<section className="bg-white rounded-xl shadow-sm border border-slate-200 p-6">

  <h2 className="text-lg font-bold text-slate-900 mb-4">
    Exam Timetable
  </h2>

  {loading ? (
    <p className="text-sm text-slate-500">
      Loading exams...
    </p>
  ) : exams.length === 0 ? (
    <div className="text-center py-8">
      <div className="text-3xl mb-3">📅</div>

      <p className="text-sm text-slate-500">
        No scheduled exams.
      </p>
    </div>
  ) : (
    <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">

      {exams.map((exam) => {
        const countdown = getExamCountdown(exam);

        return (
          <div
            key={exam.id}
            className="p-4 rounded-lg border border-slate-200 bg-slate-50 hover:shadow-md transition-shadow"
          >

            {/* Course Code and Exam Type */}
            <div className="flex items-center justify-between mb-2">

              <span className="font-bold text-red-700 text-sm">
                {exam.course_code}
              </span>

              <span className="text-xs font-semibold bg-slate-200 text-slate-800 px-2 py-1 rounded">
                {exam.exam_type}
              </span>

            </div>

            {/* Course Name */}
            <p className="text-sm font-semibold text-slate-800 mb-4">
              {exam.course_name}
            </p>

            {/* Exam Information */}
            <div className="space-y-2 text-sm text-slate-600">

              <p>
                📅 Date: <strong>{exam.exam_date}</strong>
              </p>

              <p>
                🕒 Time: <strong>{exam.exam_time}</strong>
              </p>

              <p>
                📍 Classroom: <strong>{exam.classroom}</strong>
              </p>

            </div>

            {/* Exam Countdown */}
            <div className="mt-4 pt-3 border-t border-slate-200">

              <div
                className={`flex items-center justify-center gap-2 px-3 py-2 rounded-lg text-sm font-semibold ${countdown.style}`}
              >
                <span>⏳</span>

                <span>{countdown.text}</span>
              </div>

            </div>

          </div>
        );
      })}

    </div>
  )}

</section>

        </div>

        {/* Right Column: Live AI Chatbot Assistant */}
        <div className="lg:col-span-1">
          <ChatbotWidget />
        </div>

      </div>

    </Layout>
  );
}
