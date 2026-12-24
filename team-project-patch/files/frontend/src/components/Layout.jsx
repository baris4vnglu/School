/**
 * WBS 3.1 - University Portal Layout & Responsive Navigation Component
 * Owner: Rabia Basan (20230147)
 */
import Link from "next/link";
import { useRouter } from "next/router";
import { clearAuthSession } from "../lib/api";

export default function Layout({ user, children }) {
  const router = useRouter();

  // Clear authentication session and redirect to login
  const handleLogout = () => {
    clearAuthSession();
    router.push("/pages/login");
  };

  return (
    <div className="min-h-screen flex flex-col bg-slate-50">

      {/* Responsive Header */}
      <header className="bg-slate-900 text-white shadow-md">

        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-4 flex flex-col xl:flex-row xl:items-center xl:justify-between gap-4">

          {/* University Portal Logo and Title */}
          <div className="flex items-center gap-3">

            <span className="bg-red-700 text-white font-bold px-2.5 py-1 rounded text-sm shrink-0">
              SWE488
            </span>

            <span className="font-semibold text-sm sm:text-lg tracking-tight">
              AI-Powered University Student Assistant
            </span>

          </div>

          {/* Navigation Menu */}
          {user && (
            <nav className="flex flex-wrap items-center gap-3 sm:gap-4 text-sm">

              {/* Dashboard Link */}
              <Link
                href="/pages/dashboard"
                className="hover:text-red-400 transition-colors"
              >
                Student Dashboard
              </Link>

              {/* Campus Map Link */}
              <Link
                href="/pages/map"
                className="hover:text-red-400 transition-colors"
              >
                Campus Map
              </Link>

              {/* Admin Panel Link */}
              {user.is_staff && (
                <Link
                  href="/pages/admin"
                  className="bg-amber-600 hover:bg-amber-500 px-3 py-1.5 rounded font-medium transition-colors"
                >
                  Admin Panel
                </Link>
              )}

              {/* Student Profile Badge */}
              <div className="bg-slate-800 border border-slate-700 rounded-lg px-3 py-2">

                {/* Student Name and Number */}
                <p className="text-sm font-medium text-white">
                  {user.full_name} ({user.student_number})
                </p>

                {/* Academic Information */}
                <div className="flex flex-wrap items-center gap-2 mt-1">

                  {/* Department Badge */}
                  <span className="bg-blue-900 text-blue-200 text-xs px-2 py-0.5 rounded">
                    {user.department || "Department unavailable"}
                  </span>

                  {/* Academic Year Badge */}
                  <span className="bg-slate-700 text-slate-200 text-xs px-2 py-0.5 rounded">
                    {user.grade_year
                      ? `Year ${user.grade_year}`
                      : "Year unavailable"}
                  </span>

                </div>

              </div>

              {/* Logout Button */}
              <button
                type="button"
                onClick={handleLogout}
                className="text-red-300 hover:text-white font-medium transition-colors"
              >
                Logout
              </button>

            </nav>
          )}

        </div>

      </header>

      {/* Main Page Content */}
      <main className="flex-1 max-w-7xl w-full min-w-0 mx-auto px-4 sm:px-6 lg:px-8 py-4 sm:py-8">
        {children}
      </main>

      {/* Responsive Footer */}
      <footer className="bg-white border-t border-slate-200 px-4 py-4 text-center text-xs text-slate-500">
        SWE488 Software Implementation Project &bull; AI-Powered University Student Assistant (2026)
      </footer>

    </div>
  );
}