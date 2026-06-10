import { DEFAULT_LOCALE, t } from "@fulala/i18n";

export function App() {
  return <h1>{t(DEFAULT_LOCALE, "common.appName")} — public</h1>;
}
