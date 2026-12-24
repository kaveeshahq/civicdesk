/**
 * Puts values into a text: `fill("Hello {name}", { name: "Nimal" })` gives "Hello Nimal".
 * A placeholder with no value is left as it is, so a mistake is visible instead of silent.
 */
export function fill(template: string, values: Record<string, string | number>): string {
  return template.replace(/\{(\w+)\}/g, (placeholder, key: string) =>
    key in values ? String(values[key]) : placeholder,
  );
}
