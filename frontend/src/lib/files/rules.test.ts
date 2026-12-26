import { describe, expect, it } from "vitest";

import { checkFile, fileKind, FILE_MAX_BYTES, formatSize, roomLeft } from "./rules";

describe("checking a file before it is uploaded", () => {
  it("lets through what the backend accepts", () => {
    expect(checkFile({ name: "scan.pdf", type: "application/pdf", size: 248_112 })).toBeNull();
    expect(checkFile({ name: "photo.JPG", type: "image/jpeg", size: 1 })).toBeNull();
    expect(checkFile({ name: "page.png", type: "image/png", size: FILE_MAX_BYTES })).toBeNull();
  });

  it("says when a file is empty, too big, or the wrong kind", () => {
    expect(checkFile({ name: "scan.pdf", type: "application/pdf", size: 0 })).toBe("empty");
    expect(checkFile({ name: "scan.pdf", type: "application/pdf", size: FILE_MAX_BYTES + 1 })).toBe("too-large");
    expect(checkFile({ name: "letter.docx", type: "application/msword", size: 2000 })).toBe("type");
    expect(checkFile({ name: "notes.txt", type: "text/plain", size: 20 })).toBe("type");
  });

  it("names the wrong kind before the size, since a smaller copy would not help", () => {
    expect(checkFile({ name: "film.mp4", type: "video/mp4", size: FILE_MAX_BYTES * 3 })).toBe("type");
  });

  it("goes by the ending when the system does not say what a file is", () => {
    expect(checkFile({ name: "Scan 12.PDF", type: "", size: 500 })).toBeNull();
    expect(checkFile({ name: "photo.jpeg", type: "", size: 500 })).toBeNull();
    expect(checkFile({ name: "no-ending", type: "", size: 500 })).toBe("type");
  });
});

describe("saying how big a file is", () => {
  it("uses the unit people expect", () => {
    expect(formatSize(0)).toBe("0 B");
    expect(formatSize(900)).toBe("900 B");
    expect(formatSize(1024)).toBe("1 KB");
    expect(formatSize(248_112)).toBe("242 KB");
    expect(formatSize(1_500_000)).toBe("1.4 MB");
    expect(formatSize(FILE_MAX_BYTES)).toBe("10 MB");
  });

  it("says nothing for a size that is no size", () => {
    expect(formatSize(Number.NaN)).toBe("");
    expect(formatSize(-1)).toBe("");
  });
});

describe("what a stored file is", () => {
  it("tells a PDF from a picture", () => {
    expect(fileKind("application/pdf")).toBe("pdf");
    expect(fileKind("image/png")).toBe("image");
    expect(fileKind("image/jpeg")).toBe("image");
    expect(fileKind("application/zip")).toBe("other");
  });
});

describe("how many more files fit", () => {
  it("does not count withdrawn files", () => {
    const files = [...Array.from({ length: 19 }, () => ({ withdrawn: false })), { withdrawn: true }, { withdrawn: true }];
    expect(roomLeft(files)).toBe(1);
    expect(roomLeft([...files, { withdrawn: false }])).toBe(0);
    expect(roomLeft([])).toBe(20);
  });

  it("counts against the room the record has: a quotation holds five", () => {
    expect(roomLeft([{ withdrawn: false }, { withdrawn: false }, { withdrawn: true }], 5)).toBe(3);
    expect(roomLeft(Array.from({ length: 5 }, () => ({ withdrawn: false })), 5)).toBe(0);
    expect(roomLeft(Array.from({ length: 7 }, () => ({ withdrawn: false })), 5)).toBe(0);
  });
});
