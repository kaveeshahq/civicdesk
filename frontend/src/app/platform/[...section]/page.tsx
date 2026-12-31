import { SectionNotFound } from "@/components/states/section-not-found";
import { routes } from "@/lib/routes";

/** Catches every address in the console that no screen answers to. */
export default function PlatformSectionPage() {
  return <SectionNotFound home={routes.platform} />;
}
