# Frontend Tooling

The frontend uses Node.js 22.13+, npm workspaces and Vite. From `yak-ops-ui`:

```bash
npm ci
npm run dev
npm run format
npm run format:check
npm run build
```

`npm run format` applies Oxfmt formatting; `npm run format:check` verifies it, and `npm run check` is an alias for `npm run format:check`.

Frontend CI runs the production build and TypeScript checks. Formatting runs locally.
