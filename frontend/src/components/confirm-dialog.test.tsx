import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import { en } from "@/lib/messages/en";

import { ConfirmDialog, matchesConfirmText } from "./confirm-dialog";

function show(props: Partial<Parameters<typeof ConfirmDialog>[0]> = {}) {
  const onConfirm = vi.fn();
  const onClose = vi.fn();
  render(
    <ConfirmDialog
      open
      onClose={onClose}
      title="Close Bureau of Rehabilitation for good?"
      confirmLabel="Close permanently"
      busyLabel="Working…"
      pending={false}
      onConfirm={onConfirm}
      {...props}
    >
      This cannot be undone.
    </ConfirmDialog>,
  );
  return { onConfirm, onClose };
}

describe("asking before something that matters", () => {
  it("says what will happen and waits for a clear yes", async () => {
    const { onConfirm } = show();
    expect(screen.getByRole("alertdialog", { name: "Close Bureau of Rehabilitation for good?" })).toBeVisible();
    expect(screen.getByText("This cannot be undone.")).toBeVisible();
    expect(onConfirm).not.toHaveBeenCalled();

    await userEvent.click(screen.getByRole("button", { name: "Close permanently" }));
    expect(onConfirm).toHaveBeenCalledWith("");
  });

  it("can be backed out of", async () => {
    const { onConfirm, onClose } = show();
    await userEvent.click(screen.getByRole("button", { name: en.common.cancel }));
    expect(onClose).toHaveBeenCalled();
    expect(onConfirm).not.toHaveBeenCalled();
  });

  it("names the way out differently when \u201cCancel\u201d is what is being asked about", async () => {
    const { onConfirm, onClose } = show({
      title: "Cancel PR-2026-0003?",
      confirmLabel: "Cancel the request",
      dismissLabel: "Keep the request",
    });
    // Two buttons that both say "cancel" would leave a person guessing which one backs out.
    expect(screen.queryByRole("button", { name: en.common.cancel })).toBeNull();
    await userEvent.click(screen.getByRole("button", { name: "Keep the request" }));
    expect(onClose).toHaveBeenCalled();
    expect(onConfirm).not.toHaveBeenCalled();
  });

  it("does not go ahead without the reason it asked for", async () => {
    const { onConfirm } = show({ reason: { label: "Reason" } });
    await userEvent.click(screen.getByRole("button", { name: "Close permanently" }));
    expect(onConfirm).not.toHaveBeenCalled();
    expect(screen.getByText(en.common.reasonRequired)).toBeVisible();

    await userEvent.type(screen.getByLabelText("Reason"), "  Merged into another body  ");
    await userEvent.click(screen.getByRole("button", { name: "Close permanently" }));
    expect(onConfirm).toHaveBeenCalledWith("Merged into another body");
  });

  it("does not complain about the reason before the person has tried", () => {
    show({ reason: { label: "Reason" } });
    expect(screen.queryByText(en.common.reasonRequired)).not.toBeInTheDocument();
  });

  it("makes the person type the word for what cannot be undone", async () => {
    const { onConfirm } = show({ typeToConfirm: "BOR" });
    const field = screen.getByLabelText("To confirm, type BOR");

    await userEvent.type(field, "BO");
    await userEvent.click(screen.getByRole("button", { name: "Close permanently" }));
    expect(onConfirm).not.toHaveBeenCalled();
    expect(screen.getByText("That does not match. Type BOR exactly.")).toBeVisible();

    await userEvent.type(field, "R");
    await userEvent.click(screen.getByRole("button", { name: "Close permanently" }));
    expect(onConfirm).toHaveBeenCalledTimes(1);
  });

  it("stays open and says why when the action failed", () => {
    show({ error: "Invite an Institution Administrator first." });
    expect(screen.getByRole("alert")).toHaveTextContent("Invite an Institution Administrator first.");
    expect(screen.getByRole("button", { name: "Close permanently" })).toBeEnabled();
  });

  it("cannot be sent twice or cancelled while it is working", () => {
    show({ pending: true });
    expect(screen.getByRole("button", { name: "Working…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: en.common.cancel })).toBeDisabled();
  });
});

describe("matching the typed word", () => {
  it("ignores capitals and spaces around it, and nothing else", () => {
    expect(matchesConfirmText("bor", "BOR")).toBe(true);
    expect(matchesConfirmText(" BOR ", "BOR")).toBe(true);
    expect(matchesConfirmText("BO", "BOR")).toBe(false);
    expect(matchesConfirmText("", "BOR")).toBe(false);
    expect(matchesConfirmText("B O R", "BOR")).toBe(false);
  });
});

describe("giving the focus back", () => {
  function Page({ reason }: { reason: boolean }) {
    const [open, setOpen] = useState(false);
    return (
      <main>
        <button type="button">Something else</button>
        <button type="button" onClick={() => setOpen(true)}>
          Withdraw this case
        </button>
        <ConfirmDialog
          open={open}
          onClose={() => setOpen(false)}
          title="Withdraw IT-2026-0001?"
          confirmLabel="Withdraw the case"
          busyLabel="Working…"
          pending={false}
          reason={reason ? { label: "Why?" } : undefined}
          onConfirm={() => setOpen(false)}
        >
          It cannot be opened again.
        </ConfirmDialog>
      </main>
    );
  }

  it("returns to the button that asked, after a plain question", async () => {
    render(<Page reason={false} />);
    await userEvent.click(screen.getByRole("button", { name: "Withdraw this case" }));
    expect(screen.getByRole("alertdialog")).toBeVisible();

    await userEvent.keyboard("{Escape}");
    await waitFor(() => expect(screen.getByRole("button", { name: "Withdraw this case" })).toHaveFocus());
  });

  it("returns there too when the question starts in its own text field", async () => {
    render(<Page reason />);
    await userEvent.click(screen.getByRole("button", { name: "Withdraw this case" }));
    // The field is where the typing goes, at once.
    expect(screen.getByLabelText("Why?")).toHaveFocus();

    await userEvent.keyboard("{Escape}");
    await waitFor(() => expect(screen.getByRole("button", { name: "Withdraw this case" })).toHaveFocus());
  });
});
