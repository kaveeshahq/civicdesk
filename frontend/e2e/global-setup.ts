import type { FullConfig } from "@playwright/test";

import { seed } from "./seed";

export default async function globalSetup(config: FullConfig) {
  const baseUrl = config.projects[0]?.use.baseURL ?? "http://localhost:3000";
  try {
    const seeded = await seed(baseUrl);
    console.log(`Seeded institution ${seeded.institution.code} through ${baseUrl}`);
  } catch (error) {
    throw new Error(
      `Could not prepare the test data through ${baseUrl}. Are the database, the backend and this app running, ` +
        `and are E2E_PLATFORM_ADMIN_EMAIL and E2E_PLATFORM_ADMIN_PASSWORD those of the backend's bootstrap ` +
        `administrator?\n${String(error)}`,
    );
  }
}
