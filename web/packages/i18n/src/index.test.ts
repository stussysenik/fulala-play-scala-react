import { describe, expect, it } from "vitest";
import { DEFAULT_LOCALE, LOCALES, t } from "./index";

describe("i18n", () => {
  it("serves all three locales", () => {
    expect(LOCALES).toEqual(["cs", "en", "zh"]);
    expect(t("zh", "common.appName")).toBe("福拉拉");
  });

  it("falls back to the key when a translation is missing", () => {
    expect(t(DEFAULT_LOCALE, "does.not.exist")).toBe("does.not.exist");
  });
});
