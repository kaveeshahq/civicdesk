import { describe, expect, it, vi } from "vitest";

import { en } from "@/lib/messages/en";

import { ApiError } from "./client";
import { applyServerErrors, describeError, describeFieldError, errorReference } from "./error-messages";

describe("describeError", () => {
  it("uses the app's own words for a code it knows", () => {
    const error = new ApiError({ status: 401, code: "auth.invalid-credentials", detail: "Bad credentials" });
    expect(describeError(error, en)).toBe(en.errors.byCode["auth.invalid-credentials"]);
  });

  it("falls back to the backend's explanation for a code it does not know", () => {
    const error = new ApiError({ status: 409, code: "case.change-not-allowed", detail: "IT staff have started on it." });
    expect(describeError(error, en)).toBe("IT staff have started on it.");
  });

  it("never shows the detail of a server fault", () => {
    const error = new ApiError({ status: 500, code: "something.new", detail: "NullPointerException at ..." });
    expect(describeError(error, en)).toBe(en.errors.byStatus[500]);
  });

  it("has words for a status without detail, and for anything else", () => {
    expect(describeError(new ApiError({ status: 409, code: "x.y" }), en)).toBe(en.errors.byStatus[409]);
    expect(describeError(new ApiError({ status: 418, code: "x.y" }), en)).toBe(en.errors.generic);
    expect(describeError(new Error("boom"), en)).toBe(en.errors.generic);
    expect(describeError(undefined, en)).toBe(en.errors.generic);
  });

  it("explains being offline and an unreachable server differently", () => {
    expect(describeError(new ApiError({ status: 0, code: "network.offline" }), en)).toContain("offline");
    expect(describeError(new ApiError({ status: 502, code: "server.unreachable" }), en)).toContain("cannot be reached");
  });
});

describe("errorReference", () => {
  it("gives the reference only for faults the person cannot fix", () => {
    expect(errorReference(new ApiError({ status: 500, code: "internal.error", requestId: "abc" }), en)).toContain("abc");
    expect(errorReference(new ApiError({ status: 404, code: "case.not-found", requestId: "abc" }), en)).toBeNull();
    expect(errorReference(new ApiError({ status: 500, code: "internal.error" }), en)).toBeNull();
  });
});

describe("describeFieldError", () => {
  it("says the standard validation phrases the way a person would", () => {
    expect(describeFieldError("must not be blank", en)).toBe(en.errors.field.required);
    expect(describeFieldError("must not be null", en)).toBe(en.errors.field.required);
    expect(describeFieldError("must be a well-formed email address", en)).toBe(en.errors.field.email);
    expect(describeFieldError("size must be between 12 and 200", en)).toBe("Use between 12 and 200 characters.");
    expect(describeFieldError("size must be between 0 and 150", en)).toBe(
      "This is too long. Use at most 150 characters.",
    );
    expect(describeFieldError("size must be between 3 and 2147483647", en)).toBe(
      "This is too short. Use at least 3 characters.",
    );
  });

  it("tidies up anything else into a sentence", () => {
    expect(describeFieldError("must be a future date", en)).toBe("Must be a future date.");
    expect(describeFieldError("Already taken.", en)).toBe("Already taken.");
  });
});

describe("applyServerErrors", () => {
  const failed = new ApiError({
    status: 400,
    code: "validation.failed",
    fieldErrors: [
      { field: "name", message: "must not be blank" },
      { field: "somethingElse", message: "must be positive" },
    ],
  });

  it("puts each message next to its field and returns the rest for the whole form", () => {
    const setError = vi.fn();

    const rest = applyServerErrors<{ name: string; code: string }>(failed, setError, ["name", "code"], en);

    expect(setError).toHaveBeenCalledTimes(1);
    expect(setError).toHaveBeenCalledWith(
      "name",
      { type: "server", message: en.errors.field.required },
      { shouldFocus: true },
    );
    expect(rest).toBe("Must be positive.");
  });

  it("returns nothing for the form when every problem found its field", () => {
    const onlyName = new ApiError({
      status: 400,
      code: "validation.failed",
      fieldErrors: [{ field: "name", message: "must not be blank" }],
    });
    expect(applyServerErrors<{ name: string }>(onlyName, vi.fn(), ["name"], en)).toBeNull();
  });

  it("describes a failure that has no field messages at all", () => {
    const conflict = new ApiError({ status: 409, code: "institution.code-already-exists", detail: "Code taken." });
    const setError = vi.fn();
    expect(applyServerErrors<{ name: string }>(conflict, setError, ["name"], en)).toBe("Code taken.");
    expect(setError).not.toHaveBeenCalled();
  });
});
