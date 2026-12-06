import { useCallback, useEffect, useState } from "react";
import { getCsrfToken, request, SESSION_EXPIRED_MESSAGE } from "./api.js";
import { confirmUnsavedChanges, guardHashNavigation } from "./useUnsavedChanges.js";
import LearnerDashboard from "./LearnerDashboard.jsx";
import DisplayPreferences from "./DisplayPreferences.jsx";
import NotificationsPanel from "./NotificationsPanel.jsx";
import TeacherDashboard from "./TeacherDashboard.jsx";

function getCourseIdFromHash() {
  const match = window.location.hash.match(/^#\/(?:teacher\/)?courses\/(\d+)(?:\/(?:details|content|results|preview))?$/);
  return match ? Number(match[1]) : null;
}

function BrandMark() {
  return (
    <span className="brand-mark" aria-hidden="true">
      <svg viewBox="0 0 32 32" fill="none">
        <path
          d="M7 23.5V10.8c0-1.6 1.8-2.5 3.1-1.5l5.9 4.5 5.9-4.5c1.3-1 3.1-.1 3.1 1.5v12.7"
          stroke="currentColor"
          strokeWidth="2.4"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <path
          d="M10.5 23.5h11"
          stroke="currentColor"
          strokeWidth="2.4"
          strokeLinecap="round"
        />
      </svg>
    </span>
  );
}

function App() {
  const [user, setUser] = useState(null);
  const [csrf, setCsrf] = useState(null);
  const [mode, setMode] = useState("login");
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [dashboard, setDashboard] = useState(null);
  const [dashboardLoading, setDashboardLoading] = useState(false);
  const [dashboardRefresh, setDashboardRefresh] = useState(0);
  const [selectedCourseId, setSelectedCourseId] = useState(getCourseIdFromHash);
  const refreshDashboard = useCallback(() => {
    setDashboardRefresh((value) => value + 1);
  }, []);

  useEffect(() => {
    function syncCourseRoute(event) {
      if (!guardHashNavigation(event)) return;
      setSelectedCourseId(getCourseIdFromHash());
      window.scrollTo(0, 0);
      if (user?.role === "LEARNER") {
        refreshDashboard();
      }
    }

    window.addEventListener("hashchange", syncCourseRoute);
    return () => window.removeEventListener("hashchange", syncCourseRoute);
  }, [user?.role, refreshDashboard]);

  useEffect(() => {
    function expireSession() {
      setUser(null);
      setCsrf(null);
      setDashboard(null);
      setMode("login");
      setNotice("");
      setError(SESSION_EXPIRED_MESSAGE);
      getCsrfToken().then(setCsrf).catch(() => {});
    }
    window.addEventListener("learnon:session-expired", expireSession);
    return () => window.removeEventListener("learnon:session-expired", expireSession);
  }, []);

  useEffect(() => {
    let active = true;

    async function restoreSession() {
      try {
        const token = await getCsrfToken();
        if (active) {
          setCsrf(token);
        }

        try {
          const currentUser = await request("/api/auth/me");
          if (active) {
            setUser(currentUser);
          }
        } catch (sessionError) {
          if (sessionError.status !== 401) {
            throw sessionError;
          }
        }
      } catch {
        if (active) {
          setError("Could not reach LearnOn. Make sure the backend is running, then try again.");
        }
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }

    restoreSession();
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!user) {
      setDashboard(null);
      return undefined;
    }

    let active = true;
    setDashboardLoading(true);

    async function loadDashboard() {
      try {
        if (user.role === "TEACHER") {
          const courses = await request("/api/courses/owned");
          if (active) {
            setDashboard({ role: user.role, courses });
          }
        } else {
          const [courses, enrollments, progress] = await Promise.all([
            request("/api/courses/published"),
            request(`/api/enrollments/user/${user.id}`),
            request(`/api/progress/user/${user.id}`),
          ]);
          if (active) {
            setDashboard({
              role: user.role,
              courses,
              enrollments,
              progressByCourseId: new Map(
                progress.map((record) => [record.course.id, record]),
              ),
            });
          }
        }
      } catch (dashboardError) {
        if (active) {
          setError(dashboardError.message || "Could not load your dashboard.");
        }
      } finally {
        if (active) {
          setDashboardLoading(false);
        }
      }
    }

    loadDashboard();
    return () => {
      active = false;
    };
  }, [user, dashboardRefresh]);

  function showError(message) {
    setNotice("");
    setError(message);
  }

  async function runDashboardAction(action, successMessage) {
    setSubmitting(true);
    setError("");
    setNotice("");
    try {
      const token = csrf ?? await getCsrfToken();
      setCsrf(token);
      await action(token);
      setNotice(successMessage);
      setDashboardRefresh((value) => value + 1);
    } catch (actionError) {
      showError(actionError.message || "The action could not be completed.");
    } finally {
      setSubmitting(false);
    }
  }

  async function changeAccountRole(role) {
    if (!confirmUnsavedChanges()) return;
    await runDashboardAction(async (token) => {
      const updatedUser = await request("/api/auth/role", {
        method: "PUT",
        csrf: token,
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ role }),
      });
      setUser(updatedUser);
      setDashboard(null);
      window.location.hash = "";
    }, `Your account is now in ${role.toLowerCase()} mode.`);
  }

  async function enrollInCourse(courseId) {
    await runDashboardAction(async (token) => {
      await request(`/api/enrollments?userId=${user.id}&courseId=${courseId}`, {
        method: "POST",
        csrf: token,
      });
    }, "You are enrolled in the course.");
  }

  async function handleSubmit(event) {
    event.preventDefault();
    setSubmitting(true);
    setError("");
    setNotice("");

    const formData = new FormData(event.currentTarget);
    const email = String(formData.get("email")).trim().toLowerCase();
    const password = String(formData.get("password"));

    try {
      const token = csrf ?? await getCsrfToken();
      setCsrf(token);

      if (mode === "register") {
        const payload = {
          firstName: String(formData.get("firstName")).trim(),
          lastName: String(formData.get("lastName")).trim(),
          email,
          password,
        };
        await request("/api/users", {
          method: "POST",
          csrf: token,
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload),
        });
        setMode("login");
        setNotice("Your account is ready. Sign in to continue.");
        return;
      }

      await request("/api/auth/login", {
        method: "POST",
        csrf: token,
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({ email, password }),
      });

      const refreshedToken = await getCsrfToken();
      const currentUser = await request("/api/auth/me");
      setCsrf(refreshedToken);
      setUser(currentUser);
    } catch (submitError) {
      if (submitError.status === 401) {
        showError("That email and password combination was not recognized.");
      } else if (submitError.status === 409) {
        showError("An account with that email already exists. Try signing in instead.");
      } else if (submitError.status === 400) {
        showError("Please check your details. Passwords must be at least 8 characters.");
      } else {
        showError(submitError.message || "Something went wrong. Please try again.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleLogout() {
    if (!confirmUnsavedChanges()) return;
    setSubmitting(true);
    setError("");

    try {
      const token = csrf ?? await getCsrfToken();
      await request("/api/auth/logout", { method: "POST", csrf: token });
      setUser(null);
      setCsrf(await getCsrfToken());
      setNotice("You have been signed out.");
    } catch (logoutError) {
      showError(logoutError.message || "Could not sign out. Please try again.");
    } finally {
      setSubmitting(false);
    }
  }

  function changeMode(nextMode) {
    setMode(nextMode);
    setError("");
    setNotice("");
  }

  const isLearner = user?.role === "LEARNER";
  const rolePicker = user && (
    <label className="role-picker">
      <span>Account mode</span>
      <select
        value={user.role}
        onChange={(event) => changeAccountRole(event.target.value)}
        disabled={submitting}
      >
        <option value="LEARNER">Learner</option>
        <option value="TEACHER">Teacher</option>
      </select>
    </label>
  );
  const profile = user && (
    <div className="profile-card dashboard-profile">
      <span className="profile-avatar" aria-hidden="true">
        {user.firstName?.charAt(0)}{user.lastName?.charAt(0)}
      </span>
      <span className="profile-details">
        <strong>{user.firstName} {user.lastName}</strong>
        <span>{user.email}</span>
      </span>
      <button
        className="button button-secondary signout-button"
        type="button"
        onClick={handleLogout}
        disabled={submitting}
      >
        Sign out
      </button>
    </div>
  );

  return (
    <main className={`page-shell${user ? " learner-shell" : " auth-shell"}`}>
      <header className="topbar">
        <a className="brand" href="#" aria-label="LearnOn home">
          <BrandMark />
          <span>learn<span className="brand-on">on</span></span>
        </a>
        <DisplayPreferences />
        {user ? (
          <details className="learner-account">
            <summary>Account</summary>
            <div className="learner-account-panel">
              {profile}
              {rolePicker}
            </div>
          </details>
        ) : <span className="topbar-note">
          {user ? "Your learning space" : "A little progress, every day"}
        </span>}
      </header>

      <section className={`auth-layout${user ? " auth-layout-dashboard" : ""}`}>
        {!user && <div className="story-panel">
          <div className="story-content">
            <div className="eyebrow"><span className="eyebrow-dot" /> YOUR NEXT CHAPTER</div>
            <h1>Keep Going and <em>Learn On!</em></h1>
            <p className="story-copy">
              Make room for new ideas, useful skills, and the kind of progress
              that adds up. Even while offline, you can continue to access learning materials and progress through online courses.
            </p>
            <div className="quote-card">
              <span className="quote-mark">“</span>
              <p>Small steps every day lead to big changes over time.</p>
              <div className="quote-attribution">
                <span className="avatar-stack" aria-hidden="true">
                  <i>A</i><i>M</i><i>J</i>
                </span>
                <span>Good things start here</span>
              </div>
            </div>
          </div>
          <div className="story-decoration story-decoration-one" />
          <div className="story-decoration story-decoration-two" />
          <div className="story-sparkle sparkle-one">✳</div>
          <div className="story-sparkle sparkle-two">✳</div>
          <span className="story-footnote">LEARN SOMETHING. BECOME SOMETHING.</span>
        </div>}

        <div className="form-panel">
          {loading ? (
            <div className="loading-state" role="status">
              <span className="spinner" />
              <span>Opening your learning space…</span>
            </div>
          ) : user ? (
            <div className="dashboard">
              {selectedCourseId === null && <div className="dashboard-heading">
                <div>
                  <h2>Welcome back, {user.firstName}.</h2>
                  {!isLearner && <p className="form-intro">Choose how you want to use LearnOn today.</p>}
                </div>
              </div>}

              {error && <p className="alert alert-error" role="alert">{error}</p>}
              {notice && <p className="alert alert-success" role="status">{notice}</p>}

              {dashboardLoading && dashboard?.role !== user.role ? (
                <div className="loading-state dashboard-loading" role="status">
                  <span className="spinner" />
                  <span>Loading your courses…</span>
                </div>
              ) : user.role === "TEACHER" ? (
                <TeacherDashboard
                  dashboard={dashboard}
                  selectedCourseId={selectedCourseId}
                  submitting={submitting}
                  csrf={csrf}
                  onQuizProgressChange={refreshDashboard}
                />
              ) : (
                <><NotificationsPanel csrf={csrf} refreshToken={dashboardRefresh} />
                <LearnerDashboard
                  dashboard={dashboard}
                  selectedCourseId={selectedCourseId}
                  onEnroll={enrollInCourse}
                  submitting={submitting}
                  csrf={csrf}
                  onQuizProgressChange={refreshDashboard}
                /></>
              )}
            </div>
          ) : (
            <div className="form-card">
              <div className="form-heading">
                <div className="eyebrow">{mode === "login" ? "WELCOME BACK" : "START YOUR JOURNEY"}</div>
                <h2>{mode === "login" ? "Good to see you." : "Create your account."}</h2>
                <p className="form-intro">
                  {mode === "login"
                    ? "Sign in and pick up where you left off."
                    : "A few details and you’re ready to learn."}
                </p>
              </div>

              <div className="mode-switch" role="group" aria-label="Account action">
                <button
                  type="button"
                  aria-pressed={mode === "login"}
                  className={mode === "login" ? "active" : ""}
                  onClick={() => changeMode("login")}
                >
                  Sign in
                </button>
                <button
                  type="button"
                  aria-pressed={mode === "register"}
                  className={mode === "register" ? "active" : ""}
                  onClick={() => changeMode("register")}
                >
                  Create account
                </button>
              </div>

              {error && <p className="alert alert-error" role="alert">{error}</p>}
              {notice && <p className="alert alert-success" role="status">{notice}</p>}

              <form className="auth-form" onSubmit={handleSubmit}>
                {mode === "register" && (
                  <div className="name-row">
                    <label className="field">
                      <span>First name</span>
                      <input name="firstName" type="text" autoComplete="given-name" placeholder="Alex" required maxLength="60" />
                    </label>
                    <label className="field">
                      <span>Last name</span>
                      <input name="lastName" type="text" autoComplete="family-name" placeholder="Santos" required maxLength="60" />
                    </label>
                  </div>
                )}

                <label className="field">
                  <span>Email address</span>
                  <span className="input-wrap">
                    <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
                      <rect x="2.5" y="4" width="15" height="12" rx="2" stroke="currentColor" strokeWidth="1.5" />
                      <path d="m3.5 5 6.5 5 6.5-5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                    <input name="email" type="email" autoComplete="email" placeholder="you@example.com" required maxLength="120" />
                  </span>
                </label>

                <label className="field">
                  <span className="label-line">
                    <span>Password</span>
                    {mode === "login" && <span className="field-hint">At least 8 characters</span>}
                  </span>
                  <span className="input-wrap">
                    <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
                      <rect x="3.5" y="8.5" width="13" height="9" rx="2" stroke="currentColor" strokeWidth="1.5" />
                      <path d="M6.5 8.5V6a3.5 3.5 0 0 1 7 0v2.5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
                      <circle cx="10" cy="12.8" r="1" fill="currentColor" />
                    </svg>
                    <input
                      name="password"
                      type="password"
                      autoComplete={mode === "login" ? "current-password" : "new-password"}
                      placeholder="••••••••"
                      required
                      minLength="8"
                      maxLength="72"
                    />
                  </span>
                  {mode === "register" && <span className="field-hint">Use 8 or more characters.</span>}
                </label>

                <button className="button button-primary" type="submit" disabled={submitting}>
                  {submitting
                    ? (mode === "login" ? "Signing in…" : "Creating account…")
                    : (mode === "login" ? "Sign in" : "Create account")}
                  {!submitting && <span aria-hidden="true">→</span>}
                </button>
              </form>

              <p className="terms-note">
                By continuing, you agree to use LearnOn responsibly and keep your
                account details safe.
              </p>
            </div>
          )}
        </div>
      </section>

      <footer className="page-footer">
        <span>© {new Date().getFullYear()} LearnOn</span>
        <span className="footer-center"><i /> BUILT FOR THE LONG GAME</span>
        <span>Keep growing.</span>
      </footer>
    </main>
  );
}

export default App;
