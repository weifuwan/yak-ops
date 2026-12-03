import { Zap } from "lucide-react";

const SHORTCUTS = [
  { label: "显示所有命令", keys: ["Ctrl", "Shift", "P"] },
  { label: "转到文件", keys: ["Ctrl", "P"] },
  { label: "打开“设置”", keys: ["Ctrl", ","] },
  { label: "在文件中查找", keys: ["Ctrl", "Shift", "F"] },
] as const;

/**
 * 使用 Yak Ops 品牌牛牛图标作为工作流欢迎页 Logo。
 */
function WorkflowWelcomeLogo() {
  return (
    <img
      src={`${import.meta.env.BASE_URL}favicon.ico`}
      alt=""
      aria-hidden="true"
      draggable={false}
      className="h-[220px] w-[220px] shrink-0 object-contain brightness-0 opacity-[0.11]"
    />
  );
}

function ShortcutKeys({ keys }: { keys: readonly string[] }) {
  return (
    <span className="inline-flex items-center gap-[3px]">
      {keys.map((key, index) => (
        <span key={key} className="inline-flex items-center gap-[3px]">
          {index > 0 ? (
            <span aria-hidden="true" className="text-[10px] text-[#999]">
              +
            </span>
          ) : null}
          <kbd className="inline-flex h-[17px] min-w-[17px] items-center justify-center rounded-[3px] border border-[#e6e6e6] border-b-[#d3d3d3] bg-[#f4f4f4] px-[4px] text-[10px] font-normal leading-none text-[#666] shadow-[inset_0_-1px_0_rgba(0,0,0,0.08)]">
            {key}
          </kbd>
        </span>
      ))}
    </span>
  );
}

export function WorkflowWelcome() {
  return (
    <div className="flex h-full min-h-0 items-center justify-center overflow-hidden p-8 text-center">
      <div className="mx-auto flex h-[calc(100%_-_30px)] w-full max-w-[290px] flex-col items-center justify-center">
        <WorkflowWelcomeLogo />

        <div className="mt-5 grid grid-cols-[1fr_auto] items-center gap-x-[10px] gap-y-[13px]">
          {SHORTCUTS.map((shortcut) => (
            <div key={shortcut.label} className="contents">
              <span className="whitespace-nowrap text-right text-[12px] leading-[17px] tracking-[0.02em] text-[#858585]">
                {shortcut.label}
              </span>
              <ShortcutKeys keys={shortcut.keys} />
            </div>
          ))}
        </div>

        <div className="mt-7 inline-flex items-center gap-1 whitespace-nowrap text-[12px] text-[#3b73ed]">
          <Zap size={14} strokeWidth={1.8} aria-hidden="true" />
          <span>显示欢迎页面</span>
        </div>
      </div>
    </div>
  );
}
