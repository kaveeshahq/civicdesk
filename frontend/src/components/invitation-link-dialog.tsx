"use client";

import { useId, useRef, useState } from "react";
import { Check, Copy } from "lucide-react";

import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Field, FieldDescription, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { formatDateTime } from "@/lib/format";
import { invitationLink } from "@/lib/invitation-token";
import { useReturnFocus } from "@/lib/use-return-focus";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

export interface IssuedLink {
  token: string;
  email: string;
  /** The name to call the person by here. Their account may carry another. */
  name: string;
  expiresAt: string;
  institutionName: string;
}

/**
 * Hands over a fresh invitation link. The backend gives the link's secret exactly once, so
 * this is the only moment it can be copied: the dialog does not close on a stray click, and
 * says clearly what to do if the link is lost.
 */
export function InvitationLinkDialog({ issued, onClose }: { issued: IssuedLink | null; onClose: () => void }) {
  const focus = useReturnFocus();
  return (
    <Dialog open={issued !== null} onOpenChange={(next) => !next && onClose()}>
      <DialogContent
        showCloseButton={false}
        className="data-closed:animate-none sm:max-w-lg"
        onInteractOutside={(event) => event.preventDefault()}
        {...focus}
      >
        {issued && <Body issued={issued} onClose={onClose} />}
      </DialogContent>
    </Dialog>
  );
}

function Body({ issued, onClose }: { issued: IssuedLink; onClose: () => void }) {
  const t = useT();
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [copied, setCopied] = useState(false);
  const [failed, setFailed] = useState(false);
  const link = invitationLink(window.location.origin, issued.token);

  async function copy() {
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
      setFailed(false);
    } catch {
      // No clipboard access (an old browser, or a page not served securely): select the
      // link so that copying by hand is one keystroke away.
      input.current?.select();
      setFailed(true);
    }
  }

  return (
    <>
      <DialogHeader>
        <DialogTitle className="text-lg font-semibold">{t.invitationLink.title}</DialogTitle>
        <DialogDescription className="leading-relaxed text-pretty">
          {fill(t.invitationLink.body, {
            name: issued.name,
            email: issued.email,
            institution: issued.institutionName,
          })}
        </DialogDescription>
      </DialogHeader>

      <Field>
        <FieldLabel htmlFor={`${id}-link`}>{t.invitationLink.link}</FieldLabel>
        <div className="flex flex-col gap-2 sm:flex-row">
          <Input
            ref={input}
            id={`${id}-link`}
            readOnly
            value={link}
            onFocus={(event) => event.currentTarget.select()}
            className="font-mono text-xs md:text-xs"
            aria-describedby={`${id}-expires`}
            data-testid="invitation-link"
          />
          <Button type="button" onClick={() => void copy()} className="h-10 shrink-0" autoFocus>
            {copied ? <Check aria-hidden="true" /> : <Copy aria-hidden="true" />}
            {copied ? t.invitationLink.copied : t.invitationLink.copy}
          </Button>
        </div>
        <FieldDescription id={`${id}-expires`}>
          {fill(t.invitationLink.expires, { date: formatDateTime(issued.expiresAt) })}
        </FieldDescription>
        <p role="status" className="text-sm text-destructive empty:hidden">
          {failed ? t.invitationLink.copyFailed : ""}
        </p>
      </Field>

      <Notice tone="warning" title={t.invitationLink.onceTitle}>
        {t.invitationLink.onceBody}
      </Notice>

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          {copied ? t.invitationLink.done : t.invitationLink.doneWithoutCopy}
        </Button>
      </DialogFooter>
    </>
  );
}
