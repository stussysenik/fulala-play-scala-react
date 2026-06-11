import { DEFAULT_LOCALE, t } from "@fulala/i18n";
import { useQuery } from "@fulala/fulax-react";

export function App() {
  const categories = useQuery("menu:listCategories");

  return (
    <div>
      <h1>{t(DEFAULT_LOCALE, "common.appName")} — menu</h1>
      <h2>Categories:</h2>
      {categories === undefined ? (
        <p>Loading...</p>
      ) : (
        <ul>
          {categories.map((c: any) => (
            <li key={c.id}>{c.slug}</li>
          ))}
        </ul>
      )}
    </div>
  );
}
