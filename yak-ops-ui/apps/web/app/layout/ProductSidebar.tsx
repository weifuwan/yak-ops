import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { NavigationMenu, type NavigationMenuItem } from "@yak-ops/yak-ui";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { getDataServiceAlertUnreadCount } from "@/service/data-service";

import { PlanningIcon } from "../data-modeling/planning/components/icons";
import { IndicatorIcon } from "../data-modeling/indicators/icons";
import { StandardIcon } from "../data-modeling/standards/components/icons";
import { DATA_SERVICE_NAVIGATION, type ProductNavigationItem } from "./navigation";

type ProductSidebarProps = {
  productLabel: string;
  navigation: ProductNavigationItem[];
};

const getItemKey = (item: ProductNavigationItem) => item.id || item.path || item.label;

const mapNavigationItems = (
  items: ProductNavigationItem[],
  alertUnread = 0,
): NavigationMenuItem[] =>
  items.map((item) => {
    const Icon = item.icon;
    const showAlertBadge = item.path === "/data-service/alerts" && alertUnread > 0;
    return {
      key: getItemKey(item),
      label: showAlertBadge ? (
        <span className="inline-flex items-center gap-1.5">
          <span className="truncate">{item.label}</span>
          <span className="rounded-full bg-[#E5484D] px-1.5 py-0.5 text-[10px] font-medium leading-none text-white">
            {alertUnread > 99 ? "99+" : alertUnread}
          </span>
        </span>
      ) : (
        item.label
      ),
      value: item.path,
      groupLabel: item.groupLabel,
      icon: item.indicatorIcon ? (
        <IndicatorIcon name={item.indicatorIcon} monochrome />
      ) : item.standardIcon ? (
        <StandardIcon name={item.standardIcon} className="text-[#3a3d51]" />
      ) : item.svgIcon ? (
        <PlanningIcon name={item.svgIcon} className="text-[#3a3d51]" />
      ) : Icon ? (
        <Icon size={16} strokeWidth={1.8} className="text-[#3a3d51]" />
      ) : undefined,
      children: item.children ? mapNavigationItems(item.children) : undefined,
    };
  });

const findActiveItem = (
  items: ProductNavigationItem[],
  pathname: string,
): ProductNavigationItem | undefined => {
  const matches: ProductNavigationItem[] = [];

  const visit = (nodes: ProductNavigationItem[]) => {
    nodes.forEach((item) => {
      if (item.alternatePaths?.includes(pathname)) matches.push(item);
      if (item.path && (pathname === item.path || pathname.startsWith(item.path + "/"))) {
        matches.push(item);
      }
      if (item.children?.length) visit(item.children);
    });
  };

  visit(items);
  return matches.sort((left, right) => (right.path?.length || 0) - (left.path?.length || 0))[0];
};

export default function ProductSidebar({ productLabel, navigation }: ProductSidebarProps) {
  const location = useLocation();
  const navigate = useNavigate();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const isDataService = navigation === DATA_SERVICE_NAVIGATION;
  const alertUnreadQuery = useQuery({
    queryKey: ["data-service", scope, "alert-unread", "nav"],
    queryFn: ({ signal }) => getDataServiceAlertUnreadCount(undefined, signal),
    enabled: isDataService && Boolean(scope),
    refetchInterval: 30_000,
  });
  const alertUnread = isDataService ? (alertUnreadQuery.data ?? 0) : 0;
  const menuItems = useMemo(
    () => mapNavigationItems(navigation, alertUnread),
    [alertUnread, navigation],
  );
  const activeItem = useMemo(
    () => findActiveItem(navigation, location.pathname),
    [navigation, location.pathname],
  );

  return (
    <aside className="flex w-48 shrink-0 flex-col border-r border-[#e6e8eb] bg-[#FAFAFA]">
      {!navigation[0]?.groupLabel && navigation[0]?.label !== productLabel && (
        <div className="px-3 pb-2 pt-4 text-[11px] font-medium text-[#8b929e]">{productLabel}</div>
      )}
      <NavigationMenu
        ariaLabel={productLabel}
        items={menuItems}
        activeKey={activeItem ? getItemKey(activeItem) : undefined}
        showNestedIcons={false}
        onSelect={(item) => {
          if (item.value) navigate(item.value);
        }}
      />
    </aside>
  );
}
