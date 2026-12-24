import type { ReactNode } from "react";
import { QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { invitationStore } from "@/lib/invitation-token";
import { en } from "@/lib/messages/en";
import { createQueryClient } from "@/lib/query-client";

import { LoginScreen } from "./login-screen";

const replace = vi.fn();
let search = "";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace, push: vi.fn() }),
  useSearchParams: () => new URLSearchParams(search),
}));

const fetchMock = vi.fn<(url: string, init: RequestInit) => Promise<Response>>();

function answer(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status });
}

/** A backend where nobody is signed in, and signing in answers as told. */
function backend(login: () => Response) {
  fetchMock.mockImplementation(async (url) => {
    if (url.endsWith("/auth/me")) {
      return answer(401, { status: 401, code: "auth.unauthenticated" });
    }
    if (url.endsWith("/auth/csrf")) {
      return answer(200, { headerName: "X-XSRF-TOKEN", token: "t" });
    }
    if (url.endsWith("/auth/login")) {
      return login();
    }
    throw new Error(`Unexpected request to ${url}`);
  });
}

function loginRequests() {
  return fetchMock.mock.calls.filter(([url]) => url.endsWith("/auth/login"));
}

function show() {
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={createQueryClient()}>{children}</QueryClientProvider>
  );
  return render(<LoginScreen />, { wrapper });
}

const user = { id: "u1", email: "nimal@example.gov.lk", displayName: "Nimal Silva", platformAdministrator: false };

beforeEach(() => {
  search = "";
  replace.mockReset();
  fetchMock.mockReset();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("the sign-in screen", () => {
  it("says what is missing next to each field, without bothering the backend", async () => {
    backend(() => answer(200, user));
    show();

    await userEvent.click(screen.getByRole("button", { name: en.login.submit }));

    expect(await screen.findByText(en.login.emailRequired)).toBeInTheDocument();
    expect(screen.getByText(en.login.passwordRequired)).toBeInTheDocument();
    expect(screen.getByLabelText(en.login.email)).toHaveAttribute("aria-invalid", "true");
    expect(loginRequests()).toHaveLength(0);
  });

  it("explains a wrong password in plain words and keeps what was typed", async () => {
    backend(() => answer(401, { status: 401, code: "auth.invalid-credentials", detail: "Bad credentials" }));
    show();

    await userEvent.type(screen.getByLabelText(en.login.email), "nimal@example.gov.lk");
    await userEvent.type(screen.getByLabelText(en.login.password), "not-my-password");
    await userEvent.click(screen.getByRole("button", { name: en.login.submit }));

    expect(await screen.findByRole("alert")).toHaveTextContent(en.errors.byCode["auth.invalid-credentials"]);
    expect(screen.getByLabelText(en.login.email)).toHaveValue("nimal@example.gov.lk");
    expect(screen.getByLabelText(en.login.password)).toHaveFocus();
    expect(replace).not.toHaveBeenCalled();
  });

  it("says so when signing in is paused after too many tries", async () => {
    backend(() => answer(429, { status: 429, code: "auth.too-many-attempts" }));
    show();

    await userEvent.type(screen.getByLabelText(en.login.email), "nimal@example.gov.lk");
    await userEvent.type(screen.getByLabelText(en.login.password), "whatever");
    await userEvent.click(screen.getByRole("button", { name: en.login.submit }));

    expect(await screen.findByRole("alert")).toHaveTextContent("paused for 15 minutes");
  });

  it("sends the email and password, then goes on to where the person was heading", async () => {
    search = "next=%2Fi%2Fabc%2Fcases";
    backend(() => answer(200, user));
    show();

    await userEvent.type(screen.getByLabelText(en.login.email), "  nimal@example.gov.lk ");
    await userEvent.type(screen.getByLabelText(en.login.password), "correct horse battery");
    await userEvent.click(screen.getByRole("button", { name: en.login.submit }));

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/i/abc/cases"));
    const [, init] = loginRequests()[0];
    expect(JSON.parse(init.body as string)).toEqual({
      email: "nimal@example.gov.lk",
      password: "correct horse battery",
    });
  });

  it("never follows a link that leads away from the app", async () => {
    search = "next=https%3A%2F%2Fevil.example%2Flogin";
    backend(() => answer(200, user));
    show();

    await userEvent.type(screen.getByLabelText(en.login.email), "nimal@example.gov.lk");
    await userEvent.type(screen.getByLabelText(en.login.password), "correct horse battery");
    await userEvent.click(screen.getByRole("button", { name: en.login.submit }));

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
  });

  it("sends someone who is already signed in straight on", async () => {
    fetchMock.mockResolvedValue(answer(200, user));
    show();

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
  });

  it("can show the password, to check what was typed", async () => {
    backend(() => answer(200, user));
    show();
    const password = screen.getByLabelText(en.login.password);

    expect(password).toHaveAttribute("type", "password");
    await userEvent.click(screen.getByRole("button", { name: en.login.showPassword }));
    expect(password).toHaveAttribute("type", "text");
    await userEvent.click(screen.getByRole("button", { name: en.login.hidePassword }));
    expect(password).toHaveAttribute("type", "password");
  });

  it("tells why the person is here", async () => {
    backend(() => answer(200, user));
    search = "reason=signed-out";
    const { unmount } = show();
    expect(screen.getByRole("status")).toHaveTextContent(en.login.signedOut);
    unmount();

    search = "reason=expired&next=%2Fplatform";
    show();
    expect(screen.getByRole("status")).toHaveTextContent(en.login.sessionEnded);
  });

  it("fills in the address an invitation was sent to", async () => {
    backend(() => answer(200, user));
    invitationStore.save({ token: "tok", email: "kamala@example.gov.lk" });
    search = "next=%2Finvitation";
    show();

    expect(screen.getByLabelText(en.login.email)).toHaveValue("kamala@example.gov.lk");
    expect(screen.getByRole("status")).toHaveTextContent("kamala@example.gov.lk");
  });
});
