import { test, expect } from '@playwright/test';

async function mockApi(page, role = 'LEARNER', archived = false) {
  const course = { id: 1, title: 'Learning together', description: 'A demo course', teacherName: 'Alex Teacher', published: !archived, archived };
  const user = { id: 2, firstName: 'Sam', lastName: 'Learner', email: 'sam@example.com', role };
  const modules = [
    { id: 10, title: 'First lesson', type: 'TEXT', content: 'Start here.', position: 0, completed: false },
    { id: 11, title: 'Second lesson', type: 'TEXT', content: 'Keep learning.', position: 1, completed: false },
  ];
  const dueAt = new Date(Date.now() + 3600000).toISOString();
  const quiz = { id: 20, title: 'Check understanding', questionCount: 1, dueAt, attempted: true, status: 'IN_PROGRESS' };
  const attempt = { quizId: 20, title: quiz.title, dueAt, graded: false, submitted: false, questions: [{ id: 30, prompt: 'Choose your answer', choices: ['First answer', 'Second answer', 'Third answer', 'Fourth answer'], selectedChoice: null }] };
  const calls = [];
  const progress = () => ({ course, completedLessons: modules.filter(m => m.completed).length, totalLessons: 2, completedQuizzes: 0, totalQuizzes: 1, completionPercentage: modules[0].completed ? 33 : 0, nextModuleId: modules.find(m => !m.completed)?.id, nextModuleTitle: modules.find(m => !m.completed)?.title });
  await page.route('**/api/**', async route => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    const body = req.postDataJSON();
    calls.push({ path, method: req.method(), body });
    let data;
    if (path === '/api/auth/csrf') data = { headerName: 'X-CSRF-TOKEN', token: 'demo' };
    else if (path === '/api/notifications') data = [];
    else if (path === '/api/auth/me') data = user;
    else if (path === '/api/courses/owned' || path === '/api/courses/published') data = [course];
    else if (path === '/api/enrollments/user/2' || path === '/api/enrollments/course/1') data = [{ id: 5, user, course }];
    else if (path.startsWith('/api/progress/')) data = [progress()];
    else if (path === '/api/courses/1/modules/order') { const ordered = body.moduleIds.map(id => modules.find(m => m.id === id)); modules.splice(0, 2, ...ordered); data = modules; }
    else if (path === '/api/courses/1/modules') data = modules;
    else if (path === '/api/courses/1/quizzes') data = [quiz];
    else if (path === '/api/courses/1' && req.method() === 'PUT') { Object.assign(course, body); data = course; }
    else if (path === '/api/courses/1/archive') { Object.assign(course, { archived: body.archived, published: false }); data = course; }
    else if (path === '/api/courses/1/results') data = { courseId: 1, quizzes: [quiz], learners: [{ ...user, userId: 2, ...progress(), quizResults: [{ quizId: 20, status: 'SUBMITTED', score: null, totalQuestions: 1 }] }] };
    else if (path === '/api/modules/10/completion') { modules[0].completed = body.completed; data = progress(); }
    else if (path === '/api/quizzes/20/attempt' || path === '/api/quizzes/20/attempt/submit') {
      if (req.method() === 'PUT') await new Promise(resolve => setTimeout(resolve, 700));
      if (body?.answers) attempt.questions[0].selectedChoice = body.answers.find(a => a.questionId === 30)?.selectedChoice ?? null;
      if (path.endsWith('/submit')) { attempt.submitted = true; attempt.status = 'SUBMITTED'; quiz.submitted = true; quiz.status = 'SUBMITTED'; }
      data = attempt;
    }
    else return route.fulfill({ status: 404, json: { message: `Unhandled mock: ${path}` } });
    await route.fulfill({ json: data });
  });
  return { calls, modules, course };
}

test('completion updates progress and continue learning focuses the next module', async ({ page }) => {
  const { calls } = await mockApi(page);
  await page.goto('/#/courses/1');
  await page.locator('#module-10 summary').click();
  await page.getByRole('button', { name: 'Mark First lesson complete' }).click();
  await expect(page.getByText('1 of 2 lessons completed')).toBeVisible();
  await page.getByRole('button', { name: /Continue learning/ }).click();
  await expect(page.getByText('Keep learning.', { exact: true })).toBeVisible();
  expect(calls.some(c => c.path === '/api/modules/10/completion' && c.body.completed)).toBeTruthy();
  expect(calls.some(c => c.path === '/api/progress')).toBeFalsy();
});

test('final submission waits for autosave and sends the latest snapshot', async ({ page }) => {
  const { calls } = await mockApi(page);
  await page.goto('/#/courses/1');
  await page.getByRole('button', { name: 'View attempt' }).click();
  await expect(page.getByText('All answers saved.', { exact: true })).toBeVisible();
  await page.getByLabel('First answer', { exact: true }).check();
  await expect(page.getByText('Answer changes will save shortly.', { exact: true })).toBeVisible();
  await expect.poll(() => calls.some(c => c.method === 'PUT' && c.path.endsWith('/attempt'))).toBeTruthy();
  await expect(page.getByText('Saving answers…', { exact: true })).toBeVisible();
  await page.getByLabel('Second answer', { exact: true }).check();
  await page.getByRole('button', { name: 'Submit quiz', exact: true }).click();
  await expect(page.getByText(/Submitted. Your answers are locked/)).toBeVisible();
  await expect(page.getByLabel('Second answer', { exact: true })).toBeChecked();
  await expect(page.getByLabel('Second answer', { exact: true })).toBeDisabled();
  const writes = calls.filter(c => c.path.includes('/attempt') && c.method !== 'GET');
  expect(writes.at(-1)).toMatchObject({ path: '/api/quizzes/20/attempt/submit', body: { answers: [{ questionId: 30, selectedChoice: 2 }] } });
});

test('a failed pending submission keeps answers and enables an explicit retry', async ({ page }) => {
  const { calls } = await mockApi(page);
  let failed = false;
  await page.route('**/api/quizzes/20/attempt/submit', async route => {
    if (!failed) { failed = true; return route.fulfill({ status: 503, json: { message: 'Connection interrupted.' } }); }
    await route.fallback();
  });
  await page.goto('/#/courses/1');
  await page.getByRole('button', { name: 'View attempt' }).click();
  await page.getByLabel('Fourth answer', { exact: true }).check();
  await page.getByRole('button', { name: 'Submit quiz', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Could not confirm submission');
  await expect(page.getByLabel('Fourth answer', { exact: true })).toBeChecked();
  await expect(page.getByRole('button', { name: 'Submit quiz', exact: true })).toBeEnabled();
  await page.getByRole('button', { name: 'Submit quiz', exact: true }).click();
  await expect(page.getByText(/Submitted. Your answers are locked/)).toBeVisible();
  expect(calls.filter(c => c.method === 'PUT' && c.path.endsWith('/attempt'))).toHaveLength(0);
  expect(calls.find(c => c.path.endsWith('/submit')).body.answers).toEqual([{ questionId: 30, selectedChoice: 4 }]);
});

for (const status of [401, 403]) {
  test(`session expiry from ${status} shows global sign-in feedback`, async ({ page }) => {
    await mockApi(page);
    await page.goto('/#/courses/1');
    await page.locator('#module-10 summary').click();
    await page.route('**/api/auth/me', route => route.fulfill({ status: 401, json: { message: 'Unauthorized' } }));
    await page.route('**/api/modules/10/completion', route => route.fulfill({ status, json: { message: 'Request denied' } }));
    await page.getByRole('button', { name: 'Mark First lesson complete' }).click();
    await expect(page.getByRole('alert')).toContainText('Your session expired. Sign in again');
    await expect(page.getByRole('button', { name: 'Sign in', exact: true }).last()).toBeVisible();
    await expect(page.getByLabel('Email address')).toBeVisible();
  });
}

test('teacher archives and restores to draft with all archived editing disabled', async ({ page }) => {
  const { calls } = await mockApi(page, 'TEACHER');
  page.on('dialog', dialog => dialog.accept());
  await page.goto('/#/teacher/courses/1/details');
  await page.getByRole('button', { name: 'Archive course', exact: true }).click();
  await expect(page.getByLabel('Course title (required)')).toBeDisabled();
  await page.getByRole('link', { name: 'Content', exact: true }).click();
  await expect(page.getByRole('button', { name: '+ Add module' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /Move First lesson/ })).toHaveCount(0);
  await page.getByRole('link', { name: 'Details', exact: true }).click();
  await page.getByRole('button', { name: 'Restore course', exact: true }).click();
  await expect(page.getByLabel('Course title (required)')).toBeEnabled();
  await expect(page.getByLabel('Publish so learners can enroll')).not.toBeChecked();
  expect(calls.filter(c => c.path.endsWith('/archive')).map(c => c.body.archived)).toEqual([true, false]);
});

test('learner preview hides correct answers and never starts an attempt', async ({ page }) => {
  const { calls } = await mockApi(page, 'TEACHER');
  await page.route('**/api/quizzes/20', route => route.fulfill({ json: { title: 'Check understanding', questions: [{ id: 30, prompt: 'Preview question', choices: ['One', 'Two', 'Three', 'Four'], correctChoice: 2 }] } }));
  await page.goto('/#/teacher/courses/1/preview');
  await page.getByRole('button', { name: 'Preview questions' }).click();
  await expect(page.getByText('1. Preview question')).toBeVisible();
  await expect(page.getByText('Correct answer', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('radio')).toHaveCount(4);
  await expect(page.getByRole('radio').first()).toBeDisabled();
  expect(calls.some(c => c.method !== 'GET')).toBeFalsy();
});

test('opening retries a lost start response and recovers the existing attempt', async ({ page }) => {
  await mockApi(page);
  await page.route('**/api/courses/1/quizzes', route => route.fulfill({ json: [{ id: 20, title: 'Check understanding', questionCount: 1, attempted: false, dueAt: new Date(Date.now() + 3600000).toISOString() }] }));
  let starts = 0;
  await page.route('**/api/quizzes/20/attempt', async route => {
    if (route.request().method() !== 'POST') return route.fallback();
    starts++;
    return route.fulfill({ status: starts === 1 ? 503 : 409, json: { message: starts === 1 ? 'Connection interrupted.' : 'Attempt already exists.' } });
  });
  await page.goto('/#/courses/1');
  await page.getByRole('button', { name: 'Start quiz' }).click();
  await expect(page.getByRole('alert')).toContainText('Connection interrupted');
  expect(starts).toBe(1);
  await page.getByRole('button', { name: 'Retry opening quiz' }).click();
  await expect(page.getByLabel('First answer', { exact: true })).toBeVisible();
  expect(starts).toBe(2);
});

test('teacher editor reorders modules and presents a semantic roster results table', async ({ page }, testInfo) => {
  const { calls } = await mockApi(page, 'TEACHER');
  await page.goto('/#/teacher/courses/1/content');
  await page.getByRole('button', { name: 'Move First lesson down' }).click();
  await expect.poll(() => calls.find(c => c.path.endsWith('/modules/order'))?.body.moduleIds).toEqual([11, 10]);
  await page.getByRole('link', { name: 'Results', exact: true }).click();
  await expect(page.getByRole('table', { name: 'Learner progress and quiz results' })).toBeVisible();
  await expect(page.getByRole('cell', { name: /Submitted/ })).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath('teacher-results-desktop.png'), fullPage: true });
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByRole('region', { name: 'Learner progress and quiz results' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy();
  await page.getByRole('region', { name: 'Learner progress and quiz results' }).focus();
  await expect(page.getByRole('region', { name: 'Learner progress and quiz results' })).toBeFocused();
  await page.screenshot({ path: testInfo.outputPath('teacher-results-mobile.png'), fullPage: true });
});

test('archived learner content is read only', async ({ page }) => {
  const { calls } = await mockApi(page, 'LEARNER', true);
  await page.goto('/#/courses/1');
  await expect(page.getByText(/This course is archived/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Mark First lesson complete' })).toHaveCount(0);
  await page.getByRole('button', { name: 'View attempt' }).click();
  await expect(page.getByLabel('First answer', { exact: true })).toBeDisabled();
  expect(calls.some(c => c.method !== 'GET')).toBeFalsy();
});


test('display preferences persist and course search filters the catalog', async ({ page }) => {
  await mockApi(page);
  await page.goto('/');
  await page.getByRole('button', { name: 'Dark', exact: true }).click();
  await page.getByRole('combobox', { name: 'Text size', exact: true }).selectOption('larger');
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(page.getByRole('button', { name: 'Dark', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.locator('.display-preferences summary')).toHaveCount(0);
  await page.screenshot({ path: '../target/web-dark-desktop.png', fullPage: true });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: '../target/web-dark-narrow.png', fullPage: true });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('data-text-size', 'larger');
  await page.getByRole('searchbox', { name: 'Search courses' }).fill('no matching course');
  await expect(page.getByText('No courses match your filters.')).toBeVisible();
  await expect(page.getByRole('link', { name: /Learning together/ })).toHaveCount(0);
});

test('quiz author can keep two populated choices or add up to six', async ({ page }) => {
  const { calls } = await mockApi(page, 'TEACHER');
  await page.route('**/api/courses/1/quizzes', async route => {
    if (route.request().method() === 'POST') {
      calls.push({ path: '/api/courses/1/quizzes', method: 'POST', body: route.request().postDataJSON() });
      return route.fulfill({ json: {} });
    }
    await route.fallback();
  });
  await page.goto('/#/teacher/courses/1/content');
  await page.getByRole('button', { name: '+ Create quiz' }).click();
  await page.getByLabel('Quiz title (required)').fill('True or false');
  await page.getByLabel('Due date and time').fill('2099-12-31T23:00');
  await page.getByLabel('Question', { exact: true }).fill('Is this true?');
  await page.getByLabel('Choice 1', { exact: true }).fill('True');
  await page.getByLabel('Choice 2', { exact: true }).fill('False');
  await page.getByRole('button', { name: '+ Add another choice' }).click();
  await page.getByRole('button', { name: '+ Add another choice' }).click();
  await expect(page.getByRole('button', { name: '+ Add another choice' })).toBeDisabled();
  await page.getByRole('button', { name: 'Create quiz', exact: true }).click();
  await expect.poll(() => calls.some(c => c.method === 'POST' && c.body?.title === 'True or false')).toBeTruthy();
  expect(calls.find(c => c.method === 'POST' && c.body?.title === 'True or false').body.questions[0].choices).toEqual(['True', 'False', '', '', '', '']);
});

test('all four elapsed reminders display and can be marked read', async ({ page }) => {
  await mockApi(page);
  let read = false;
  await page.route('**/api/notifications**', route => {
    if (route.request().method() === 'PUT') { read = true; return route.fulfill({ status: 204 }); }
    return route.fulfill({ json: [1, 6, 12, 24].map(hours => ({ key: `reminder-${hours}`, type: 'QUIZ_DEADLINE', courseId: 1, courseTitle: 'Learning together', quizTitle: 'Quiz', hoursBefore: hours, scheduledAt: new Date().toISOString(), dueAt: new Date().toISOString(), read })) });
  });
  await page.goto('/');
  await page.getByText(/Notifications & reminders/).click();
  for (const hours of [1, 6, 12, 24]) await expect(page.getByText(`Quiz: ${hours}-hour reminder`, { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Mark all read' }).click();
  await expect(page.getByText('0 unread')).toBeVisible();
});


test('details save tracks dirty state, retains failed edits and confirms only successful writes', async ({ page }) => {
  const { calls } = await mockApi(page, 'TEACHER');
  let fail = true;
  await page.route('**/api/courses/1', async route => {
    if (fail) { fail = false; return route.fulfill({ status: 503, json: { message: 'Save temporarily unavailable.' } }); }
    await new Promise(resolve => setTimeout(resolve, 400));
    await route.fallback();
  });
  await page.goto('/#/teacher/courses/1/details');
  const title = page.getByLabel('Course title (required)');
  await expect(page.getByText('All changes saved', { exact: true })).toHaveCount(0);
  await expect(title).toHaveAttribute('maxlength', '150');
  await title.fill('Updated course');
  await expect(page.getByText('Unsaved changes', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Save details', exact: true }).click();
  await expect(page.getByText('Save failed. Your edits are still here.')).toBeVisible();
  await expect(title).toHaveValue('Updated course');
  await expect(page.getByText('All changes saved', { exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'Save details', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Saving…', exact: true })).toBeDisabled();
  await expect(page.getByText('All changes saved', { exact: true })).toBeVisible();
  expect(calls.filter(c => c.path === '/api/courses/1' && c.method === 'PUT')).toHaveLength(1);
  await title.fill('Another unsaved edit');
  await expect(page.getByText('All changes saved', { exact: true })).toHaveCount(0);
});

test('unsaved details are protected on internal links, history navigation and account changes', async ({ page }) => {
  const { calls } = await mockApi(page, 'TEACHER');
  await page.goto('/#/teacher/courses/1/content');
  await page.getByRole('link', { name: 'Details', exact: true }).click();
  await page.getByLabel('Course title (required)').fill('Keep this draft');
  let dialogs = 0;
  page.on('dialog', async dialog => { dialogs++; await dialog.dismiss(); });
  await page.getByRole('link', { name: 'Content', exact: true }).click();
  await expect(page.getByLabel('Course title (required)')).toHaveValue('Keep this draft');
  await expect(page).toHaveURL(/details$/);
  await page.goBack();
  await expect(page).toHaveURL(/details$/);
  await expect(page.getByLabel('Course title (required)')).toHaveValue('Keep this draft');
  await page.getByText('Account', { exact: true }).click();
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  expect(calls.some(c => c.path === '/api/auth/logout')).toBeFalsy();
  expect(dialogs).toBe(3);
});

for (const theme of ['dark', 'light']) {
  test(`${theme} teacher layout supports large text and narrow screens`, async ({ page }) => {
    await page.addInitScript(value => { localStorage.setItem('learnon-theme', value); localStorage.setItem('learnon-text-size', 'larger'); }, theme);
    await mockApi(page, 'TEACHER');
    await page.goto('/#/teacher/courses/1/details');
    await expect(page.getByLabel('Category (optional)')).toBeVisible();
    await page.screenshot({ path: `../target/redesign-${theme}-desktop.png`, fullPage: true, animations: 'disabled' });
    const toolbarStart = await page.locator('.editor-toolbar').boundingBox();
    await page.evaluate(y => window.scrollTo(0, y + 20), toolbarStart.y);
    const toolbarScrolled = await page.locator('.editor-toolbar').boundingBox();
    expect(toolbarScrolled.y).toBeGreaterThanOrEqual(0);
    expect(toolbarScrolled.y).toBeLessThanOrEqual(2);
    await page.evaluate(() => window.scrollTo(0, 0));
    for (const width of [390, 320]) {
      await page.setViewportSize({ width, height: 844 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
      const panel = await page.locator('.display-preferences').boundingBox();
      const content = await page.locator('.auth-layout').boundingBox();
      expect(panel.y + panel.height).toBeLessThanOrEqual(content.y + 1);
      const account = await page.locator('.learner-account').boundingBox();
      expect(account.y + account.height).toBeLessThanOrEqual(content.y + 1);
    }
    await page.screenshot({ path: `../target/redesign-${theme}-narrow.png`, fullPage: true, animations: 'disabled' });
    if (theme === 'dark') {
      await expect(page.getByLabel('Course title (required)')).toHaveCSS('background-color', 'rgb(14, 26, 19)');
      await expect(page.getByLabel('Description', { exact: true })).toHaveCSS('background-color', 'rgb(14, 26, 19)');
    }
  });
}

test('empty states use actual counts and keep quiz feedback after the deadline', async ({ page }) => {
  await mockApi(page, 'TEACHER');
  await page.route('**/api/courses/1/modules', route => route.fulfill({ json: [] }));
  await page.route('**/api/courses/1/quizzes', route => route.fulfill({ json: [] }));
  await page.goto('/#/teacher/courses/1/content');
  await expect(page.getByText('0 modules · 0 quizzes', { exact: true })).toBeVisible();
  await expect(page.getByText(/Results and correct answers appear after the deadline/)).toBeVisible();
  await page.screenshot({ path: '../target/redesign-content-empty.png', fullPage: true, animations: 'disabled' });
  await page.getByRole('button', { name: 'Add your first module' }).click();
  await expect(page.getByLabel('Lesson title (required)')).toBeVisible();
  await page.getByLabel('Lesson title (required)').fill('Unsaved lesson');
  page.once('dialog', dialog => dialog.dismiss());
  await page.getByRole('link', { name: 'Results', exact: true }).click();
  await expect(page.getByLabel('Lesson title (required)')).toHaveValue('Unsaved lesson');
});


test('dark sign-in keeps requested copy and compact display settings', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('learnon-theme', 'dark'));
  await mockApi(page);
  await page.route('**/api/auth/me', route => route.fulfill({ status: 401, json: {} }));
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Keep Going and Learn On!' })).toBeVisible();
  await expect(page.getByText(/Even while offline, you can continue to access learning materials and progress through online courses/)).toBeVisible();
  await expect(page.getByLabel('Email address')).toHaveCSS('background-color', 'rgb(14, 26, 19)');
  await expect(page.getByLabel('Email address')).toHaveCSS('padding-left', '42px');
  const panel = await page.locator('.display-preferences').boundingBox();
  const layout = await page.locator('.auth-layout').boundingBox();
  expect(panel.y + panel.height).toBeLessThanOrEqual(layout.y + 1);
  await page.screenshot({ path: '../target/redesign-sign-in.png', fullPage: true, animations: 'disabled' });
});


test('a successful course creation opens content without a discard warning', async ({ page }) => {
  const { course } = await mockApi(page, 'TEACHER');
  await page.route('**/api/courses', async route => {
    Object.assign(course, route.request().postDataJSON(), { id: 3 });
    await route.fulfill({ json: course });
  });
  await page.route('**/api/courses/3/modules', route => route.fulfill({ json: [] }));
  await page.route('**/api/courses/3/quizzes', route => route.fulfill({ json: [] }));
  let dialogs = 0;
  page.on('dialog', async dialog => { dialogs++; await dialog.dismiss(); });
  await page.goto('/');
  await page.getByRole('button', { name: '+ Add course' }).click();
  await page.getByLabel('Course title (required)').fill('A new course');
  await page.getByRole('button', { name: 'Create course', exact: true }).click();
  await expect(page).toHaveURL(/courses\/3\/content$/);
  await expect(page.getByRole('heading', { name: 'A new course', exact: true })).toBeVisible();
  expect(dialogs).toBe(0);
});


test('pointer presses respond without hover lift and keyboard activation stays immediate', async ({ page }) => {
  await mockApi(page, 'TEACHER');
  await page.goto('/#/teacher/courses/1/details');
  const save = page.getByRole('button', { name: 'Save details', exact: true });
  await save.hover();
  await expect(save).toHaveCSS('transform', 'none');
  const box = await save.boundingBox();
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await expect.poll(() => save.evaluate(el => getComputedStyle(el).transform)).not.toBe('none');
  await page.mouse.up();
  await expect(page.getByText('All changes saved', { exact: true })).toBeVisible();
  await save.focus();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Shift+Tab');
  await expect(save).toBeFocused();
  await page.keyboard.down('Space');
  await expect(save).toHaveCSS('transition-duration', '0s');
  await expect(save).toHaveCSS('transform', 'none');
  await page.keyboard.up('Space');
});

test('reduced motion removes press movement and saving keeps action width stable', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await mockApi(page, 'TEACHER');
  let finishSave;
  const pendingSave = new Promise(resolve => { finishSave = resolve; });
  await page.route('**/api/courses/1', async route => { await pendingSave; await route.fallback(); });
  await page.goto('/#/teacher/courses/1/details');
  const save = page.getByRole('button', { name: 'Save details', exact: true });
  const before = await save.boundingBox();
  await page.mouse.move(before.x + before.width / 2, before.y + before.height / 2);
  await page.mouse.down();
  await expect(save).toHaveCSS('transform', 'none');
  await expect(save).toHaveCSS('transition-duration', '0s');
  await page.mouse.up();
  const saving = page.getByRole('button', { name: 'Saving…', exact: true });
  await expect(saving).toBeDisabled();
  const during = await saving.boundingBox();
  expect(Math.abs(before.width - during.width)).toBeLessThan(1);
  finishSave();
  await expect(page.getByText('All changes saved', { exact: true })).toBeVisible();
});

test('touch controls have usable targets without hover movement', async ({ browser }) => {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, baseURL: 'http://127.0.0.1:5185' });
  const page = await context.newPage();
  await mockApi(page, 'TEACHER');
  await page.goto('/#/teacher/courses/1/details');
  const dark = page.getByRole('button', { name: 'Dark', exact: true });
  await dark.tap();
  await expect(dark).toHaveAttribute('aria-pressed', 'true');
  await expect(dark).toHaveCSS('transform', 'none');
  expect((await dark.boundingBox()).height).toBeGreaterThanOrEqual(44);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
  await expect(dark).toHaveCSS('transform', 'none');
  await page.screenshot({ path: '../target/emil-touch.png', fullPage: true, animations: 'disabled' });
  await context.close();
});
