import React, { createContext, useContext, useEffect, useState, useMemo } from "react";
import { FulaxClient } from "./client";
import type { JsonObject } from "./client";

const FulaxContext = createContext<FulaxClient | null>(null);

export function FulaxProvider({ client, children }: { client: FulaxClient; children: React.ReactNode }) {
  useEffect(() => {
    client.connect();
    return () => {
      client.close();
    };
  }, [client]);

  return <FulaxContext.Provider value={client}>{children}</FulaxContext.Provider>;
}

export function useFulax(): FulaxClient {
  const ctx = useContext(FulaxContext);
  if (!ctx) {
    throw new Error("useFulax must be used within a FulaxProvider");
  }
  return ctx;
}

export function useQuery<T = any>(fn: string, args: JsonObject = {}): T | undefined {
  const client = useFulax();
  
  // Stable reference for args to avoid resubscribing on every render
  const argsStr = JSON.stringify(args);
  const stableArgs = useMemo(() => JSON.parse(argsStr), [argsStr]);

  const [data, setData] = useState<T | undefined>(undefined);
  const [error, setError] = useState<Error | undefined>(undefined);

  useEffect(() => {
    let mounted = true;
    const unsubscribe = client.subscribe(fn, stableArgs, (value, err) => {
      if (!mounted) return;
      if (err) {
        setError(err);
        setData(undefined);
      } else {
        setData(value);
        setError(undefined);
      }
    });

    return () => {
      mounted = false;
      unsubscribe();
    };
  }, [client, fn, stableArgs]);

  if (error) {
    throw error;
  }

  return data;
}

export function useMutation(fn: string) {
  const client = useFulax();
  return (args: JsonObject = {}) => client.mutation(fn, args);
}

export function useAction(fn: string) {
  const client = useFulax();
  return (args: JsonObject = {}) => client.action(fn, args);
}
