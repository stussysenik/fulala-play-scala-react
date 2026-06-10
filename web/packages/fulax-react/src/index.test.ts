import { describe, expect, it } from "vitest";
import { FULAX_PROTOCOL_VERSION, parseFunctionRef } from "./index";

describe("fulax-react", () => {
  it("exposes the protocol version", () => {
    expect(FULAX_PROTOCOL_VERSION).toBe(1);
  });

  it("parses module:function refs", () => {
    expect(parseFunctionRef("menu:listByCategory")).toEqual({
      module: "menu",
      fn: "listByCategory",
    });
  });

  it("rejects malformed refs", () => {
    expect(() => parseFunctionRef("menu:" as never)).toThrow();
    expect(() => parseFunctionRef(":list" as never)).toThrow();
  });
});
