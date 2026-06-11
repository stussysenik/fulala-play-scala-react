import { useQuery } from "@fulala/fulax-react";
import { DEFAULT_LOCALE, t } from "@fulala/i18n";

export function App() {
  const media = useQuery("content:listMedia") || [];
  const settings = useQuery("content:getSettings") || {};

  return (
    <div className="min-h-screen bg-bg text-text font-sans">
      <header className="py-20 px-4 text-center bg-primary text-white">
        <h1 className="text-6xl font-bold mb-4">{t(DEFAULT_LOCALE, "common.appName")}</h1>
        <p className="text-xl max-w-md mx-auto">Modern reactive platform for restaurants.</p>
      </header>

      <main className="max-w-4xl mx-auto py-16 px-4">
        <section className="mb-20">
          <h2 className="text-4xl font-bold mb-8">Our Story</h2>
          <div className="prose text-lg leading-relaxed">
            Founded in 2026, FULALA is a new take on digital hospitality. 
            Built on top of Fulax, our own reactive data core.
          </div>
        </section>

        <section className="mb-20">
          <h2 className="text-4xl font-bold mb-8">Gallery</h2>
          <div className="grid grid-cols-2 md:grid-cols-3 gap-4">
            {media.length === 0 ? (
              <p className="col-span-full text-center py-8 bg-gray-100 rounded">No media found.</p>
            ) : (
              media.map((m: any) => (
                <div key={m.id} className="aspect-square bg-gray-200 rounded-lg overflow-hidden shadow-sm hover:shadow-md transition-shadow">
                  <img src={`/var/files/${m.filename}`} alt="" className="w-full h-full object-cover" />
                </div>
              ))
            )}
          </div>
        </section>
      </main>

      <footer className="py-12 px-4 bg-text text-white text-center">
        <p>© 2026 FULALA. Built with Scala 3 & React 19.</p>
      </footer>
    </div>
  );
}
