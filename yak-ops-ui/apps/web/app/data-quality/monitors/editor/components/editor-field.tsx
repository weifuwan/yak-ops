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
      className={`grid grid-cols-[104px_minmax(0,1fr)] !gap-3 ${
        align === "start" ? "items-start" : "items-center"
      }`}
    >
      <FieldLabel required={required} className={align === "start" ? "pt-1.5" : undefined}>
        {label}
      </FieldLabel>
      <div className="min-w-0">{children}</div>
    </Field>
  );
}
