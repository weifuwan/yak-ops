import type { DataServiceApi } from "@/service/data-service";
import type { TreeSelectOption } from "@yak-ops/yak-ui";

export type ApiEntry = Pick<DataServiceApi, "id" | "name" | "path" | "enabled" | "directory">;
export interface ApiFolder {
  label: string;
  path: string;
  children: ApiFolder[];
  apis: ApiEntry[];
}

export function buildCatalog(apis: ApiEntry[], folders: string[]) {
  const root: ApiFolder = { label: "全部 API", path: "", children: [], apis: [] };
  const paths = new Map([["", root]]);
  function ensure(path: string) {
    let parent = root;
    for (const label of path.split("/").filter(Boolean)) {
      const key = parent.path + "/" + label;
      let item = paths.get(key);
      if (!item) {
        item = { label, path: key, children: [], apis: [] };
        paths.set(key, item);
        parent.children.push(item);
      }
      parent = item;
    }
    return parent;
  }
  folders.forEach(ensure);
  for (const api of apis) ensure(api.directory ?? "").apis.push(api);
  const toOption = (node: ApiFolder): TreeSelectOption => ({
    label: node.path || "根目录",
    value: node.path || "/",
    searchText: node.path,
    children: node.children.map(toOption),
  });
  return {
    root,
    paths,
    options: [{ label: "根目录", value: "/" }, ...root.children.map(toOption)],
  };
}

export function searchCatalog(node: ApiFolder, keyword: string): ApiFolder | null {
  if (!keyword || node.path.toLowerCase().includes(keyword)) return node;
  const apis = node.apis.filter((api) =>
    [api.name, api.path, String(api.id)].some((text) => text.toLowerCase().includes(keyword)),
  );
  const children = node.children
    .map((item) => searchCatalog(item, keyword))
    .filter((item): item is ApiFolder => item !== null);
  return apis.length || children.length ? { ...node, children, apis } : null;
}
