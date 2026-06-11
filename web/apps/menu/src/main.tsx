import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import { FulaxProvider, FulaxClient } from "@fulala/fulax-react";

// Protocol relative URL points to the same origin (the Vite proxy forwards /fulax to Play)
const client = new FulaxClient({ url: `ws://${window.location.host}/fulax/ws` });

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <FulaxProvider client={client}>
      <App />
    </FulaxProvider>
  </StrictMode>,
);
