/**
 * @fulala/i18n — CZ / EN / 中文 dictionaries.
 * Phase 2 ports the full dictionaries from the source repos; this file
 * establishes the API every app uses from day one.
 */

export const LOCALES = ["cs", "en", "zh"] as const;
export type Locale = (typeof LOCALES)[number];

export const DEFAULT_LOCALE: Locale = "cs";

type Dictionary = Record<string, string>;

// Seed entries prove the pipeline end-to-end; the real dictionaries land in Phase 2.
const dictionaries: Record<Locale, Dictionary> = {
  cs: { "common.appName": "FULALA" },
  en: { "common.appName": "FULALA" },
  zh: { "common.appName": "福拉拉" },
};

/**
 * Translates a key, falling back to the default locale, then to the key
 * itself — a missing translation must never blank out the UI.
 */
export function t(locale: Locale, key: string): string {
  return dictionaries[locale][key] ?? dictionaries[DEFAULT_LOCALE][key] ?? key;
}
