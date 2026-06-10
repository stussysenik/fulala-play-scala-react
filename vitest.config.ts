import { defineConfig } from "vitest/config";

// One config tests the whole workspace: vitest discovers every package's
// tests so `bun run test:web` at the root is the single web-test entrypoint
// (locally and in CI).
export default defineConfig({
  test: {
    include: ["web/**/src/**/*.test.{ts,tsx}"],
  },
});
