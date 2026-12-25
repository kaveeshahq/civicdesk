import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { api, ApiError, buildUrl, fileNameFrom, isSignedOut, lastBackendRequestAt, readCookie } from "./client";

type FetchCall = [string, RequestInit];

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

function problem(status: number, code: string, extra: Record<string, unknown> = {}): Response {
  return new Response(JSON.stringify({ status, code, detail: `detail of ${code}`, requestId: "req-1", ...extra }), {
    status,
    headers: { "Content-Type": "application/problem+json" },
  });
}

const fetchMock = vi.fn<(url: string, init: RequestInit) => Promise<Response>>();

function calls(): FetchCall[] {
  return fetchMock.mock.calls as FetchCall[];
}

function header(call: FetchCall, name: string): string | undefined {
  return (call[1].headers as Record<string, string>)[name];
}

beforeEach(() => {
  fetchMock.mockReset();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("reading", () => {
  it("asks under /api/v1 and answers the parsed JSON", async () => {
    fetchMock.mockResolvedValueOnce(json(200, { id: "u1" }));

    await expect(api.get("/auth/me")).resolves.toEqual({ id: "u1" });

    const [url, init] = calls()[0];
    expect(url).toBe("/api/v1/auth/me");
    expect(init.method).toBe("GET");
    expect(init.credentials).toBe("same-origin");
    expect(header(calls()[0], "X-XSRF-TOKEN")).toBeUndefined();
    expect(header(calls()[0], "Content-Type")).toBeUndefined();
  });

  it("leaves empty filters out of the address", () => {
    expect(buildUrl("/x", { page: 0, size: 20, read: false, q: "", status: undefined, type: null })).toBe(
      "/api/v1/x?page=0&size=20&read=false",
    );
    expect(buildUrl("/x")).toBe("/api/v1/x");
  });

  it("notes when the backend was last asked", async () => {
    fetchMock.mockResolvedValueOnce(json(200, {}));
    const before = Date.now();
    await api.get("/auth/me");
    expect(lastBackendRequestAt()).toBeGreaterThanOrEqual(before);
  });
});

describe("changing", () => {
  it("sends the CSRF token from the cookie and declares JSON", async () => {
    document.cookie = "XSRF-TOKEN=token-from-cookie; path=/";
    fetchMock.mockResolvedValueOnce(json(200, { ok: true }));

    await api.post("/auth/login", { email: "a@b.lk", password: "secret" });

    expect(calls()).toHaveLength(1);
    const [url, init] = calls()[0];
    expect(url).toBe("/api/v1/auth/login");
    expect(header(calls()[0], "X-XSRF-TOKEN")).toBe("token-from-cookie");
    expect(header(calls()[0], "Content-Type")).toBe("application/json");
    expect(init.body).toBe(JSON.stringify({ email: "a@b.lk", password: "secret" }));
  });

  it("declares JSON even when there is nothing to send, as the backend insists", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    fetchMock.mockResolvedValueOnce(new Response(null, { status: 204 }));

    await expect(api.post("/auth/logout")).resolves.toBeUndefined();

    expect(header(calls()[0], "Content-Type")).toBe("application/json");
    expect(calls()[0][1].body).toBeUndefined();
  });

  it("fetches a token first when there is no cookie yet", async () => {
    fetchMock
      .mockResolvedValueOnce(json(200, { headerName: "X-XSRF-TOKEN", token: "fresh" }))
      .mockResolvedValueOnce(json(200, {}));

    await api.post("/auth/login", {});

    expect(calls()[0][0]).toBe("/api/v1/auth/csrf");
    expect(calls()[1][0]).toBe("/api/v1/auth/login");
    expect(header(calls()[1], "X-XSRF-TOKEN")).toBe("fresh");
  });

  it("gets a new token and tries once more when the old one is refused", async () => {
    document.cookie = "XSRF-TOKEN=stale; path=/";
    fetchMock
      .mockResolvedValueOnce(problem(403, "auth.csrf-token-invalid"))
      .mockResolvedValueOnce(json(200, { headerName: "X-XSRF-TOKEN", token: "renewed" }))
      .mockResolvedValueOnce(json(200, { saved: true }));

    await expect(api.put("/thing", { a: 1 })).resolves.toEqual({ saved: true });

    expect(calls().map(([url]) => url)).toEqual(["/api/v1/thing", "/api/v1/auth/csrf", "/api/v1/thing"]);
    expect(header(calls()[2], "X-XSRF-TOKEN")).toBe("renewed");
  });

  it("does not try again when the refusal is about permission", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    fetchMock.mockResolvedValueOnce(problem(403, "auth.forbidden"));

    await expect(api.post("/thing")).rejects.toMatchObject({ status: 403, code: "auth.forbidden" });
    expect(calls()).toHaveLength(1);
  });

  it("sends a file as a form, without calling it JSON", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    fetchMock.mockResolvedValueOnce(json(201, { id: "f1" }));
    const form = new FormData();
    form.append("file", new Blob(["x"]), "x.txt");

    await api.post("/letters/1/files", form);

    expect(header(calls()[0], "Content-Type")).toBeUndefined();
    expect(header(calls()[0], "X-XSRF-TOKEN")).toBe("t");
    expect(calls()[0][1].body).toBe(form);
  });
});

describe("failing", () => {
  it("turns a problem document into an ApiError with its code and field messages", async () => {
    fetchMock.mockResolvedValueOnce(
      problem(400, "validation.failed", { errors: [{ field: "name", message: "must not be blank" }] }),
    );

    const error = await api.get("/x").catch((caught: unknown) => caught);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({
      status: 400,
      code: "validation.failed",
      detail: "detail of validation.failed",
      requestId: "req-1",
      fieldErrors: [{ field: "name", message: "must not be blank" }],
    });
  });

  it("knows a signed-out answer from a wrong password", async () => {
    fetchMock.mockResolvedValueOnce(problem(401, "auth.unauthenticated"));
    const signedOut = await api.get("/auth/me").catch((caught: unknown) => caught);
    expect(isSignedOut(signedOut)).toBe(true);

    document.cookie = "XSRF-TOKEN=t; path=/";
    fetchMock.mockResolvedValueOnce(problem(401, "auth.invalid-credentials"));
    const wrongPassword = await api.post("/auth/login", {}).catch((caught: unknown) => caught);
    expect(isSignedOut(wrongPassword)).toBe(false);
  });

  it("says the server is unreachable when the answer is not a problem document", async () => {
    fetchMock.mockResolvedValueOnce(new Response("Internal Server Error", { status: 500 }));

    await expect(api.get("/x")).rejects.toMatchObject({ status: 500, code: "server.unreachable" });
  });

  it("says offline when the request never got out", async () => {
    fetchMock.mockRejectedValueOnce(new TypeError("Failed to fetch"));

    await expect(api.get("/x")).rejects.toMatchObject({ status: 0, code: "network.offline" });
  });

  it("lets a cancelled request stay cancelled", async () => {
    fetchMock.mockRejectedValueOnce(new DOMException("Aborted", "AbortError"));

    await expect(api.get("/x")).rejects.toMatchObject({ name: "AbortError" });
  });
});

describe("readCookie", () => {
  it("finds one cookie among several", () => {
    expect(readCookie("XSRF-TOKEN", "a=1; XSRF-TOKEN=abc%3D; b=2")).toBe("abc=");
    expect(readCookie("XSRF-TOKEN", "a=1; b=2")).toBeNull();
    expect(readCookie("XSRF-TOKEN", "")).toBeNull();
  });

  it("is not fooled by a cookie whose name merely ends the same", () => {
    expect(readCookie("TOKEN", "XSRF-TOKEN=abc")).toBeNull();
  });
});

describe("the name a download asks to be saved under", () => {
  it("prefers the form that can carry any script", () => {
    expect(fileNameFrom("attachment; filename=\"_____.pdf\"; filename*=UTF-8''%E0%B6%BD%E0%B7%92%E0%B6%B4%E0%B7%92%E0%B6%BA.pdf")).toBe("ලිපිය.pdf");
    expect(fileNameFrom("attachment; filename*=utf-8''scan%20of%20letter.pdf")).toBe("scan of letter.pdf");
  });

  it("falls back to the plain name, quoted or not", () => {
    expect(fileNameFrom("attachment; filename=\"gate pass.jpg\"")).toBe("gate pass.jpg");
    expect(fileNameFrom("attachment; filename=\"a \\\"quoted\\\" name.png\"")).toBe("a \"quoted\" name.png");
    expect(fileNameFrom("attachment; filename=scan.pdf")).toBe("scan.pdf");
    expect(fileNameFrom("attachment; filename=\"plain.pdf\"; filename*=UTF-8''%E0%A4%A")).toBe("plain.pdf");
  });

  it("says nothing when no name was sent", () => {
    expect(fileNameFrom(null)).toBeNull();
    expect(fileNameFrom("attachment")).toBeNull();
    expect(fileNameFrom("attachment; filename=\"\"")).toBeNull();
  });
});

describe("downloading a file", () => {
  it("asks for any kind of content and hands back the bytes with their name", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response("%PDF-1.7", {
        status: 200,
        headers: { "Content-Type": "application/pdf", "Content-Disposition": "attachment; filename=\"scan.pdf\"" },
      }),
    );

    const file = await api.download("/institutions/i1/letters/l1/files/f1/content");

    const [, init] = fetchMock.mock.calls[0] as FetchCall;
    expect(new Headers(init.headers).get("Accept")).toBe("*/*");
    expect(file.fileName).toBe("scan.pdf");
    expect(await file.blob.text()).toBe("%PDF-1.7");
  });

  it("turns a refusal into the same kind of error as any other request", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ status: 404, code: "letter.file-not-found", detail: "No such file." }), {
        status: 404,
        headers: { "Content-Type": "application/problem+json" },
      }),
    );

    await expect(api.download("/x")).rejects.toMatchObject({ status: 404, code: "letter.file-not-found" });
  });
});
