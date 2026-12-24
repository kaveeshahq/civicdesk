import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";

/**
 * Prepares what the browser tests need, through the same API a browser would use: an
 * institution with people in each role, a second institution, a notification, and a few
 * invitations that are still open. Every run makes its own, under a fresh code, so runs
 * never trip over each other.
 */

const STATE_FILE = path.join(__dirname, ".state", "seed.json");

export const PASSWORD = "e2e-correct-horse-battery";

export interface Person {
  email: string;
  displayName: string;
}

export interface Seed {
  tag: string;
  platformAdmin: { email: string; password: string };
  institution: { id: string; code: string; name: string };
  second: { id: string; code: string; name: string };
  pending: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  staff: Person;
  /** Has no account yet: their invitation asks for a password. */
  newcomer: Person & { token: string };
  /** Another newcomer, kept for the phone tests. */
  newcomerMobile: Person & { token: string };
  /** The staff member, invited to the second institution with the account they already have. */
  staffSecondToken: string;
  /** The IT Officer, invited to the second institution in the same way. */
  officerSecondToken: string;
  /** Administrator of an institution that has not been switched on yet. */
  pendingAdmin: Person;
  caseTitle: string;
}

export function loadSeed(): Seed {
  return JSON.parse(readFileSync(STATE_FILE, "utf8")) as Seed;
}

/** A tiny API client that keeps cookies and sends the CSRF token, like a browser. */
class Session {
  private cookies = new Map<string, string>();

  constructor(private readonly baseUrl: string) {}

  private remember(response: Response) {
    for (const cookie of response.headers.getSetCookie()) {
      const [pair] = cookie.split(";");
      const index = pair.indexOf("=");
      const name = pair.slice(0, index).trim();
      const value = pair.slice(index + 1).trim();
      if (value) {
        this.cookies.set(name, value);
      } else {
        this.cookies.delete(name);
      }
    }
  }

  private cookieHeader(): string {
    return [...this.cookies].map(([name, value]) => `${name}=${value}`).join("; ");
  }

  async call<T>(method: string, apiPath: string, body?: unknown): Promise<T> {
    const send = async () => {
      const headers: Record<string, string> = { Accept: "application/json", Cookie: this.cookieHeader() };
      if (method !== "GET") {
        headers["Content-Type"] = "application/json";
        headers["X-XSRF-TOKEN"] = this.cookies.get("XSRF-TOKEN") ?? "";
      }
      const response = await fetch(`${this.baseUrl}/api/v1${apiPath}`, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      this.remember(response);
      return response;
    };
    if (method !== "GET" && !this.cookies.has("XSRF-TOKEN")) {
      this.remember(await fetch(`${this.baseUrl}/api/v1/auth/csrf`, { headers: { Cookie: this.cookieHeader() } }));
    }
    let response = await send();
    if (response.status === 403 && method !== "GET") {
      // The token is replaced at sign-in. Fetch the new one and try once more.
      this.remember(await fetch(`${this.baseUrl}/api/v1/auth/csrf`, { headers: { Cookie: this.cookieHeader() } }));
      response = await send();
    }
    const text = await response.text();
    if (!response.ok) {
      throw new Error(`${method} ${apiPath} answered ${response.status}: ${text}`);
    }
    return (text ? JSON.parse(text) : undefined) as T;
  }

  signIn(email: string, password: string) {
    return this.call("POST", "/auth/login", { email, password });
  }
}

interface Created {
  id: string;
}
interface Invited {
  token: string;
  membershipId: string;
}

export async function seed(baseUrl: string): Promise<Seed> {
  const platformAdmin = {
    email: process.env.E2E_PLATFORM_ADMIN_EMAIL ?? "admin@example.com",
    password: process.env.E2E_PLATFORM_ADMIN_PASSWORD ?? "change-me-at-least-12-chars",
  };
  const tag = Date.now().toString(36).slice(-5).toUpperCase();
  const person = (name: string, displayName: string): Person => ({
    email: `${name}.${tag.toLowerCase()}@e2e.civicdesk.test`,
    displayName,
  });

  const platform = new Session(baseUrl);
  await platform.signIn(platformAdmin.email, platformAdmin.password);

  const accept = (token: string) => new Session(baseUrl).call("POST", "/invitations/accept", { token, password: PASSWORD });

  async function institution(code: string, name: string, administrator: Person, activate = true) {
    const created = await platform.call<Created>("POST", "/platform/institutions", { code, name, type: "OTHER" });
    const invited = await platform.call<Invited>("POST", `/platform/institutions/${created.id}/administrators`, administrator);
    await accept(invited.token);
    if (activate) {
      await platform.call("POST", `/platform/institutions/${created.id}/activate`);
    }
    return { id: created.id, code, name };
  }

  const admin = person("admin", "Anura Perera");
  const officer = person("officer", "Ishara Fernando");
  const staff = person("staff", "Nimal Silva");
  const newcomer = person("newcomer", "Kamala Jayasuriya");
  const newcomerMobile = person("newcomer.mobile", "Ruwan Bandara");
  const secondAdmin = person("second.admin", "Sunil Rathnayake");
  const pendingAdmin = person("pending.admin", "Malini Dissanayake");

  const main = await institution(`E2E${tag}`, `Bureau of Rehabilitation ${tag}`, admin);
  const second = await institution(`E2S${tag}`, `Department of Probation ${tag}`, secondAdmin);
  const pending = await institution(`E2P${tag}`, `Office of New Works ${tag}`, pendingAdmin, false);

  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);
  const invite = (to: Person, role: string, institutionId = main.id, session = asAdmin) =>
    session.call<Invited>("POST", `/institutions/${institutionId}/members/invitations`, {
      email: to.email,
      displayName: to.displayName,
      roles: [role],
    });

  await accept((await invite(officer, "IT_OFFICER")).token);
  await accept((await invite(staff, "STAFF")).token);
  const newcomerInvitation = await invite(newcomer, "STAFF");
  const newcomerMobileInvitation = await invite(newcomerMobile, "STAFF");

  const asSecondAdmin = new Session(baseUrl);
  await asSecondAdmin.signIn(secondAdmin.email, PASSWORD);
  const staffSecond = await invite(staff, "DEPARTMENT_MANAGER", second.id, asSecondAdmin);
  const officerSecond = await invite(officer, "STAFF", second.id, asSecondAdmin);

  // A member of staff reports a case, which tells the IT Officer: one unread notification.
  const caseTitle = `Printer on the second floor will not print (${tag})`;
  const asStaff = new Session(baseUrl);
  await asStaff.signIn(staff.email, PASSWORD);
  await asStaff.call("POST", `/institutions/${main.id}/cases`, {
    type: "EQUIPMENT_REPAIR",
    category: "PRINTER",
    title: caseTitle,
    description: "It shows a paper jam, but there is no paper stuck inside.",
  });

  const result: Seed = {
    tag,
    platformAdmin,
    institution: main,
    second,
    pending,
    admin,
    officer,
    staff,
    newcomer: { ...newcomer, token: newcomerInvitation.token },
    newcomerMobile: { ...newcomerMobile, token: newcomerMobileInvitation.token },
    staffSecondToken: staffSecond.token,
    officerSecondToken: officerSecond.token,
    pendingAdmin,
    caseTitle,
  };
  mkdirSync(path.dirname(STATE_FILE), { recursive: true });
  writeFileSync(STATE_FILE, JSON.stringify(result, null, 2));
  return result;
}
