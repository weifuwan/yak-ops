import { fileURLToPath, URL } from "node:url";

import tailwindcss from "@tailwindcss/vite";
import { defineConfig } from "vite";

import { createDataAgentProxy } from "./agent-proxy";

const webRoot = fileURLToPath(new URL(".", import.meta.url));
const backendUrl = process.env.YAK_BACKEND_URL || "http://127.0.0.1:8080";
const yakOpsBackendUrl = process.env.YAK_OPS_BACKEND_URL || "http://127.0.0.1:12345";
const dataAgentBackendUrl = process.env.YAK_AGENT_URL || "http://127.0.0.1:8090";
const dataAgentProxy = createDataAgentProxy(dataAgentBackendUrl);
const workspaceRoot = fileURLToPath(new URL("../..", import.meta.url));
const assetVersion = process.env.YAK_OPS_ASSET_VERSION?.trim();
if (assetVersion && !/^[A-Za-z0-9._-]+$/.test(assetVersion)) {
  throw new Error("YAK_OPS_ASSET_VERSION must contain only letters, numbers, dots, underscores, or hyphens.");
}

export default defineConfig(({ command }) => ({
  // The standalone UI is mounted at the servlet context root (/yak-ops), not /ui.
  // Keep Vite dev server at / while generating production assets for the standalone context path.
  base: command === "build" ? "/yak-ops/" : "/",
  root: webRoot,
  publicDir: fileURLToPath(new URL("./public", import.meta.url)),
  plugins: [tailwindcss()],
  resolve: {
    dedupe: ["react", "react-dom"],
    alias: {
      "@": webRoot,
      "@yak-ops/yak-ui": fileURLToPath(
        new URL("../../packages/yak-ui/src/index.ts", import.meta.url),
      ),
    },
  },
  optimizeDeps: {
    // Pre-bundle both JSX entry points with the shared React runtime on cold starts.
    include: ["react", "react-dom/client", "react/jsx-runtime", "react/jsx-dev-runtime"],
  },
  server: {
    fs: {
      allow: [workspaceRoot],
    },
    proxy: {
      "/api": backendUrl,
      "/yak-ops/agent-api": dataAgentProxy,
      "/yak-ops": {
        target: yakOpsBackendUrl,
        changeOrigin: true,
      },
    },
  },
  preview: {
    proxy: {
      "/yak-ops/agent-api": dataAgentProxy,
      "/yak-ops": {
        target: yakOpsBackendUrl,
        changeOrigin: true,
      },
      "/api": backendUrl,
    },
  },
  build: {
    outDir: fileURLToPath(new URL("../../dist", import.meta.url)),
    assetsDir: assetVersion ? `assets/${assetVersion}` : "assets",
    emptyOutDir: true,
  },
}));
