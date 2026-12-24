import type { NotificationSubject } from "@/lib/api/types";
import { routes } from "@/lib/routes";

const SECTION_BY_SUBJECT: Record<NotificationSubject["type"], string> = {
  CASE: "cases",
  TRANSFER: "transfers",
  INCIDENT: "incidents",
  PROBLEM: "problems",
  PROCUREMENT_REQUEST: "procurement",
  ASSET: "assets",
};

/**
 * The page of the record a notification is about. Where the notification is about one part
 * of a record (a corrective action of a problem), the address points at that part.
 */
export function notificationHref(institutionId: string, subject: NotificationSubject): string {
  const section = SECTION_BY_SUBJECT[subject.type];
  if (!section) {
    return routes.notifications(institutionId);
  }
  const page = `${routes.workspaceSection(institutionId, section)}/${subject.id}`;
  return subject.partId ? `${page}#part-${subject.partId}` : page;
}
