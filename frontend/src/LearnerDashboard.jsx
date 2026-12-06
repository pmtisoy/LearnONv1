import { useEffect, useRef, useState } from "react";
import LearningContent from "./LearningContent.jsx";

export default function LearnerDashboard({
  dashboard,
  selectedCourseId,
  onEnroll,
  submitting,
  csrf,
  onQuizProgressChange,
}) {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState('');
  const [view, setView] = useState('all');
  const allCourses = [...(dashboard?.courses ?? []), ...(dashboard?.enrollments ?? []).map(e => e.course)];
  const categories = [...new Set(allCourses.map(c => c.category).filter(Boolean))].sort();
  const matches = course => (!category || course.category === category) && `${course.title} ${course.description ?? ''} ${course.teacherName ?? ''} ${course.category ?? ''}`.toLowerCase().includes(search.toLowerCase().trim());
  const enrollments = dashboard?.enrollments ?? [];
  const enrolledCourseIds = new Set(enrollments.map((entry) => entry.course.id));
  const availableCourses = (dashboard?.courses ?? []).filter(
    (course) => !enrolledCourseIds.has(course.id),
  );
  const progressByCourseId = dashboard?.progressByCourseId ?? new Map();
  const selectedEnrollment = enrollments.find(
    (enrollment) => enrollment.course.id === selectedCourseId,
  );
  const selectedCourse = selectedEnrollment?.course
    ?? (dashboard?.courses ?? []).find((course) => course.id === selectedCourseId);

  if (selectedCourseId !== null) {
    if (!selectedCourse) {
      return (
        <section className="learner-course-page">
          <a className="back-link" href="#">← Back to courses</a>
          <p className="empty-state">This course is unavailable.</p>
        </section>
      );
    }

    return (
      <LearnerCoursePage
        course={selectedCourse}
        enrolled={Boolean(selectedEnrollment)}
        progress={progressByCourseId.get(selectedCourse.id)}
        onEnroll={onEnroll}
        submitting={submitting}
        csrf={csrf}
        onQuizProgressChange={onQuizProgressChange}
      />
    );
  }

  return (
    <div className="role-dashboard">
      <div className="catalog-filters" role="search" aria-label="Find courses">
        <label className="field">Search courses<input type="search" value={search} onChange={e => setSearch(e.target.value)} placeholder="Title, teacher or keyword" /></label>
        <label className="field">Category<select value={category} onChange={e => setCategory(e.target.value)}><option value="">All categories</option>{categories.map(c => <option key={c}>{c}</option>)}</select></label>
        <label className="field">Show<select value={view} onChange={e => setView(e.target.value)}><option value="all">All courses</option><option value="enrolled">Enrolled</option><option value="available">Available to enroll</option></select></label>
      </div>
      {allCourses.length > 0 && !allCourses.some(matches) && <p className="empty-state">No courses match your filters.</p>}
      {view !== "available" && <section className="dashboard-section">
        <div className="section-heading">
          <div>
            <h3>My courses <span className="count-pill">{enrollments.length}</span></h3>
          </div>
        </div>
        {enrollments.length === 0 ? (
          <p className="empty-state">You haven’t enrolled in a course yet. Find a course below to get started.</p>
        ) : (
          <div className="learner-course-list">
            {enrollments.filter(e => matches(e.course)).map((enrollment) => (
              <CourseLink
                course={enrollment.course}
                percentage={Math.round(progressByCourseId.get(enrollment.course.id)?.completionPercentage ?? 0)}
                key={enrollment.id}
              />
            ))}
          </div>
        )}
      </section>}

      {view !== "enrolled" && <section className="dashboard-section">
        <div className="section-heading">
          <div>
            <h3>Explore courses</h3>
          </div>
        </div>
        {availableCourses.length === 0 ? (
          <p className="empty-state">
            {enrollments.length ? "You’re enrolled in every available course." : "No published courses are available yet."}
          </p>
        ) : (
          <div className="learner-course-list">
            {availableCourses.filter(matches).map((course) => (
              <CourseLink course={course} key={course.id} />
            ))}
          </div>
        )}
      </section>}
    </div>
  );
}

function CourseLink({ course, percentage }) {
  return (
    <a className="learner-course-link" href={`#/courses/${course.id}`}>
      <div>
        <strong>{course.title}</strong>
        {course.archived && <span className="status-pill">Archived · Read only</span>}
        {course.category && <span>{course.category}</span>}
        {course.teacherName && <span>{course.teacherName}</span>}
        {percentage !== undefined && <span>{percentage}% complete</span>}
      </div>
      <span className="course-link-arrow" aria-hidden="true">›</span>
    </a>
  );
}

function LearnerCoursePage({
  course,
  enrolled,
  progress,
  onEnroll,
  submitting,
  csrf,
  onQuizProgressChange,
}) {
  const percentage = Math.round(progress?.completionPercentage ?? 0);
  const heading = useRef(null);
  useEffect(() => {
    heading.current?.focus();
    document.title = `${course.title} | LearnOn`;
  }, [course.id, course.title]);

  return (
    <section className="learner-course-page">
      <a className="back-link" href="#">← Back to courses</a>
      <header className="learner-course-heading">
        <h2 ref={heading} tabIndex={-1}>{course.title}</h2>
        <p>Teacher: {course.teacherName || "Not specified"}</p>
        {course.description && <p className="course-description">{course.description}</p>}
      </header>

      {course.archived && <p className="alert" role="status">This course is archived. You can read its content, but learning activity is read only.</p>}
      {enrolled ? (
        <>
          <section className="course-progress-panel" aria-labelledby="course-progress-title">
            <div className="progress-label">
              <strong id="course-progress-title">Your progress</strong>
              <strong>{percentage}%</strong>
            </div>
            <div className="progress-track" role="progressbar" aria-labelledby="course-progress-title" aria-valuenow={percentage}>
              <span style={{ width: `${percentage}%` }} />
            </div>
            <span className="progress-caption">
              {progress?.completedLessons ?? 0} of {progress?.totalLessons ?? 0} lessons completed
            </span>
            <span className="progress-caption">
              {progress?.completedQuizzes ?? 0} of {progress?.totalQuizzes ?? 0} quizzes completed
            </span>
            {!course.archived && progress?.nextModuleId && (
              <button type="button" className="button button-primary small-button" onClick={() => {
                const lesson = document.getElementById(`module-${progress.nextModuleId}`);
                if (lesson) { lesson.open = true; lesson.querySelector('summary')?.focus(); lesson.scrollIntoView({ block: 'center' }); }
              }}>Continue learning: {progress.nextModuleTitle}</button>
            )}

          </section>
          <LearningContent
            key={course.id}
            courseId={course.id}
            role="LEARNER"
            archived={course.archived}
            csrf={csrf}
            onQuizProgressChange={onQuizProgressChange}
          />
        </>
      ) : (
        <div className="course-enrollment-panel">
          <p>Enroll in this course to access its lessons and track your progress.</p>
          <button
            className="button button-primary small-button"
            type="button"
            onClick={() => onEnroll(course.id)}
            disabled={submitting || course.archived}
          >
            Enroll in course
          </button>
        </div>
      )}
    </section>
  );
}

