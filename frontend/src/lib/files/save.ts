/**
 * Hands a fetched file to the browser to save, under the name it was stored with. The
 * browser is given a short-lived address of the file and a link to it that is "clicked".
 */
export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  link.rel = "noopener";
  link.style.display = "none";
  document.body.append(link);
  link.click();
  link.remove();
  // The browser has taken the file by now; the address is given back a moment later.
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
