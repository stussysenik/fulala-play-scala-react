import { useQuery } from "@fulala/fulax-react";
import { DEFAULT_LOCALE, t } from "@fulala/i18n";
import { useState } from "react";

export function App() {
  const [activeCategory, setActiveCategory] = useState<string | null>(null);
  const categories = useQuery("menu:listCategories") || [];
  const items = useQuery(activeCategory ? "menu:listByCategory" : "menu:listItems", 
    activeCategory ? { categoryId: activeCategory } : {}) || [];

  return (
    <div className="min-h-screen bg-bg text-text font-sans flex flex-col">
      <header className="p-6 bg-white shadow-sm sticky top-0 z-10">
        <h1 className="text-2xl font-bold text-primary mb-4">{t(DEFAULT_LOCALE, "common.appName")} — Menu</h1>
        <nav className="flex gap-2 overflow-x-auto pb-2 scrollbar-hide">
          <button 
            onClick={() => setActiveCategory(null)}
            className={`px-4 py-2 rounded-full whitespace-nowrap transition-colors ${!activeCategory ? 'bg-primary text-white' : 'bg-gray-100'}`}
          >
            All
          </button>
          {categories.map((c: any) => (
            <button 
              key={c.id}
              onClick={() => setActiveCategory(c.id)}
              className={`px-4 py-2 rounded-full whitespace-nowrap transition-colors ${activeCategory === c.id ? 'bg-primary text-white' : 'bg-gray-100'}`}
            >
              {c.slug}
            </button>
          ))}
        </nav>
      </header>

      <main className="flex-1 p-6">
        <div className="grid gap-6 md:grid-cols-2">
          {items.map((item: any) => (
            <div key={item.id} className="bg-white p-4 rounded-xl shadow-sm border border-gray-100 flex gap-4">
              <div className="flex-1">
                <div className="flex justify-between items-start mb-1">
                  <h3 className="text-lg font-bold uppercase tracking-tight">{item.slug}</h3>
                  <span className="font-bold text-primary">{item.doc?.price || '—'} Kč</span>
                </div>
                <p className="text-sm text-gray-500 line-clamp-2 mb-2">
                  {item.doc?.description || 'No description available.'}
                </p>
                <div className="flex gap-2">
                  {item.doc?.allergens?.map((a: string) => (
                    <span key={a} className="text-[10px] bg-gray-100 px-1.5 py-0.5 rounded text-gray-400 font-bold uppercase">{a}</span>
                  ))}
                </div>
              </div>
            </div>
          ))}
        </div>
      </main>

      <footer className="p-6 bg-gray-50 text-center text-xs text-gray-400">
        Scan QR code on your table to order.
      </footer>
    </div>
  );
}
