export interface AccentPreset {
  id: string;
  name: string;
  lightPrimary: string;
  lightOnPrimary: string;
  lightTint: string;
  lightOnSelected: string;
  darkPrimary: string;
  darkOnPrimary: string;
  darkTint: string;
  darkOnSelected: string;
}

/**
 * Curated Mint accent presets. Default matches M01 Mint Palette exactly.
 * All foreground/background pairs exceed WCAG AA 4.5:1 in both themes.
 */
export const ACCENT_PRESETS: readonly AccentPreset[] = [
  {
    id: "mint",
    name: "Mint (Default)",
    lightPrimary: "#006B50",
    lightOnPrimary: "#FFFFFF",
    lightTint: "#D5F6E8",
    lightOnSelected: "#00543F",
    darkPrimary: "#65E6B9",
    darkOnPrimary: "#073528",
    darkTint: "#153E32",
    darkOnSelected: "#A0F4D6",
  },
  {
    id: "teal",
    name: "Deep Teal",
    lightPrimary: "#005F6B",
    lightOnPrimary: "#FFFFFF",
    lightTint: "#D4F1F4",
    lightOnSelected: "#004B54",
    darkPrimary: "#6ADCE8",
    darkOnPrimary: "#042E34",
    darkTint: "#12393F",
    darkOnSelected: "#A4ECF4",
  },
  {
    id: "slate",
    name: "Monochrome Slate",
    lightPrimary: "#2D3B37",
    lightOnPrimary: "#FFFFFF",
    lightTint: "#E1E8E6",
    lightOnSelected: "#1E2A27",
    darkPrimary: "#C8D8D2",
    darkOnPrimary: "#111A18",
    darkTint: "#273430",
    darkOnSelected: "#E3EEEA",
  },
  {
    id: "cobalt",
    name: "Cobalt",
    lightPrimary: "#23519E",
    lightOnPrimary: "#FFFFFF",
    lightTint: "#DCE8FA",
    lightOnSelected: "#1A3E7A",
    darkPrimary: "#94BFFF",
    darkOnPrimary: "#0A2552",
    darkTint: "#1A3257",
    darkOnSelected: "#C2DAFF",
  },
  {
    id: "indigo",
    name: "Indigo",
    lightPrimary: "#583A96",
    lightOnPrimary: "#FFFFFF",
    lightTint: "#EAE2FA",
    lightOnSelected: "#432A75",
    darkPrimary: "#C7ACFF",
    darkOnPrimary: "#25124B",
    darkTint: "#302054",
    darkOnSelected: "#DFCFFF",
  },
];

function parseHex(hex: string): [number, number, number] | null {
  const clean = hex.trim().replace(/^#/, "");
  if (!/^[0-9a-fA-F]{6}$/.test(clean)) return null;
  return [
    parseInt(clean.slice(0, 2), 16),
    parseInt(clean.slice(2, 4), 16),
    parseInt(clean.slice(4, 6), 16),
  ];
}

export function contrastRatio(hexA: string, hexB: string): number {
  const a = parseHex(hexA);
  const b = parseHex(hexB);
  if (!a || !b) return 0;
  const lum = ([r, g, bl]: [number, number, number]) => {
    const f = (c: number) => {
      const s = c / 255;
      return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    };
    return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(bl);
  };
  const l1 = lum(a);
  const l2 = lum(b);
  return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
}

export function isPresetReadable(preset: AccentPreset): boolean {
  return (
    contrastRatio(preset.lightOnPrimary, preset.lightPrimary) >= 4.5 &&
    contrastRatio(preset.lightOnSelected, preset.lightTint) >= 4.5 &&
    contrastRatio(preset.lightPrimary, "#FFFFFF") >= 4.5 &&
    contrastRatio(preset.darkOnPrimary, preset.darkPrimary) >= 4.5 &&
    contrastRatio(preset.darkOnSelected, preset.darkTint) >= 4.5 &&
    contrastRatio(preset.darkPrimary, "#182220") >= 4.5
  );
}

export interface AccentColorPickerProps {
  value: string;
  onChange: (presetId: string) => void;
  disabled?: boolean;
}

export function AccentColorPicker({
  value,
  onChange,
  disabled = false,
}: AccentColorPickerProps) {
  return (
    <fieldset disabled={disabled}>
      <legend>Accent palette</legend>
      <div
        role="radiogroup"
        aria-label="Accent color preset"
        style={{ display: "flex", flexWrap: "wrap", gap: "8px", marginTop: "8px" }}
      >
        {ACCENT_PRESETS.map((preset) => {
          const selected = preset.id === value;
          return (
            <button
              key={preset.id}
              type="button"
              role="radio"
              aria-checked={selected}
              onClick={() => onChange(preset.id)}
              style={{
                border: selected
                  ? `2px solid ${preset.lightPrimary}`
                  : "1px solid var(--border)",
                background: selected ? "var(--tint)" : "var(--card)",
              }}
            >
              <span
                aria-hidden="true"
                style={{
                  width: 14,
                  height: 14,
                  borderRadius: "50%",
                  background: preset.lightPrimary,
                  display: "inline-block",
                }}
              />
              <span>{preset.name}</span>
            </button>
          );
        })}
      </div>
      {value !== "mint" && (
        <button
          type="button"
          onClick={() => onChange("mint")}
          style={{ marginTop: "8px" }}
        >
          Restore Mint defaults
        </button>
      )}
    </fieldset>
  );
}

export interface TransactionColorPreviewProps {
  accentId?: string;
  colorCodedAmounts?: boolean;
  masked?: boolean;
}

/**
 * Dual-theme transaction preview verifying category-first layout, optional notes,
 * M01 minimal vs optional financial color coding, and WCAG readability in both modes.
 */
export function TransactionColorPreview({
  accentId = "mint",
  colorCodedAmounts = false,
  masked = false,
}: TransactionColorPreviewProps) {
  const preset =
    ACCENT_PRESETS.find((p) => p.id === accentId) ?? ACCENT_PRESETS[0];

  const sampleRows = [
    { title: "Food", note: "Chicken biryani", account: "bKash", amount: "−৳450", kind: "expense" as const },
    { title: "Entertainment", note: "", account: "Cash", amount: "−৳100", kind: "expense" as const },
    { title: "Tuition", note: "December salary", account: "DBBL", amount: "+৳8,000", kind: "income" as const },
    { title: "Transfer", note: "DBBL → bKash", account: "DBBL", amount: "→ ৳2,000", kind: "transfer" as const },
  ];

  const renderMode = (mode: "light" | "dark") => {
    const isDark = mode === "dark";
    const bg = isDark ? "#182220" : "#FFFFFF";
    const fg = isDark ? "#F0F7F4" : "#142823";
    const muted = isDark ? "#B2C5BE" : "#50645D";
    const border = isDark ? "#31433E" : "#DCE6E1";
    const primary = isDark ? preset.darkPrimary : preset.lightPrimary;
    const expenseColor = isDark ? "#FF94A3" : "#B33045";
    const incomeColor = isDark ? "#91DF92" : "#176B38";
    const transferColor = isDark ? "#94BFFF" : "#2859AD";

    return (
      <div
        key={mode}
        style={{
          background: bg,
          color: fg,
          border: `1px solid ${border}`,
          borderRadius: 14,
          padding: 14,
          display: "grid",
          gap: 8,
        }}
      >
        <small style={{ color: muted, fontWeight: 600 }}>
          {isDark ? "Dark preview" : "Light preview"} · {preset.name}
        </small>
        {sampleRows.map((row) => {
          const amountColor = !colorCodedAmounts
            ? row.kind === "income"
              ? primary
              : fg
            : row.kind === "income"
              ? incomeColor
              : row.kind === "expense"
                ? expenseColor
                : transferColor;
          return (
            <div
              key={row.title}
              style={{
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
                gap: 12,
                paddingTop: 6,
                borderTop: `1px solid ${border}`,
              }}
            >
              <div>
                <div style={{ fontWeight: 600 }}>{row.title}</div>
                {row.note && (
                  <small style={{ color: muted, display: "block" }}>
                    {row.note}
                  </small>
                )}
              </div>
              <div style={{ textAlign: "right" }}>
                <div style={{ fontWeight: 600, color: amountColor }}>
                  {masked ? "••••" : row.amount}
                </div>
                <small style={{ color: muted }}>{row.account}</small>
              </div>
            </div>
          );
        })}
      </div>
    );
  };

  return (
    <section
      aria-label="Theme and transaction color preview"
      style={{
        display: "grid",
        gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))",
        gap: 12,
      }}
    >
      {renderMode("light")}
      {renderMode("dark")}
    </section>
  );
}
