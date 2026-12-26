import type { ReactNode } from "react";
import { Field, FieldLabel } from "@yak-ops/yak-ui";

export function EditorField({
  label,
  required = false,
  align = "center",
  children,
}: {
  label: ReactNode;
  required?: boolean;
  align?: "center" | "start";
  children: ReactNode;
}) {
  return (
    <Field
      className={`grid grid-cols-1 !gap-1 @min-[580px]:grid-cols-[132px_minmax(0,1fr)] @min-[580px]:!gap-3 @min-[1100px]:grid-cols-[148px_minmax(0,1fr)] ${
        align === "start" ? "items-start" : "items-center"
      }`}
    >
      <FieldLabel
        required={required}
        className={
          align === "start" ? "text-xs font-normal @min-[580px]:pt-1.5" : "text-xs font-normal"
        }
      >
        {label}
      </FieldLabel>
      <div className="min-w-0">{children}</div>
    </Field>
  );
}
