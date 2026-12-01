export const SESSION_EXPIRED_MESSAGE = 'Your session expired. Sign in again to continue. Unsaved changes may need to be entered again.';

export async function request(path, options = {}) {
  const { csrf, headers, ...fetchOptions } = options;
  const requestHeaders = new Headers(headers);

  if (csrf) {
    requestHeaders.set(csrf.headerName, csrf.token);
  }

  const response = await fetch(path, {
    credentials: "include",
    ...fetchOptions,
    headers: requestHeaders,
  });
  const contentType = response.headers.get("content-type") ?? "";
  const body = contentType.includes("application/json")
    ? await response.json()
    : null;

  if (!response.ok) {
    const isSessionRequest = !['/api/auth/login', '/api/auth/me', '/api/auth/csrf', '/api/users'].includes(path);
    let sessionExpired = response.status === 401 && isSessionRequest;
    // An expired Spring session can fail CSRF validation before authentication.
    // Distinguish this from a valid session that simply lacks access.
    if (response.status === 403 && isSessionRequest) {
      try { await request('/api/auth/me'); }
      catch (sessionError) { sessionExpired = sessionError.status === 401; }
    }
    if (sessionExpired) {
      window.dispatchEvent(new Event('learnon:session-expired'));
    }
    const error = new Error(
      sessionExpired ? SESSION_EXPIRED_MESSAGE : body?.message ?? body?.detail ?? `Request failed (${response.status}).`,
    );
    error.status = response.status;
    throw error;
  }

  return body;
}

export async function getCsrfToken() {
  return request("/api/auth/csrf");
}
