"use client";

import { createContext, useContext, type ReactNode } from "react";

import { en, type Messages } from "./en";

export type { Messages } from "./en";

/** The languages the app can show. Sinhala and Tamil are added here once translated. */
const dictionaries = { en } satisfies Record<string, Messages>;

export type Language = keyof typeof dictionaries;
export const defaultLanguage: Language = "en";

const MessagesContext = createContext<Messages>(dictionaries[defaultLanguage]);

export function MessagesProvider({
  language = defaultLanguage,
  children,
}: {
  language?: Language;
  children: ReactNode;
}) {
  return <MessagesContext.Provider value={dictionaries[language]}>{children}</MessagesContext.Provider>;
}

/** The texts of the current language. Every screen reads its wording through this. */
export function useT(): Messages {
  return useContext(MessagesContext);
}
