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
  /** An institution of its own for the tests about cases, so they do not disturb the others. */
  desk: Desk;
  /** And one for the tests about letters and equipment transfers. */
  post: Post;
  /** And one for the tests about the asset register. */
  store: Store;
  /** And one for the tests about incidents, the service status and problems. */
  watch: Watch;
  /** And one for the tests about procurement. */
  depot: Depot;
  /** And one for the tests about reports: nothing else changes it, so its numbers are known. */
  tally: Tally;
}

/**
 * An institution whose numbers are known: four cases (three repairs, one of them closed),
 * four assets in the register and one disposed of, and two maintenance records.
 */
export interface Tally {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  /** Asset Manager. */
  keeper: Person;
  /** Department Manager of Records. */
  manager: Person;
  /** A Department Manager who was placed in no department. */
  floating: Person;
  /** Staff in Records at the head office, with the printer in their care. */
  clerk: Person;
  /** Staff in Finance at the district office. No test signs in as them: their door may be locked. */
  teller: Person;
  records: { id: string; name: string };
  finance: { id: string; name: string };
  headOffice: { id: string; name: string };
  branch: { id: string; name: string };
  /** In Records at the head office. Named by two repairs, and it has a cost. */
  printer: SeededAsset;
  /** In Finance at the district office. Named by one repair, and it has a cost. */
  laptop: SeededAsset;
}

export interface SeededRequest {
  id: string;
  requestNumber: string;
  title: string;
}

/**
 * An institution that is buying things: one request at each stage where somebody has
 * something to do, and one that was rejected.
 */
export interface Depot {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  /** Asset Manager: looks after procurement and the register, but is not IT staff. */
  keeper: Person;
  /** Department Manager of Records. */
  manager: Person;
  /** Staff in Records, who reported the case about the server room. */
  clerk: Person;
  records: { id: string; name: string };
  /** A department with no manager: the administrator decides for it. */
  finance: { id: string; name: string };
  headOffice: { id: string; name: string };
  branch: { id: string; name: string };
  /** Under repair: the battery no longer holds. */
  ups: SeededAsset;
  /** Reported by the clerk; nothing was asked to be bought for it yet. */
  hotCase: SeededCase;
  /** Handed in for Records by the IT Officer: it is the manager's turn. */
  waiting: SeededRequest;
  /** Agreed by Records, with a recommended quotation: it is the administrator's turn. */
  agreed: SeededRequest;
  /** Has its final approval, and is to be ordered. */
  approved: SeededRequest;
  /** On order, and expected three days ago. */
  late: SeededRequest;
  rejected: SeededRequest;
  /** The supplier whose quotation is recommended on every seeded request. */
  supplier: string;
}

export interface SeededCase {
  id: string;
  caseNumber: string;
  title: string;
}

export interface SeededIncident {
  id: string;
  incidentNumber: string;
  title: string;
}

/**
 * An institution where nothing is disrupted right now, but trouble has repeated: one switch
 * that three cases name, and one office where the power failed three times.
 */
export interface Watch {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  secondOfficer: Person;
  /** The second IT Officer as a member, for giving them something to do. */
  secondOfficerMembershipId: string;
  /** Staff at the district office, who reported the case about the network. */
  reporter: Person;
  headOffice: { id: string; name: string };
  branch: { id: string; name: string };
  /** The network switch of the district office. */
  switch: SeededAsset;
  /** Three cases that name the switch, written down by the IT Officer. */
  switchCases: SeededCase[];
  /** A case about the network that names no equipment. */
  networkCase: SeededCase;
  /** Three power failures at the district office, each put right the same day. */
  powerCuts: SeededIncident[];
}

export interface SeededAsset {
  id: string;
  assetNumber: string;
  description: string;
}

/**
 * An institution with a small register: four pieces it has now, one that was disposed of
 * and one entry withdrawn as a mistake.
 */
export interface Store {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  /** Asset Manager: keeps the register, but is not IT staff. */
  keeper: Person;
  /** Department Manager of Accounts. */
  manager: Person;
  /** Staff in Accounts at the head office, with the printer in their care. */
  clerk: Person;
  accounts: { id: string; name: string };
  administration: { id: string; name: string };
  headOffice: { id: string; name: string };
  branch: { id: string; name: string };
  /** In store, held by nobody. Carries an inventory number. */
  monitor: SeededAsset & { inventoryNumber: string };
  /** In use, held by the clerk. */
  printer: SeededAsset;
  /** Under repair, held by nobody, with a warranty that ends in ten days. */
  ups: SeededAsset;
  /** In use, held by Accounts as a whole. */
  scanner: SeededAsset;
  disposed: SeededAsset;
  withdrawn: SeededAsset;
}

export interface Post {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  /** Staff at the district office, with a desktop computer in their care that needs repair. */
  reporter: Person;
  headOffice: { id: string; name: string };
  branch: { id: string; name: string };
  desktop: { assetNumber: string; description: string };
  /** A repair of that desktop, reported by the reporter and ready for transport. */
  repair: { id: string; caseNumber: string; title: string };
}

export interface Desk {
  institution: { id: string; code: string; name: string };
  admin: Person;
  officer: Person;
  secondOfficer: Person;
  /** Department Manager of Finance. */
  manager: Person;
  /** Staff, placed in Finance at the head office, with a laptop in their care. */
  reporter: Person;
  /** Staff of another department. */
  colleague: Person;
  finance: { id: string; name: string };
  records: { id: string; name: string };
  headOffice: { id: string; name: string };
  laptop: { id: string; assetNumber: string; description: string };
  /** In store, held by nobody: only found by searching the register. */
  projector: { assetNumber: string; description: string };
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

  const desk = await seedDesk(baseUrl, tag, institution, accept, person);
  const post = await seedPost(baseUrl, tag, institution, accept, person);
  const store = await seedStore(baseUrl, tag, institution, accept, person);
  const watch = await seedWatch(baseUrl, tag, institution, accept, person);
  const depot = await seedDepot(baseUrl, tag, institution, accept, person);
  const tally = await seedTally(baseUrl, tag, institution, accept, person);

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
    desk,
    post,
    store,
    watch,
    depot,
    tally,
  };
  mkdirSync(path.dirname(STATE_FILE), { recursive: true });
  writeFileSync(STATE_FILE, JSON.stringify(result, null, 2));
  return result;
}

interface Asset {
  id: string;
  assetNumber: string;
  description: string;
}

/** A small institution with every role that has a part in a case. */
async function seedDesk(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Desk> {
  const admin = person("desk.admin", "Chandani Wijesinghe");
  const officer = person("desk.officer", "Tharindu Gunasekara");
  const secondOfficer = person("desk.officer2", "Dilani Karunaratne");
  const manager = person("desk.manager", "Priyantha Herath");
  const reporter = person("desk.reporter", "Sanduni Weerasinghe");
  const colleague = person("desk.colleague", "Lahiru Senanayake");

  const created = await institution(`E2C${tag}`, `Provincial Health Office ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const finance = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "FIN", name: "Finance Division" });
  const records = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "REC", name: "Records Room" });
  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { departmentId?: string; locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
    return invited.membershipId;
  };
  await join(officer, "IT_OFFICER");
  await join(secondOfficer, "IT_OFFICER");
  await join(manager, "DEPARTMENT_MANAGER", { departmentId: finance.id });
  const reporterId = await join(reporter, "STAFF", { departmentId: finance.id, locationId: headOffice.id });
  await join(colleague, "STAFF", { departmentId: records.id });

  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const laptop = await asOfficer.call<Asset>("POST", `${base}/assets`, {
    category: "LAPTOP",
    description: `Dell Latitude laptop ${tag}`,
    serialNumber: `SN-LAP-${tag}`,
    locationId: headOffice.id,
  });
  await asOfficer.call("PUT", `${base}/assets/${laptop.id}/assignment`, { holderMembershipId: reporterId });
  const projector = await asOfficer.call<Asset>("POST", `${base}/assets`, {
    category: "PROJECTOR",
    description: `Epson projector ${tag}`,
    serialNumber: `SN-PRO-${tag}`,
    locationId: headOffice.id,
  });

  return {
    institution: created,
    admin,
    officer,
    secondOfficer,
    manager,
    reporter,
    colleague,
    finance: { id: finance.id, name: "Finance Division" },
    records: { id: records.id, name: "Records Room" },
    headOffice: { id: headOffice.id, name: "Head Office" },
    laptop: { id: laptop.id, assetNumber: laptop.assetNumber, description: laptop.description },
    projector: { assetNumber: projector.assetNumber, description: projector.description },
  };
}

/**
 * A small institution with two locations and a repair that is ready to travel: what the
 * tests about letters and equipment transfers start from.
 */
async function seedPost(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Post> {
  const admin = person("post.admin", "Gayani Abeysekara");
  const officer = person("post.officer", "Kasun Jayawardena");
  const reporter = person("post.reporter", "Menaka Rajapaksha");

  const created = await institution(`E2L${tag}`, `District Secretariat ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });
  const branch = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "KDY",
    name: "Kandy District Office",
    type: "DISTRICT_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
    return invited.membershipId;
  };
  await join(officer, "IT_OFFICER", { locationId: headOffice.id });
  const reporterId = await join(reporter, "STAFF", { locationId: branch.id });

  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const desktop = await asOfficer.call<Asset>("POST", `${base}/assets`, {
    category: "DESKTOP",
    description: `Dell OptiPlex desktop ${tag}`,
    serialNumber: `SN-DSK-${tag}`,
    locationId: branch.id,
  });
  await asOfficer.call("PUT", `${base}/assets/${desktop.id}/assignment`, { holderMembershipId: reporterId });

  const asReporter = new Session(baseUrl);
  await asReporter.signIn(reporter.email, PASSWORD);
  const title = `Desktop computer will not start (${tag})`;
  const repair = await asReporter.call<{ id: string; caseNumber: string }>("POST", `${base}/cases`, {
    type: "EQUIPMENT_REPAIR",
    category: "COMPUTER",
    title,
    description: "The power light comes on, but the screen stays black.",
    assetId: desktop.id,
    locationId: branch.id,
  });
  // IT decides to send it to head office: the letter is prepared, the equipment is packed.
  for (const status of ["LETTER_PREPARED", "AWAITING_TRANSFER"]) {
    await asOfficer.call("POST", `${base}/cases/${repair.id}/status`, { status });
  }

  return {
    institution: created,
    admin,
    officer,
    reporter,
    headOffice: { id: headOffice.id, name: "Head Office" },
    branch: { id: branch.id, name: "Kandy District Office" },
    desktop: { assetNumber: desktop.assetNumber, description: desktop.description },
    repair: { id: repair.id, caseNumber: repair.caseNumber, title },
  };
}

/** A day some days from today, as the backend writes days. In Sri Lanka's time, like the backend. */
function dayFromToday(days: number): string {
  const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());
  const [year, month, date] = today.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1, date + days)).toISOString().slice(0, 10);
}

/** A small institution with a register to look at: what the tests about assets start from. */
async function seedStore(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Store> {
  const admin = person("store.admin", "Deepika Samarasinghe");
  const officer = person("store.officer", "Chamara Liyanage");
  const keeper = person("store.keeper", "Nadeesha Ekanayake");
  const manager = person("store.manager", "Rohan Wickramasinghe");
  const clerk = person("store.clerk", "Thilini Amarasekara");

  const created = await institution(`E2A${tag}`, `Department of Archives ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const accounts = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "ACC", name: "Accounts Branch" });
  const administration = await asAdmin.call<Created>("POST", `${base}/departments`, {
    code: "ADM",
    name: "Administration Branch",
  });
  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });
  const branch = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "GLE",
    name: "Galle District Office",
    type: "DISTRICT_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { departmentId?: string; locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
    return invited.membershipId;
  };
  await join(officer, "IT_OFFICER", { locationId: headOffice.id });
  await join(keeper, "ASSET_MANAGER", { locationId: headOffice.id });
  await join(manager, "DEPARTMENT_MANAGER", { departmentId: accounts.id, locationId: headOffice.id });
  const clerkId = await join(clerk, "STAFF", { departmentId: accounts.id, locationId: headOffice.id });

  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const enter = (asset: Record<string, unknown>) =>
    asOfficer.call<Asset>("POST", `${base}/assets`, { locationId: headOffice.id, ...asset });
  const picked = ({ id, assetNumber, description }: Asset): SeededAsset => ({ id, assetNumber, description });

  const inventoryNumber = `ARC/INV/${tag}/001`;
  const monitor = await enter({
    category: "MONITOR",
    description: `Samsung 24-inch monitor ${tag}`,
    inventoryNumber,
    serialNumber: `SN-MON-${tag}`,
  });
  const printer = await enter({
    category: "PRINTER",
    description: `HP LaserJet printer ${tag}`,
    serialNumber: `SN-PRN-${tag}`,
    purchasedOn: dayFromToday(-400),
    supplier: "Metropolitan Office (Pvt) Ltd",
    purchaseCost: 96500,
    warrantyUntil: dayFromToday(330),
  });
  await asOfficer.call("PUT", `${base}/assets/${printer.id}/assignment`, {
    holderMembershipId: clerkId,
    departmentId: accounts.id,
    assignedOn: dayFromToday(-30),
  });
  const ups = await enter({
    category: "UPS",
    description: `APC Back-UPS ${tag}`,
    serialNumber: `SN-UPS-${tag}`,
    purchasedOn: dayFromToday(-720),
    warrantyUntil: dayFromToday(10),
  });
  await asOfficer.call("PUT", `${base}/assets/${ups.id}/status`, { status: "UNDER_REPAIR", note: "The battery no longer holds." });
  const scanner = await enter({
    category: "SCANNER",
    description: `Canon flatbed scanner ${tag}`,
    serialNumber: `SN-SCN-${tag}`,
  });
  await asOfficer.call("PUT", `${base}/assets/${scanner.id}/assignment`, { departmentId: accounts.id });
  const disposed = await enter({ category: "DESKTOP", description: `Old desktop computer ${tag}` });
  await asOfficer.call("POST", `${base}/assets/${disposed.id}/dispose`, {
    disposedOn: dayFromToday(-3),
    method: "CONDEMNED",
    reason: "Beyond economical repair, as the board of survey found.",
    reference: "ARC/BOS/2026/07",
  });
  const withdrawn = await enter({ category: "MONITOR", description: `Monitor entered twice ${tag}` });
  await asOfficer.call("POST", `${base}/assets/${withdrawn.id}/withdraw`, { reason: "The same monitor was entered twice." });

  return {
    institution: created,
    admin,
    officer,
    keeper,
    manager,
    clerk,
    accounts: { id: accounts.id, name: "Accounts Branch" },
    administration: { id: administration.id, name: "Administration Branch" },
    headOffice: { id: headOffice.id, name: "Head Office" },
    branch: { id: branch.id, name: "Galle District Office" },
    monitor: { ...picked(monitor), inventoryNumber },
    printer: picked(printer),
    ups: picked(ups),
    scanner: picked(scanner),
    disposed: picked(disposed),
    withdrawn: picked(withdrawn),
  };
}

/** A small institution in the middle of buying things: what the tests about procurement start from. */
async function seedDepot(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Depot> {
  const admin = person("depot.admin", "Priyantha Gunawardena");
  const officer = person("depot.officer", "Dilani Weerasinghe");
  const keeper = person("depot.keeper", "Lasantha Karunaratne");
  const manager = person("depot.manager", "Shanthi Abeysekera");
  const clerk = person("depot.clerk", "Buddhika Senanayake");

  const created = await institution(`E2B${tag}`, `Department of Fisheries ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const records = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "REC", name: "Records Branch" });
  const finance = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "FIN", name: "Finance Branch" });
  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });
  const branch = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "NGB",
    name: "Negombo Harbour Office",
    type: "DISTRICT_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { departmentId?: string; locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
  };
  await join(officer, "IT_OFFICER", { locationId: headOffice.id });
  await join(keeper, "ASSET_MANAGER", { locationId: headOffice.id });
  await join(manager, "DEPARTMENT_MANAGER", { departmentId: records.id, locationId: headOffice.id });
  await join(clerk, "STAFF", { departmentId: records.id, locationId: headOffice.id });

  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const asManager = new Session(baseUrl);
  await asManager.signIn(manager.email, PASSWORD);
  const asClerk = new Session(baseUrl);
  await asClerk.signIn(clerk.email, PASSWORD);

  const ups = await asOfficer.call<Asset>("POST", `${base}/assets`, {
    category: "UPS",
    description: `APC Smart-UPS of the server room ${tag}`,
    serialNumber: `SN-UPS-${tag}`,
    locationId: headOffice.id,
  });
  await asOfficer.call("PUT", `${base}/assets/${ups.id}/status`, { status: "UNDER_REPAIR", note: "The battery no longer holds." });

  const hotTitle = `The server room is too hot (${tag})`;
  const hotCase = await asClerk.call<{ id: string; caseNumber: string }>("POST", `${base}/cases`, {
    type: "SERVICE_REQUEST",
    category: "OTHER",
    title: hotTitle,
    description: "The air conditioner drips and the room is warm by noon.",
  });

  const supplier = "Lanka Computers (Pvt) Ltd";
  const requests = `${base}/procurement-requests`;
  type Stage = "SUBMITTED" | "DEPARTMENT_APPROVED" | "APPROVED" | "ORDERED" | "REJECTED";

  /** The IT Officer writes a request for Records with two quotations, and it is taken as far as asked. */
  const request = async (
    title: string,
    kind: string,
    items: { description: string; quantity: number; estimatedUnitPrice: number }[],
    amount: number,
    until: Stage,
  ): Promise<SeededRequest> => {
    const made = await asOfficer.call<{ id: string; requestNumber: string }>("POST", requests, {
      kind,
      title,
      justification: "The old ones fail every few weeks, and the work of the branch stops each time.",
      departmentId: records.id,
      items,
    });
    const one = `${requests}/${made.id}`;
    const cheapest = await asOfficer.call<Created>("POST", `${one}/quotations`, {
      supplier,
      supplierReference: `LC/Q/${made.requestNumber.slice(-4)}`,
      quotedOn: dayFromToday(-12),
      amount,
      validUntil: dayFromToday(45),
    });
    await asOfficer.call("POST", `${one}/quotations`, {
      supplier: "Metropolitan Office (Pvt) Ltd",
      quotedOn: dayFromToday(-11),
      amount: amount + 7500,
      validUntil: dayFromToday(30),
    });
    await asOfficer.call("PUT", `${one}/quotations/${cheapest.id}/recommendation`, {});
    await asOfficer.call("POST", `${one}/status`, { status: "SUBMITTED" });
    if (until === "REJECTED") {
      await asManager.call("POST", `${one}/reject`, { reason: "The branch moves to the new building in March." });
    }
    if (until === "DEPARTMENT_APPROVED" || until === "APPROVED" || until === "ORDERED") {
      await asManager.call("POST", `${one}/approve`, {});
    }
    if (until === "APPROVED" || until === "ORDERED") {
      await asAdmin.call("POST", `${one}/approve`, { note: "Within this year's allocation." });
    }
    if (until === "ORDERED") {
      await asOfficer.call("POST", `${one}/order`, {
        orderReference: `FD/PO/${tag}/014`,
        orderedOn: dayFromToday(-10),
        expectedOn: dayFromToday(-3),
      });
    }
    return { id: made.id, requestNumber: made.requestNumber, title };
  };

  const waiting = await request(
    `Two barcode scanners for the file room (${tag})`,
    "EQUIPMENT",
    [{ description: "Handheld barcode scanner", quantity: 2, estimatedUnitPrice: 14500 }],
    28000,
    "SUBMITTED",
  );
  const agreed = await request(
    `Antivirus licences for the branch (${tag})`,
    "SOFTWARE",
    [{ description: "Antivirus licence, one year", quantity: 25, estimatedUnitPrice: 2400 }],
    58500,
    "DEPARTMENT_APPROVED",
  );
  const approved = await request(
    `Network cabling for the new records room (${tag})`,
    "OTHER",
    [
      { description: "Cat 6 cable, 305 m box", quantity: 2, estimatedUnitPrice: 21000 },
      { description: "Wall sockets", quantity: 12, estimatedUnitPrice: 650 },
    ],
    48200,
    "APPROVED",
  );
  const late = await request(
    `Label printer for the file room (${tag})`,
    "EQUIPMENT",
    [{ description: "Thermal label printer", quantity: 1, estimatedUnitPrice: 46000 }],
    44750,
    "ORDERED",
  );
  const rejected = await request(
    `Second photocopier for the branch (${tag})`,
    "EQUIPMENT",
    [{ description: "A3 photocopier", quantity: 1, estimatedUnitPrice: 385000 }],
    372000,
    "REJECTED",
  );

  return {
    institution: created,
    admin,
    officer,
    keeper,
    manager,
    clerk,
    records: { id: records.id, name: "Records Branch" },
    finance: { id: finance.id, name: "Finance Branch" },
    headOffice: { id: headOffice.id, name: "Head Office" },
    branch: { id: branch.id, name: "Negombo Harbour Office" },
    ups: { id: ups.id, assetNumber: ups.assetNumber, description: ups.description },
    hotCase: { id: hotCase.id, caseNumber: hotCase.caseNumber, title: hotTitle },
    waiting,
    agreed,
    approved,
    late,
    rejected,
    supplier,
  };
}

/**
 * An institution that only the tests about reports read. What is counted from it:
 *
 * - cases: 4 opened, 1 closed, 3 open now. Records has 2 (one closed), Finance 2.
 * - repairs: 3 reported (the printer twice, the laptop once), 1 closed the day it was reported.
 * - work: the IT Officer has 1 open and closed 1; 2 open cases are with no one.
 * - assets: 4 in the register (Rs. 381,500.50, two without a cost), 1 disposed of.
 * - maintenance: 2 records, Rs. 4,500.00, one without a cost.
 */
async function seedTally(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Tally> {
  const admin = person("tally.admin", "Kumari Jayawardena");
  const officer = person("tally.officer", "Asanka Rajapaksha");
  const keeper = person("tally.keeper", "Nilmini Fonseka");
  const manager = person("tally.manager", "Upul Tennakoon");
  const floating = person("tally.floating", "Geetha Madushani");
  const clerk = person("tally.clerk", "Sampath Kodikara");
  const teller = person("tally.teller", "Hiruni Pathirana");

  const created = await institution(`E2R${tag}`, `Department of Census ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const records = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "REC", name: "Records Branch" });
  const finance = await asAdmin.call<Created>("POST", `${base}/departments`, { code: "FIN", name: "Finance Division" });
  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });
  const branch = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "KDY",
    name: "Kandy District Office",
    type: "DISTRICT_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { departmentId?: string; locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
    return invited.membershipId;
  };
  const officerId = await join(officer, "IT_OFFICER", { locationId: headOffice.id });
  await join(keeper, "ASSET_MANAGER", { locationId: headOffice.id });
  await join(manager, "DEPARTMENT_MANAGER", { departmentId: records.id, locationId: headOffice.id });
  await join(floating, "DEPARTMENT_MANAGER");
  const clerkId = await join(clerk, "STAFF", { departmentId: records.id, locationId: headOffice.id });
  const tellerId = await join(teller, "STAFF", { departmentId: finance.id, locationId: branch.id });

  // --- the register
  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const enter = (asset: Record<string, unknown>) =>
    asOfficer.call<Asset>("POST", `${base}/assets`, { locationId: headOffice.id, ...asset });
  const printer = await enter({
    category: "PRINTER",
    description: `Brother laser printer ${tag}`,
    serialNumber: `SN-TPR-${tag}`,
    purchasedOn: dayFromToday(-400),
    purchaseCost: 96500,
    warrantyUntil: dayFromToday(330),
  });
  await asOfficer.call("PUT", `${base}/assets/${printer.id}/assignment`, {
    holderMembershipId: clerkId,
    departmentId: records.id,
  });
  const laptop = await enter({
    category: "LAPTOP",
    description: `Lenovo ThinkPad laptop ${tag}`,
    serialNumber: `SN-TLP-${tag}`,
    locationId: branch.id,
    purchasedOn: dayFromToday(-355),
    purchaseCost: 285000.5,
    warrantyUntil: dayFromToday(10),
  });
  await asOfficer.call("PUT", `${base}/assets/${laptop.id}/assignment`, {
    holderMembershipId: tellerId,
    departmentId: finance.id,
  });
  await enter({
    category: "UPS",
    description: `Prolink UPS ${tag}`,
    purchasedOn: dayFromToday(-800),
    warrantyUntil: dayFromToday(-70),
  });
  await enter({ category: "MONITOR", description: `LG 22-inch monitor ${tag}` });
  const old = await enter({ category: "DESKTOP", description: `Worn-out desktop computer ${tag}` });
  await asOfficer.call("POST", `${base}/assets/${old.id}/dispose`, {
    disposedOn: dayFromToday(-3),
    method: "CONDEMNED",
    reason: "Beyond economical repair, as the board of survey found.",
    reference: "CEN/BOS/2026/02",
  });

  await asOfficer.call("POST", `${base}/assets/${printer.id}/maintenance`, {
    performedOn: dayFromToday(-2),
    kind: "REPAIR",
    description: "Replaced the fuser unit.",
    performedBy: "Metropolitan Office (Pvt) Ltd",
    cost: 4500,
  });
  await asOfficer.call("POST", `${base}/assets/${laptop.id}/maintenance`, {
    performedOn: dayFromToday(-1),
    kind: "SERVICE",
    description: "Cleaned the fan and renewed the thermal paste.",
    performedBy: "IT Unit",
  });

  // --- the cases
  const asClerk = new Session(baseUrl);
  await asClerk.signIn(clerk.email, PASSWORD);
  const asTeller = new Session(baseUrl);
  await asTeller.signIn(teller.email, PASSWORD);
  const report = (session: Session, details: Record<string, unknown>) =>
    session.call<{ id: string }>("POST", `${base}/cases`, details);

  const fixed = await report(asClerk, {
    type: "EQUIPMENT_REPAIR",
    category: "PRINTER",
    title: `Printer prints grey pages (${tag})`,
    description: "Every page comes out with a grey background.",
    assetId: printer.id,
    locationId: headOffice.id,
  });
  await asOfficer.call("PUT", `${base}/cases/${fixed.id}/assignee`, { membershipId: officerId });
  await asOfficer.call("POST", `${base}/cases/${fixed.id}/status`, { status: "UNDER_INSPECTION" });
  await asOfficer.call("POST", `${base}/cases/${fixed.id}/status`, {
    status: "CLOSED",
    resolution: "The fuser unit was replaced on site.",
  });
  const again = await report(asClerk, {
    type: "EQUIPMENT_REPAIR",
    category: "PRINTER",
    title: `Printer jams on every second page (${tag})`,
    description: "Paper gets stuck at the back since the repair.",
    assetId: printer.id,
    locationId: headOffice.id,
  });
  await asOfficer.call("PUT", `${base}/cases/${again.id}/assignee`, { membershipId: officerId });
  await report(asTeller, {
    type: "SERVICE_REQUEST",
    category: "NETWORK",
    title: `Internet at the counter is very slow (${tag})`,
    description: "Pages take minutes to open since Monday.",
    locationId: branch.id,
  });
  const hot = await report(asTeller, {
    type: "EQUIPMENT_REPAIR",
    category: "COMPUTER",
    title: `Laptop switches itself off (${tag})`,
    description: "It gets very hot and then goes dark.",
    assetId: laptop.id,
    locationId: branch.id,
  });
  await asOfficer.call("POST", `${base}/cases/${hot.id}/status`, { status: "UNDER_INSPECTION" });

  const picked = ({ id, assetNumber, description }: Asset): SeededAsset => ({ id, assetNumber, description });
  return {
    institution: created,
    admin,
    officer,
    keeper,
    manager,
    floating,
    clerk,
    teller,
    records: { id: records.id, name: "Records Branch" },
    finance: { id: finance.id, name: "Finance Division" },
    headOffice: { id: headOffice.id, name: "Head Office" },
    branch: { id: branch.id, name: "Kandy District Office" },
    printer: picked(printer),
    laptop: picked(laptop),
  };
}

/** A moment some hours ago, as the backend writes moments. */
function hoursAgo(hours: number): string {
  return new Date(Date.now() - hours * 3_600_000).toISOString();
}

/** A small institution with trouble that repeats: what the tests about incidents and problems start from. */
async function seedWatch(
  baseUrl: string,
  tag: string,
  institution: (code: string, name: string, administrator: Person) => Promise<{ id: string; code: string; name: string }>,
  accept: (token: string) => Promise<unknown>,
  person: (name: string, displayName: string) => Person,
): Promise<Watch> {
  const admin = person("watch.admin", "Hemantha Ranasinghe");
  const officer = person("watch.officer", "Nuwan Pathirana");
  const secondOfficer = person("watch.officer2", "Sachini Madushani");
  const reporter = person("watch.reporter", "Asanka Kumarasiri");

  const created = await institution(`E2W${tag}`, `Department of Meteorology ${tag}`, admin);
  const base = `/institutions/${created.id}`;
  const asAdmin = new Session(baseUrl);
  await asAdmin.signIn(admin.email, PASSWORD);

  const headOffice = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "HQ",
    name: "Head Office",
    type: "HEAD_OFFICE",
  });
  const branch = await asAdmin.call<Created>("POST", `${base}/locations`, {
    code: "MTR",
    name: "Matara District Office",
    type: "DISTRICT_OFFICE",
  });

  const join = async (who: Person, role: string, placement: { locationId?: string } = {}) => {
    const invited = await asAdmin.call<Invited>("POST", `${base}/members/invitations`, {
      email: who.email,
      displayName: who.displayName,
      roles: [role],
      ...placement,
    });
    await accept(invited.token);
    return invited.membershipId;
  };
  await join(officer, "IT_OFFICER", { locationId: headOffice.id });
  const secondOfficerMembershipId = await join(secondOfficer, "IT_OFFICER", { locationId: headOffice.id });
  await join(reporter, "STAFF", { locationId: branch.id });

  const asOfficer = new Session(baseUrl);
  await asOfficer.signIn(officer.email, PASSWORD);
  const networkSwitch = await asOfficer.call<Asset>("POST", `${base}/assets`, {
    category: "NETWORK_DEVICE",
    description: `Cisco network switch ${tag}`,
    serialNumber: `SN-SWT-${tag}`,
    locationId: branch.id,
  });

  const asReporter = new Session(baseUrl);
  await asReporter.signIn(reporter.email, PASSWORD);
  // Staff name only equipment in their own care, so the cases about the switch are written
  // down by IT staff, as happens when somebody phones.
  const report = async (title: string, description: string, assetId?: string): Promise<SeededCase> => {
    const made = await (assetId ? asOfficer : asReporter).call<{ id: string; caseNumber: string }>("POST", `${base}/cases`, {
      type: "SERVICE_REQUEST",
      category: "NETWORK",
      title,
      description,
      locationId: branch.id,
      ...(assetId ? { assetId } : {}),
    });
    return { id: made.id, caseNumber: made.caseNumber, title };
  };
  const switchCases = [
    await report(`Network drops every afternoon (${tag})`, "It comes back after the switch is restarted.", networkSwitch.id),
    await report(`Shared folders cannot be reached (${tag})`, "The lights on the switch are all orange.", networkSwitch.id),
    await report(`Network printer went offline again (${tag})`, "The same as last week.", networkSwitch.id),
  ];
  const networkCase = await report(`No internet in the records room (${tag})`, "Nothing loads since this morning.");

  const powerCuts: SeededIncident[] = [];
  for (const [index, days] of [40, 21, 6].entries()) {
    const title = `Power failure at Matara, generator did not start (${index + 1}, ${tag})`;
    const made = await asOfficer.call<{ id: string; incidentNumber: string }>("POST", `${base}/incidents`, {
      title,
      description: "The whole office was without power and the generator did not take over.",
      category: "POWER",
      severity: "HIGH",
      startedAt: hoursAgo(days * 24),
      locationIds: [branch.id],
    });
    await asOfficer.call("POST", `${base}/incidents/${made.id}/status`, {
      status: "RESOLVED",
      resolution: "Mains power came back.",
      restoredAt: hoursAgo(days * 24 - 3),
    });
    powerCuts.push({ id: made.id, incidentNumber: made.incidentNumber, title });
  }

  return {
    institution: created,
    admin,
    officer,
    secondOfficer,
    secondOfficerMembershipId,
    reporter,
    headOffice: { id: headOffice.id, name: "Head Office" },
    branch: { id: branch.id, name: "Matara District Office" },
    switch: { id: networkSwitch.id, assetNumber: networkSwitch.assetNumber, description: networkSwitch.description },
    switchCases,
    networkCase,
    powerCuts,
  };
}
