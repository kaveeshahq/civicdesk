import { Brand } from "@/components/brand";
import { Spinner } from "@/components/ui/spinner";
import { en } from "@/lib/messages/en";

/**
 * The whole-page "one moment" screen: shown while the app starts and while it finds out
 * who is signed in. It uses no browser features, so it can be sent as plain HTML first.
 */
export function Splash() {
  return (
    <div className="flex min-h-svh flex-col items-center justify-center gap-5 p-6" role="status" aria-live="polite">
      <Brand className="text-lg" />
      <Spinner aria-hidden="true" aria-label={undefined} role={undefined} className="size-5 text-muted-foreground" />
      <span className="sr-only">{en.app.loading}</span>
    </div>
  );
}
