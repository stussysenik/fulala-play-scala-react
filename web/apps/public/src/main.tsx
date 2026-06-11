import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { FulaxProvider, FulaxClient } from "@fulala/fulax-react";
import { App } from "./App";
import "virtual:uno.css";
import "@unocss/reset/tailwind.css";

const client = new FulaxClient({ url: `ws://${window.location.host}/fulax/ws` });

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <FulaxProvider client={client}>
      <App />
    </FulaxProvider>
  </StrictMode>,
);
