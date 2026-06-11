import { FULAX_PROTOCOL_VERSION, parseFunctionRef } from "./index";

export type JsonValue = string | number | boolean | null | { [key: string]: JsonValue } | JsonValue[];
export type JsonObject = { [key: string]: JsonValue };

export interface FulaxClientOptions {
  url: string;
}

export type SubscriptionCallback = (value: any, error?: Error) => void;

interface PendingRequest {
  resolve: (value: any) => void;
  reject: (error: Error) => void;
}

interface ActiveSubscription {
  fn: string;
  args: JsonObject;
  callbacks: Set<SubscriptionCallback>;
  lastValue?: any;
  lastError?: Error;
}

export class FulaxClient {
  private url: string;
  private ws: WebSocket | null = null;
  private connected = false;
  
  private nextSubId = 1;
  private nextReqId = 1;

  private subscriptions = new Map<string, ActiveSubscription>();
  private pendingRequests = new Map<string, PendingRequest>();

  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectDelay = 1000;

  constructor(options: FulaxClientOptions) {
    this.url = options.url;
  }

  public connect() {
    if (this.ws) return;
    this.ws = new WebSocket(this.url);

    this.ws.onopen = () => {
      this.connected = true;
      this.reconnectDelay = 1000;
      // Resubscribe all active subscriptions
      for (const [subId, sub] of this.subscriptions.entries()) {
        this.send({ type: "subscribe", subId, fn: sub.fn, args: sub.args });
      }
    };

    this.ws.onmessage = (event) => {
      try {
        const msg = JSON.parse(event.data);
        this.handleMessage(msg);
      } catch (e) {
        console.error("FulaxClient: Failed to parse message", e);
      }
    };

    this.ws.onclose = () => {
      this.ws = null;
      this.connected = false;
      this.scheduleReconnect();
    };

    this.ws.onerror = (e) => {
      // ws.onclose will handle the reconnection
    };
  }

  public close() {
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    this.reconnectTimer = null;
    if (this.ws) {
      this.ws.close();
      this.ws = null;
    }
    this.connected = false;
  }

  private scheduleReconnect() {
    if (this.reconnectTimer) return;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.reconnectDelay = Math.min(this.reconnectDelay * 2, 30000);
      this.connect();
    }, this.reconnectDelay);
  }

  private send(msg: any) {
    if (this.ws && this.connected) {
      this.ws.send(JSON.stringify(msg));
    }
  }

  private handleMessage(msg: any) {
    switch (msg.type) {
      case "data": {
        const sub = this.subscriptions.get(msg.subId);
        if (sub) {
          sub.lastValue = msg.value;
          sub.lastError = undefined;
          sub.callbacks.forEach(cb => cb(msg.value));
        }
        break;
      }
      case "subError": {
        const sub = this.subscriptions.get(msg.subId);
        if (sub) {
          const err = new Error(msg.message);
          err.name = msg.code;
          sub.lastError = err;
          sub.callbacks.forEach(cb => cb(undefined, err));
        }
        break;
      }
      case "result": {
        const req = this.pendingRequests.get(msg.requestId);
        if (req) {
          this.pendingRequests.delete(msg.requestId);
          req.resolve(msg.value);
        }
        break;
      }
      case "error": {
        const req = this.pendingRequests.get(msg.requestId);
        if (req) {
          this.pendingRequests.delete(msg.requestId);
          const err = new Error(msg.message);
          err.name = msg.code;
          req.reject(err);
        }
        break;
      }
      case "pong":
        break;
    }
  }

  public subscribe(fn: string, args: JsonObject, callback: SubscriptionCallback): () => void {
    // Find existing sub with same fn and args (deep equal would be best, using JSON.stringify for now)
    const argsStr = JSON.stringify(args);
    let subId = "";
    let sub: ActiveSubscription | undefined;

    for (const [id, s] of this.subscriptions.entries()) {
      if (s.fn === fn && JSON.stringify(s.args) === argsStr) {
        subId = id;
        sub = s;
        break;
      }
    }

    if (!sub) {
      subId = `sub_${this.nextSubId++}`;
      sub = { fn, args, callbacks: new Set() };
      this.subscriptions.set(subId, sub);
      this.send({ type: "subscribe", subId, fn, args });
    }

    sub.callbacks.add(callback);

    // If we already have data, call immediately
    if (sub.lastValue !== undefined || sub.lastError !== undefined) {
      callback(sub.lastValue, sub.lastError);
    }

    return () => {
      if (!sub) return;
      sub.callbacks.delete(callback);
      if (sub.callbacks.size === 0) {
        this.subscriptions.delete(subId);
        this.send({ type: "unsubscribe", subId });
      }
    };
  }

  private call(type: "mutation" | "action", fn: string, args: JsonObject): Promise<any> {
    return new Promise((resolve, reject) => {
      const requestId = `req_${this.nextReqId++}`;
      this.pendingRequests.set(requestId, { resolve, reject });
      
      // If disconnected, this would currently queue or drop. Let's just send and if it drops, it times out or we should handle it.
      // A more robust client might queue it until reconnected.
      if (!this.connected) {
        reject(new Error("Not connected to Fulax"));
        this.pendingRequests.delete(requestId);
        return;
      }

      this.send({ type, requestId, fn, args });
    });
  }

  public mutation(fn: string, args: JsonObject): Promise<any> {
    return this.call("mutation", fn, args);
  }

  public action(fn: string, args: JsonObject): Promise<any> {
    return this.call("action", fn, args);
  }
}
