import { useMemo, useState } from "react";
import {
  Banknote,
  BookOpen,
  Briefcase,
  Building2,
  Car,
  CircleDollarSign,
  Cloud,
  Coffee,
  Coins,
  Cpu,
  CreditCard,
  Dumbbell,
  Film,
  Gamepad2,
  Gift,
  Globe,
  GraduationCap,
  Headphones,
  HeartPulse,
  Home,
  Landmark,
  type LucideIcon,
  Mail,
  Music,
  Newspaper,
  Package,
  Phone,
  PiggyBank,
  Plane,
  Repeat,
  Shield,
  Shirt,
  ShoppingBag,
  Smartphone,
  Sparkles,
  TrendingUp,
  Tv,
  Utensils,
  Wallet,
  Wifi,
  Wrench,
  Zap,
} from "lucide-react";

export type IconDomain = "account" | "category" | "subscription";

export interface IconOption {
  id: string;
  label: string;
  domain: IconDomain;
  Icon: LucideIcon;
}

export const ACCOUNT_ICONS: readonly IconOption[] = [
  { id: "wallet", label: "Wallet", domain: "account", Icon: Wallet },
  { id: "bank", label: "Bank", domain: "account", Icon: Landmark },
  { id: "cash", label: "Cash", domain: "account", Icon: Banknote },
  { id: "card", label: "Credit card", domain: "account", Icon: CreditCard },
  { id: "savings", label: "Savings", domain: "account", Icon: PiggyBank },
  { id: "mobile-wallet", label: "Mobile wallet", domain: "account", Icon: Smartphone },
  { id: "institution", label: "Institution", domain: "account", Icon: Building2 },
  { id: "coins", label: "Coins", domain: "account", Icon: Coins },
  { id: "business", label: "Work / Tuition", domain: "account", Icon: Briefcase },
  { id: "reserve", label: "Emergency reserve", domain: "account", Icon: Shield },
  { id: "currency", label: "Foreign currency", domain: "account", Icon: CircleDollarSign },
];

export const CATEGORY_ICONS: readonly IconOption[] = [
  { id: "food", label: "Food & dining", domain: "category", Icon: Utensils },
  { id: "coffee", label: "Coffee & snacks", domain: "category", Icon: Coffee },
  { id: "transport", label: "Transport", domain: "category", Icon: Car },
  { id: "travel", label: "Travel", domain: "category", Icon: Plane },
  { id: "entertainment", label: "Entertainment", domain: "category", Icon: Film },
  { id: "shopping", label: "Shopping", domain: "category", Icon: ShoppingBag },
  { id: "clothing", label: "Clothing", domain: "category", Icon: Shirt },
  { id: "housing", label: "Housing & rent", domain: "category", Icon: Home },
  { id: "education", label: "Education & tuition", domain: "category", Icon: GraduationCap },
  { id: "books", label: "Books & study", domain: "category", Icon: BookOpen },
  { id: "health", label: "Health & medical", domain: "category", Icon: HeartPulse },
  { id: "utilities", label: "Electricity & utilities", domain: "category", Icon: Zap },
  { id: "internet", label: "Internet & Wi-Fi", domain: "category", Icon: Wifi },
  { id: "mobile", label: "Mobile recharge", domain: "category", Icon: Phone },
  { id: "gifts", label: "Gifts & family", domain: "category", Icon: Gift },
  { id: "maintenance", label: "Repairs & tools", domain: "category", Icon: Wrench },
  { id: "income", label: "Salary & growth", domain: "category", Icon: TrendingUp },
  { id: "recurring", label: "Recurring bills", domain: "category", Icon: Repeat },
];

export const SUBSCRIPTION_ICONS: readonly IconOption[] = [
  { id: "streaming", label: "Video streaming", domain: "subscription", Icon: Tv },
  { id: "music", label: "Music & audio", domain: "subscription", Icon: Music },
  { id: "podcasts", label: "Audio & podcasts", domain: "subscription", Icon: Headphones },
  { id: "cloud", label: "Cloud storage", domain: "subscription", Icon: Cloud },
  { id: "news", label: "News & reading", domain: "subscription", Icon: Newspaper },
  { id: "fitness", label: "Fitness & gym", domain: "subscription", Icon: Dumbbell },
  { id: "gaming", label: "Gaming pass", domain: "subscription", Icon: Gamepad2 },
  { id: "software", label: "Software & tools", domain: "subscription", Icon: Cpu },
  { id: "domain", label: "Web & domains", domain: "subscription", Icon: Globe },
  { id: "mail", label: "Email & productivity", domain: "subscription", Icon: Mail },
  { id: "delivery", label: "Delivery membership", domain: "subscription", Icon: Package },
  { id: "membership", label: "General membership", domain: "subscription", Icon: Sparkles },
];

export function iconsForDomain(domain: IconDomain): readonly IconOption[] {
  if (domain === "account") return ACCOUNT_ICONS;
  if (domain === "category") return CATEGORY_ICONS;
  return SUBSCRIPTION_ICONS;
}

export function findIconOption(
  domain: IconDomain,
  id: string | null | undefined,
): IconOption {
  const list = iconsForDomain(domain);
  return list.find((item) => item.id === id) ?? list[0];
}

export interface IconPickerProps {
  domain: IconDomain;
  value: string;
  onChange: (iconId: string) => void;
  label?: string;
  disabled?: boolean;
}

/**
 * Reusable accessible icon picker built strictly on bundled lucide-react icons.
 * Isolated presentation component ready for wiring once persistence supports icon keys.
 */
export function IconPicker({
  domain,
  value,
  onChange,
  label = "Choose icon",
  disabled = false,
}: IconPickerProps) {
  const [query, setQuery] = useState("");
  const options = iconsForDomain(domain);
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return q
      ? options.filter(
          (item) =>
            item.label.toLowerCase().includes(q) ||
            item.id.toLowerCase().includes(q),
        )
      : options;
  }, [options, query]);

  return (
    <fieldset disabled={disabled} className="mint-icon-picker">
      <legend>{label}</legend>
      <input
        type="search"
        aria-label={`Filter ${domain} icons`}
        placeholder={`Filter ${domain} icons`}
        value={query}
        onChange={(e) => setQuery(e.target.value)}
      />
      <div
        role="radiogroup"
        aria-label={label}
        style={{
          display: "grid",
          gridTemplateColumns: "repeat(auto-fill, minmax(112px, 1fr))",
          gap: "8px",
          marginTop: "8px",
        }}
      >
        {filtered.map(({ id, label: text, Icon }) => {
          const selected = id === value;
          return (
            <button
              key={id}
              type="button"
              role="radio"
              aria-checked={selected}
              className={selected ? "active" : ""}
              onClick={() => onChange(id)}
              style={{
                justifyContent: "flex-start",
                border: selected
                  ? "2px solid var(--accent)"
                  : "1px solid var(--border)",
              }}
            >
              <Icon aria-hidden="true" />
              <span>{text}</span>
            </button>
          );
        })}
      </div>
      {!filtered.length && <small>No matching generic icons.</small>}
    </fieldset>
  );
}
