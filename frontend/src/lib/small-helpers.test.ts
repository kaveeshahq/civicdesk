import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api/client";
import { newPasswordSchema, signInSchema } from "@/lib/auth/sign-in-schema";
import { en } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";
import { createQueryClient, shouldRetry } from "@/lib/query-client";
import { queryKeys } from "@/lib/query-keys";
import { parseThemeChoice, resolveTheme, themeScript } from "@/lib/theme";

describe("fill", () => {
  it("puts values into a text", () => {
    expect(fill("Hello {name}, you have {count} new", { name: "Nimal", count: 3 })).toBe("Hello Nimal, you have 3 new");
  });

  it("leaves a placeholder without a value visible, and inserts values as they are", () => {
    expect(fill("Hello {name}", {})).toBe("Hello {name}");
    expect(fill("Join {institution}", { institution: "{name} & <b>Co</b>" })).toBe("Join {name} & <b>Co</b>");
  });
});

describe("the texts", () => {
  it("fill every placeholder the screens rely on", () => {
    expect(fill(en.invitation.title, { institution: "BOR" })).toBe("Join BOR");
    expect(fill(en.notifications.bellUnread, { count: 3 })).toBe("Notifications, 3 unread");
    expect(fill(en.home.morning, { name: "Nimal" })).toBe("Good morning, Nimal");
  });

  it("have a name for every role and every status the backend knows", () => {
    for (const role of ["INSTITUTION_ADMIN", "IT_OFFICER", "ASSET_MANAGER", "DEPARTMENT_MANAGER", "STAFF"]) {
      expect(en.roles[role]).toBeTruthy();
    }
    for (const status of ["PENDING", "ACTIVE", "SUSPENDED", "DEACTIVATED"]) {
      expect(en.institutionStatus[status]).toBeTruthy();
    }
    for (const status of ["PENDING", "SUSPENDED", "DEACTIVATED"]) {
      expect(en.workspace.notActive[status]).toContain("{name}");
    }
  });
});

describe("the theme", () => {
  it("follows the device unless the person chose", () => {
    expect(resolveTheme("system", true)).toBe("dark");
    expect(resolveTheme("system", false)).toBe("light");
    expect(resolveTheme("light", true)).toBe("light");
    expect(resolveTheme("dark", false)).toBe("dark");
  });

  it("reads a stored choice, and treats anything else as no choice", () => {
    expect(parseThemeChoice("dark")).toBe("dark");
    expect(parseThemeChoice("light")).toBe("light");
    expect(parseThemeChoice(null)).toBe("system");
    expect(parseThemeChoice("purple")).toBe("system");
  });

  it("is applied before the first paint by a script that agrees with the code above", () => {
    const run = (stored: string | null, deviceIsDark: boolean) => {
      window.localStorage.clear();
      if (stored) {
        window.localStorage.setItem("civicdesk.theme", stored);
      }
      window.matchMedia = ((query: string) => ({ matches: deviceIsDark, media: query })) as typeof window.matchMedia;
      document.documentElement.classList.remove("dark");
      new Function(themeScript)();
      return document.documentElement.classList.contains("dark") ? "dark" : "light";
    };
    for (const stored of ["light", "dark", null, "purple"]) {
      for (const deviceIsDark of [true, false]) {
        expect(run(stored, deviceIsDark)).toBe(resolveTheme(parseThemeChoice(stored), deviceIsDark));
      }
    }
  });
});

describe("trying again", () => {
  it("helps when the network or the server stumbled, never when the answer was no", () => {
    expect(shouldRetry(0, new ApiError({ status: 0, code: "network.offline" }))).toBe(true);
    expect(shouldRetry(1, new ApiError({ status: 503, code: "storage.unavailable" }))).toBe(true);
    expect(shouldRetry(2, new ApiError({ status: 503, code: "storage.unavailable" }))).toBe(false);
    expect(shouldRetry(0, new ApiError({ status: 404, code: "case.not-found" }))).toBe(false);
    expect(shouldRetry(0, new ApiError({ status: 401, code: "auth.unauthenticated" }))).toBe(false);
    expect(shouldRetry(0, new Error("a bug"))).toBe(false);
  });
});

describe("the query client", () => {
  const user = { id: "u1", email: "a@b.lk", displayName: "A", platformAdministrator: false };

  async function failWith(client: QueryClient, error: unknown) {
    await client
      .fetchQuery({ queryKey: ["anything"], queryFn: () => Promise.reject(error), retry: false })
      .catch(() => undefined);
  }

  it("notes that nobody is signed in as soon as any request says so", async () => {
    const client = createQueryClient();
    client.setQueryData(queryKeys.me, user);

    await failWith(client, new ApiError({ status: 401, code: "auth.unauthenticated" }));

    expect(client.getQueryData(queryKeys.me)).toBeNull();
  });

  it("keeps the person signed in through any other failure", async () => {
    const client = createQueryClient();
    client.setQueryData(queryKeys.me, user);

    await failWith(client, new ApiError({ status: 401, code: "invitation.sign-in-required" }));
    await failWith(client, new ApiError({ status: 403, code: "auth.forbidden" }));
    await failWith(client, new ApiError({ status: 500, code: "internal.error" }));

    expect(client.getQueryData(queryKeys.me)).toEqual(user);
  });

  it("notes it for a failed change as well", async () => {
    const client = createQueryClient();
    client.setQueryData(queryKeys.me, user);

    await client
      .getMutationCache()
      .build(client, {
        mutationFn: () => Promise.reject(new ApiError({ status: 401, code: "auth.unauthenticated" })),
      })
      .execute(undefined)
      .catch(() => undefined);

    expect(client.getQueryData(queryKeys.me)).toBeNull();
  });
});

describe("the sign-in form", () => {
  const schema = signInSchema(en);

  it("accepts an email and a password, and tidies spaces around the email", () => {
    expect(schema.parse({ email: "  nimal@example.gov.lk ", password: "x" })).toEqual({
      email: "nimal@example.gov.lk",
      password: "x",
    });
  });

  it("says what is missing in plain words", () => {
    const result = schema.safeParse({ email: "", password: "" });
    expect(result.success).toBe(false);
    const messages = result.error?.issues.map((issue) => issue.message);
    expect(messages).toContain(en.login.emailRequired);
    expect(messages).toContain(en.login.passwordRequired);
  });

  it("catches an address that cannot be an email", () => {
    for (const email of ["nimal", "nimal@", "nimal@example", "ni mal@example.lk"]) {
      const result = schema.safeParse({ email, password: "x" });
      expect(result.error?.issues[0]?.message).toBe(en.login.emailInvalid);
    }
  });
});

describe("choosing a password", () => {
  const schema = newPasswordSchema(en);
  const messagesFor = (password: string, confirm: string) =>
    schema.safeParse({ password, confirm }).error?.issues.map((issue) => `${issue.path.join(".")}: ${issue.message}`);

  it("accepts twelve characters or more, typed the same twice", () => {
    expect(schema.safeParse({ password: "correct horse", confirm: "correct horse" }).success).toBe(true);
    expect(schema.safeParse({ password: "a".repeat(200), confirm: "a".repeat(200) }).success).toBe(true);
  });

  it("says how many characters there are when it is too short", () => {
    expect(messagesFor("short", "short")).toEqual(["password: Use at least 12 characters. You have typed 5."]);
  });

  it("refuses more than 200 characters", () => {
    expect(messagesFor("a".repeat(201), "a".repeat(201))).toEqual([`password: ${en.invitation.passwordTooLong}`]);
  });

  it("says when the two are not the same, or the second is missing", () => {
    expect(messagesFor("correct horse", "correct house")).toEqual([`confirm: ${en.invitation.passwordMismatch}`]);
    expect(messagesFor("correct horse", "")).toEqual([`confirm: ${en.invitation.confirmRequired}`]);
  });
});
