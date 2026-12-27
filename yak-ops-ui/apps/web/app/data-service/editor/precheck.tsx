import { Alert } from "@yak-ops/yak-ui";
export interface PrecheckState {
  valid: boolean;
  message: string;
  dynamic?: boolean;
  parameterNames?: string[];
  previewSql?: string | null;
  existenceChecked?: boolean;
  existenceMessage?: string | null;
  technicalDetail?: string | null;
  connectionOk?: boolean;
  connectionMessage?: string;
}

export function PrecheckResult({ precheck }: { precheck: PrecheckState }) {
  return (
    <Alert>
      <div className="flex flex-col gap-1 text-xs">
        <span className={precheck.valid ? "text-green-700" : "text-red-700"}>
          {precheck.valid ? "预检通过" : "预检失败"}：{precheck.message}
        </span>
        {precheck.existenceMessage &&
        (precheck.valid || precheck.existenceMessage !== precheck.message) ? (
          <span
            className={
              precheck.valid && precheck.existenceChecked
                ? "text-green-700"
                : precheck.valid
                  ? "text-amber-700"
                  : "text-red-700"
            }
          >
            表/列校验：{precheck.existenceMessage}
          </span>
        ) : null}
        {precheck.connectionMessage ? (
          <span>
            数据源连接：
            <span className={precheck.connectionOk ? "text-green-700" : "text-red-700"}>
              {precheck.connectionMessage}
            </span>
          </span>
        ) : null}
        {precheck.previewSql && precheck.dynamic ? (
          <pre className="max-h-40 overflow-auto whitespace-pre-wrap rounded bg-black/[0.04] p-2 font-mono text-[11px]">
            {precheck.previewSql}
          </pre>
        ) : null}
        {precheck.technicalDetail ? (
          <details className="mt-1">
            <summary className="cursor-pointer select-none text-[11px] text-black/45 hover:text-black/70">
              技术详情
            </summary>
            <pre className="mt-1 max-h-48 overflow-auto whitespace-pre-wrap break-all rounded bg-black/[0.04] p-2 font-mono text-[11px] text-black/60">
              {precheck.technicalDetail}
            </pre>
          </details>
        ) : null}
      </div>
    </Alert>
  );
}
