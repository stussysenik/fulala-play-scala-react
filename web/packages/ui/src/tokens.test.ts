import { describe, expect, it } from "vitest";
import { tokens } from "./tokens";

describe("ui tokens", () => {
  it("orders breakpoints mobile-first", () => {
    const values = Object.values(tokens.breakpoints);
    expect(values).toEqual([...values].sort((a, b) => a - b));
  });
});
