import type { AnchorHTMLAttributes } from "react";
import { useHref, type To } from "react-router-dom";

type ProductMenuLinkProps = Omit<
  AnchorHTMLAttributes<HTMLAnchorElement>,
  "href" | "target" | "rel"
> & {
  to: To;
};

/**
 * Product navigation intentionally uses a native anchor so the browser,
 * rather than the SPA router, owns opening the destination in a new tab.
 * useHref preserves the router basename in standalone deployments.
 */
export default function ProductMenuLink({ to, ...anchorProps }: ProductMenuLinkProps) {
  const href = useHref(to);

  return (
    <a
      {...anchorProps}
      href={href}
      target="_blank"
      rel="noopener noreferrer"
    />
  );
}
