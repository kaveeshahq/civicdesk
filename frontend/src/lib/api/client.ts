/**
 * The one place that talks to the CivicDesk backend.
 *
 * It follows the backend's API conventions (docs/api/conventions.md):
 *  - every path lives under /api/v1, on this app's own address;
 *  - every change is sent as JSON, even when it has no body;
 *  - every change carries the CSRF token, read fresh from its cookie each time;
 *  - every failure is a problem document with a stable `code`.
 */

const API_BASE = "/api/v1";
const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";
const CSRF_PATH = "/auth/csrf";

export type QueryValue = string | number | boolean | null | undefined;
export type QueryParams = Record<string, QueryValue>;

export interface RequestOptions {
  query?: QueryParams;
  body?: unknown;
  signal?: AbortSignal;
}

export interface FieldError {
  field: string;
  message: string;
}

/** What the backend said was wrong, or that it could not be reached at all. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly detail: string | undefined;
  readonly requestId: string | undefined;
  readonly fieldErrors: readonly FieldError[];

  constructor(init: {
    status: number;
    code: string;
    detail?: string;
    requestId?: string;
    fieldErrors?: readonly FieldError[];
  }) {
    super(init.detail ?? init.code);
    this.name = "ApiError";
    this.status = init.status;
    this.code = init.code;
    this.detail = init.detail;
    this.requestId = init.requestId;
    this.fieldErrors = init.fieldErrors ?? [];
  }
}

/** The browser could not reach this app at all: no network, or the request was cut off. */
export const NETWORK_OFFLINE = "network.offline";
/** This app answered, but the backend behind it did not. */
export const SERVER_UNREACHABLE = "server.unreachable";
export const UNAUTHENTICATED = "auth.unauthenticated";
const CSRF_INVALID = "auth.csrf-token-invalid";

export function isApiError(error: unknown, code?: string): error is ApiError {
  return error instanceof ApiError && (code === undefined || error.code === code);
}

/** True when the backend says nobody is signed in (as opposed to a wrong password and the like). */
export function isSignedOut(error: unknown): boolean {
  return isApiError(error, UNAUTHENTICATED);
}

export function readCookie(name: string, cookies: string): string | null {
  for (const part of cookies.split(";")) {
    const [key, ...rest] = part.trim().split("=");
    if (key === name) {
      const value = rest.join("=");
      try {
        return decodeURIComponent(value);
      } catch {
        return value;
      }
    }
  }
  return null;
}

export function buildUrl(path: string, query?: QueryParams): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== "") {
      params.set(key, String(value));
    }
  }
  const search = params.toString();
  return `${API_BASE}${path}${search ? `?${search}` : ""}`;
}

let lastRequestAt = 0;

/** When this browser tab last asked the backend for anything; 0 if it never has. */
export function lastBackendRequestAt(): number {
  return lastRequestAt;
}

async function send(
  method: string,
  path: string,
  options: RequestOptions,
  csrf?: string,
  accept = "application/json",
): Promise<Response> {
  const headers: Record<string, string> = { Accept: accept };
  let body: BodyInit | undefined;
  if (method !== "GET") {
    if (options.body instanceof FormData) {
      body = options.body;
    } else {
      // The backend refuses any change that is not declared as JSON, body or no body.
      headers["Content-Type"] = "application/json";
      body = options.body === undefined ? undefined : JSON.stringify(options.body);
    }
    if (csrf) {
      headers[CSRF_HEADER] = csrf;
    }
  }
  lastRequestAt = Date.now();
  try {
    return await fetch(buildUrl(path, options.query), {
      method,
      headers,
      body,
      credentials: "same-origin",
      cache: "no-store",
      signal: options.signal,
    });
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === "AbortError") {
      throw cause;
    }
    throw new ApiError({ status: 0, code: NETWORK_OFFLINE });
  }
}

interface ProblemDocument {
  status?: number;
  detail?: string;
  code?: string;
  requestId?: string;
  errors?: FieldError[];
}

async function readProblem(response: Response): Promise<ApiError> {
  let problem: ProblemDocument | null = null;
  try {
    const parsed: unknown = await response.json();
    if (parsed !== null && typeof parsed === "object") {
      problem = parsed as ProblemDocument;
    }
  } catch {
    // Not JSON: handled below.
  }
  if (!problem || typeof problem.code !== "string") {
    // The backend always answers with a problem document. Anything else means the answer
    // came from something in front of it, which could not get through.
    return new ApiError({ status: response.status, code: SERVER_UNREACHABLE });
  }
  return new ApiError({
    status: response.status,
    code: problem.code,
    detail: typeof problem.detail === "string" ? problem.detail : undefined,
    requestId: typeof problem.requestId === "string" ? problem.requestId : undefined,
    fieldErrors: Array.isArray(problem.errors)
      ? problem.errors.filter((e) => typeof e?.field === "string" && typeof e?.message === "string")
      : [],
  });
}

async function csrfToken(fresh: boolean): Promise<string> {
  if (!fresh) {
    const fromCookie = readCookie(CSRF_COOKIE, document.cookie);
    if (fromCookie) {
      return fromCookie;
    }
  }
  const response = await send("GET", CSRF_PATH, {});
  if (!response.ok) {
    throw await readProblem(response);
  }
  const { token } = (await response.json()) as { token: string };
  return token;
}

async function request<T>(method: string, path: string, options: RequestOptions = {}): Promise<T> {
  const changes = method !== "GET";
  let response = await send(method, path, options, changes ? await csrfToken(false) : undefined);

  if (changes && response.status === 403) {
    // The token is replaced at sign-in and when a session ends. If ours was stale, fetch
    // the new one and try once more, so the person never sees this.
    const problem = await readProblem(response.clone());
    if (problem.code === CSRF_INVALID) {
      response = await send(method, path, options, await csrfToken(true));
    }
  }

  if (!response.ok) {
    throw await readProblem(response);
  }
  if (response.status === 204 || response.headers.get("Content-Length") === "0") {
    return undefined as T;
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/**
 * The name a download asks to be saved under. The backend sends it twice: plainly, and in
 * the form that can carry any script ("filename*"), which is the one to prefer.
 */
export function fileNameFrom(disposition: string | null): string | null {
  if (!disposition) {
    return null;
  }
  const encoded = /filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/.exec(disposition);
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1].trim());
    } catch {
      // Not decodable: fall through to the plain form.
    }
  }
  const plain = /filename\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^;]+))/.exec(disposition);
  if (!plain) {
    return null;
  }
  const name = (plain[1] !== undefined ? plain[1].replace(/\\(.)/g, "$1") : plain[2]).trim();
  return name === "" ? null : name;
}

export interface Download {
  blob: Blob;
  /** The name the backend stored the file under, if it said. */
  fileName: string | null;
}

/** Fetches a file as it was stored. A refusal is a problem document, as everywhere else. */
async function download(path: string, options: Omit<RequestOptions, "body"> = {}): Promise<Download> {
  // Whatever kind of file it is; a refusal still comes as a problem document.
  const response = await send("GET", path, options, undefined, "*/*");
  if (!response.ok) {
    throw await readProblem(response);
  }
  return { blob: await response.blob(), fileName: fileNameFrom(response.headers.get("Content-Disposition")) };
}

export const api = {
  download,
  get: <T>(path: string, options?: Omit<RequestOptions, "body">) => request<T>("GET", path, options),
  post: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "body">) =>
    request<T>("POST", path, { ...options, body }),
  put: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "body">) =>
    request<T>("PUT", path, { ...options, body }),
  patch: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "body">) =>
    request<T>("PATCH", path, { ...options, body }),
  delete: <T>(path: string, options?: Omit<RequestOptions, "body">) => request<T>("DELETE", path, options),
};
