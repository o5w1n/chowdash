"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  CheckSquare,
  Flame,
  LayoutDashboard,
  MapPin,
  ShoppingBag,
  Users,
  Wallet,
} from "lucide-react";

const NAV_ITEMS = [
  { href: "/", label: "Overview", icon: LayoutDashboard },
  { href: "/approvals", label: "Approvals", icon: CheckSquare },
  { href: "/orders", label: "Orders", icon: ShoppingBag },
  { href: "/finance", label: "Finance", icon: Wallet },
  { href: "/directory", label: "Directory", icon: Users },
  { href: "/campus", label: "Campus & Settings", icon: MapPin },
] as const;

export function Sidebar() {
  const pathname = usePathname();

  return (
    <aside className="flex w-64 shrink-0 flex-col border-r border-cream-variant bg-surface">
      <div className="flex h-16 items-center gap-3 border-b border-cream-variant px-5">
        <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember text-white shadow-sm">
          <Flame className="h-5 w-5" />
        </div>
        <div className="min-w-0">
          <p className="truncate text-base font-bold tracking-tight text-ink">
            ChowDash
          </p>
          <p className="truncate text-xs font-medium text-muted-ink">
            Admin Console
          </p>
        </div>
      </div>

      <nav className="flex-1 space-y-1 p-3" aria-label="Primary navigation">
        {NAV_ITEMS.map(({ href, label, icon: Icon }) => {
          const isActive =
            href === "/"
              ? pathname === "/"
              : pathname === href || pathname.startsWith(`${href}/`);

          return (
            <Link
              key={href}
              href={href}
              className={`flex items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm font-semibold transition-colors ${
                isActive
                  ? "bg-ember text-white shadow-sm"
                  : "text-muted-ink hover:bg-cream hover:text-ink"
              }`}
              aria-current={isActive ? "page" : undefined}
            >
              <Icon className="h-4 w-4 shrink-0" />
              <span className="truncate">{label}</span>
            </Link>
          );
        })}
      </nav>

      <div className="border-t border-cream-variant px-4 py-3 text-xs text-muted-ink">
        Academic City University
        <span className="block text-[11px] opacity-80">Haatso, Accra • GHS</span>
      </div>
    </aside>
  );
}
