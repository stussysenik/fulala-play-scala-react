import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";
import UnoCSS from "unocss/vite";

// Dev: Vite serves the SPA, Play (:9000) serves data — the proxy makes them
// one origin so cookies and WebSockets behave exactly like production,
// where Play serves these built assets itself.
export default defineConfig({
  plugins: [react(), UnoCSS()],
  server: {
    port: 5173,
    proxy: {
      "/fulax": { target: "http://localhost:9000", ws: true },
      "/healthz": { target: "http://localhost:9000" },
    },
  },
});
