/**
 * @fulala/fulax-react — the Convex-style client for the Fulax core.
 *
 * Phase 2 fills this in with a WebSocket client and the
 * useQuery / useMutation / useAction hooks (reconnect + resubscribe).
 *
 * Hard rule, enforced from day one: NO DOM access in this package.
 * Everything goes through injectable transports so the same client
 * runs in the browser today and in Expo (React Native) later.
 */

export * from "./client";
export * from "./react";

/** Wire-protocol revision shared with the Scala server. */
export const FULAX_PROTOCOL_VERSION = 1;

/** A Fulax function reference, e.g. "menu:listByCategory". */
export type FunctionRef = `${string}:${string}`;

/** Parses "module:function" into its parts; the server uses the same split. */
export function parseFunctionRef(ref: FunctionRef): { module: string; fn: string } {
  const idx = ref.indexOf(":");
  if (idx <= 0 || idx === ref.length - 1) {
    throw new Error(`Invalid Fulax function ref: "${ref}" (expected "module:function")`);
  }
  return { module: ref.slice(0, idx), fn: ref.slice(idx + 1) };
}
