import { useQuery, useMutation } from "@fulala/fulax-react";
import { DEFAULT_LOCALE, t } from "@fulala/i18n";
import { useState } from "react";

export function App() {
  const [token, setToken] = useState<string | null>(localStorage.getItem("adminToken"));
  const me = useQuery("auth:me", { token }) || null;
  const login = useMutation("auth:login");
  const logout = useMutation("auth:logout");

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    try {
      const res: any = await login({ email, password });
      setToken(res.token);
      localStorage.setItem("adminToken", res.token);
    } catch (err) {
      alert("Login failed");
    }
  }

  function handleLogout() {
    logout({ token });
    setToken(null);
    localStorage.removeItem("adminToken");
  }

  if (!me) {
    return (
      <div className="min-h-screen bg-bg flex items-center justify-center p-4">
        <form onSubmit={handleLogin} className="bg-white p-8 rounded-2xl shadow-xl w-full max-w-sm">
          <h1 className="text-2xl font-bold mb-6 text-center">{t(DEFAULT_LOCALE, "common.appName")} Admin</h1>
          <div className="space-y-4">
            <input 
              type="email" placeholder="Email" value={email} onChange={e => setEmail(e.target.value)}
              className="w-full p-3 rounded-lg border border-gray-200"
            />
            <input 
              type="password" placeholder="Password" value={password} onChange={e => setPassword(e.target.value)}
              className="w-full p-3 rounded-lg border border-gray-200"
            />
            <button className="w-full py-3 bg-primary text-white rounded-lg font-bold hover:opacity-90 transition-opacity">
              Sign In
            </button>
          </div>
        </form>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col md:flex-row">
      <aside className="w-full md:w-64 bg-text text-white p-6 flex flex-col">
        <h2 className="text-xl font-bold mb-8">Admin Console</h2>
        <nav className="flex-1 space-y-2">
          <div className="p-3 bg-white/10 rounded-lg cursor-pointer">Menu Editor</div>
          <div className="p-3 hover:bg-white/5 rounded-lg cursor-pointer">Orders</div>
          <div className="p-3 hover:bg-white/5 rounded-lg cursor-pointer">Analytics</div>
          <div className="p-3 hover:bg-white/5 rounded-lg cursor-pointer">Settings</div>
        </nav>
        <button onClick={handleLogout} className="mt-8 p-3 text-left hover:text-primary transition-colors">
          Logout ({me.email})
        </button>
      </aside>
      
      <main className="flex-1 p-8">
        <h1 className="text-3xl font-bold mb-8">Dashboard</h1>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
          <div className="bg-white p-6 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="text-gray-400 text-sm font-bold uppercase mb-2">Live Orders</h3>
            <p className="text-4xl font-bold">0</p>
          </div>
          <div className="bg-white p-6 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="text-gray-400 text-sm font-bold uppercase mb-2">Daily Revenue</h3>
            <p className="text-4xl font-bold">0 Kč</p>
          </div>
          <div className="bg-white p-6 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="text-gray-400 text-sm font-bold uppercase mb-2">Active Tables</h3>
            <p className="text-4xl font-bold">0</p>
          </div>
        </div>
      </main>
    </div>
  );
}
