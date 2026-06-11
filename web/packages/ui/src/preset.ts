import { definePreset } from "unocss";
import { presetUno } from "@unocss/preset-uno";
import { tokens } from "./tokens";

export const presetFulala = definePreset((options: any = {}) => {
  return {
    name: "@fulala/ui-preset",
    presets: [
      presetUno(),
    ],
    theme: {
      colors: {
        primary: "#DC322F", // A placeholder primary red
        secondary: "#268BD2",
        bg: "#FDF6E3",
        text: "#073642",
      },
      breakpoints: {
        sm: `${tokens.breakpoints.sm}px`,
        md: `${tokens.breakpoints.md}px`,
        lg: `${tokens.breakpoints.lg}px`,
        xl: `${tokens.breakpoints.xl}px`,
      },
      spacing: tokens.spacing.reduce((acc, val, i) => {
        acc[i] = `${val / 16}rem`;
        return acc;
      }, {} as Record<number, string>),
    },
    rules: [
      // Custom rules can go here
    ],
  };
});
