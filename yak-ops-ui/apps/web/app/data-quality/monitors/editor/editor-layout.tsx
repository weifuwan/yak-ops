import { Button } from "@yak-ops/yak-ui";
import { ArrowLeft } from "lucide-react";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";

const sections = [
  ["basic-config", "基本配置"],
  ["compare-datasets", "对比数据集"],
  ["quality-rules", "选择质量规则"],
  ["schedule-settings", "运行设置"],
  ["notification-settings", "质量问题处理策略"],
] as const;
export type SectionKey = (typeof sections)[number][0];

export function useSectionNavigation() {
  const root = useRef<HTMLDivElement>(null);
  const requested = useRef<SectionKey>();
  const [active, setActive] = useState<SectionKey>("basic-config");
  function locate(id: SectionKey) {
    const container = root.current;
    const target = container?.querySelector<HTMLElement>(`#${id}`);
    if (!target || !container) return;
    const top =
      target.getBoundingClientRect().top -
      container.getBoundingClientRect().top +
      container.scrollTop;
    requested.current = id;
    container.scrollTo({
      top: id === "basic-config" ? 0 : top - (container.clientWidth < 960 ? 42 : 0),
      behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "instant"
        : "smooth",
    });
    target.focus({ preventScroll: true });
    setActive(id);
  }
  useEffect(() => {
    const container = root.current;
    if (!container) return;
    if (window.location.hash === "#notification-settings") locate("notification-settings");
    const elements = sections.map(([id]) => container.querySelector<HTMLElement>(`#${id}`));
    let frame = 0;
    function sync() {
      if (!container) return;
      const atBottom =
        container.scrollTop > 0 &&
        container.scrollHeight - container.clientHeight - container.scrollTop < 3;
      const threshold = container.getBoundingClientRect().top + 96;
      let current: SectionKey = "basic-config";
      elements.forEach((element, i) => {
        if (element && element.getBoundingClientRect().top <= threshold) current = sections[i][0];
      });
      if (atBottom && requested.current) {
        const target = container.querySelector<HTMLElement>(`#${requested.current}`);
        if (
          target &&
          target.getBoundingClientRect().top >= container.getBoundingClientRect().top - 2
        ) {
          setActive(requested.current);
          return;
        }
      }
      setActive(atBottom ? "notification-settings" : current);
    }
    function update() {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(sync);
    }
    function clearRequest() {
      requested.current = undefined;
    }
    const observer = new ResizeObserver(update);
    observer.observe(container);
    elements.forEach((element) => {
      if (element) observer.observe(element);
    });
    container.addEventListener("scroll", update, { passive: true });
    container.addEventListener("wheel", clearRequest, { passive: true });
    container.addEventListener("touchstart", clearRequest, { passive: true });
    return () => {
      cancelAnimationFrame(frame);
      observer.disconnect();
      container.removeEventListener("scroll", update);
      container.removeEventListener("wheel", clearRequest);
      container.removeEventListener("touchstart", clearRequest);
    };
  }, []);
  return { root, active, locate };
}

export function EditorLayout({
  navigation,
  editing,
  fromTable,
  backPath,
  saving,
  onSave,
  onCancel,
  error,
  children,
}: {
  navigation: ReturnType<typeof useSectionNavigation>;
  editing: boolean;
  fromTable: boolean;
  backPath: string;
  saving: boolean;
  onSave: () => void;
  onCancel: () => void;
  error?: string;
  children: Record<SectionKey, ReactNode>;
}) {
  const title = editing ? "编辑质量监控" : "新建质量监控";
  return (
    <div className="@container flex h-full min-h-0 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)] text-xs text-[var(--yak-components-panel-text)]">
      <div ref={navigation.root} className="min-h-0 flex-1 overflow-y-auto">
        <header className="space-y-2 border-b border-[var(--yak-components-panel-border)] px-6 py-3 @max-[640px]:px-4">
          <nav
            aria-label="面包屑"
            className="flex flex-wrap items-center gap-1.5 text-[var(--yak-components-muted-text)]"
          >
            <Link to="/data-quality" className="hover:underline">
              数据质量
            </Link>
            /
            {editing && !fromTable ? (
              <>
                质量运维 /{" "}
                <Link to={backPath} className="hover:underline">
                  质量监控
                </Link>
              </>
            ) : (
              <>
                规则配置 /{" "}
                <Link to="/data-quality/tables" className="hover:underline">
                  按表配置
                </Link>{" "}
                /{" "}
                <Link to={backPath} className="hover:underline">
                  表质量详情
                </Link>
              </>
            )}
            / <span aria-current="page">{title}</span>
          </nav>
          <div className="flex items-center gap-2">
            <button
              type="button"
              aria-label="返回"
              disabled={saving}
              onClick={onCancel}
              className="cursor-pointer hover:text-[var(--yak-color-primary)]"
            >
              <ArrowLeft size={18} />
            </button>
            <h1 className="text-2xl font-semibold leading-8">{title}</h1>
          </div>
        </header>
        <div className="relative flex flex-col gap-x-6 px-6 @max-[640px]:px-4 @min-[960px]:flex-row-reverse">
          <nav
            aria-label="配置区块定位"
            className="sticky top-0 z-10 flex shrink-0 gap-5 overflow-x-auto border-b border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] @min-[960px]:top-4 @min-[960px]:z-auto @min-[960px]:w-40 @min-[960px]:flex-col @min-[960px]:gap-0 @min-[960px]:self-start @min-[960px]:border-0 @min-[1400px]:w-48"
          >
            {sections.map(([id, label]) => (
              <button
                key={id}
                type="button"
                aria-current={navigation.active === id ? "location" : undefined}
                onClick={() => navigation.locate(id)}
                className="group relative flex h-10 shrink-0 cursor-pointer items-center gap-2 whitespace-nowrap text-left hover:text-[var(--yak-color-primary)] aria-[current=location]:font-semibold aria-[current=location]:text-[var(--yak-color-primary)] @min-[960px]:h-11 @min-[960px]:not-last:after:absolute @min-[960px]:not-last:after:top-[30px] @min-[960px]:not-last:after:left-[5px] @min-[960px]:not-last:after:h-7 @min-[960px]:not-last:after:border-l @min-[960px]:not-last:after:border-[var(--yak-components-panel-border)]"
              >
                <span className="hidden size-[11px] rounded-full border border-[var(--yak-components-control-border)] group-aria-[current=location]:border-[var(--yak-color-primary)] group-aria-[current=location]:bg-[var(--yak-color-primary)] @min-[960px]:block" />
                {label}
              </button>
            ))}
          </nav>
          <div className="min-w-0 flex-1 divide-y divide-[var(--yak-components-panel-border)]">
            {sections.map(([id, title]) => (
              <section
                key={id}
                id={id}
                tabIndex={-1}
                aria-labelledby={id + "-heading"}
                className="space-y-2 py-5 outline-none first:pt-6"
              >
                <h2 id={id + "-heading"} className="mb-2 text-base font-semibold">
                  {title}
                </h2>
                {children[id]}
              </section>
            ))}
          </div>
        </div>
      </div>
      <footer className="flex shrink-0 items-center gap-3 border-t border-[var(--yak-components-panel-border)] px-6 py-3 @max-[640px]:px-4">
        <Button size="sm" variant="primary" isPending={saving} isDisabled={saving} onClick={onSave}>
          保存
        </Button>
        <Button size="sm" variant="secondary" isDisabled={saving} onClick={onCancel}>
          取消
        </Button>
        {error && (
          <span
            role="alert"
            className="max-h-16 overflow-auto break-all text-[var(--yak-components-danger-text)]"
          >
            {error}
          </span>
        )}
      </footer>
    </div>
  );
}
