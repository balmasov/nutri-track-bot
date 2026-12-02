import { defineConfig } from "vite";

// The build output is committed: src/main/resources/static/app is served by Spring Boot under /app/
// (so `mvn verify` and the Docker build need no Node). Rebuild with `npm ci && npm run build` after changes;
// CI fails when the committed build differs from the sources.
export default defineConfig({
  base: "/app/",
  build: {
    outDir: "../src/main/resources/static/app",
    emptyOutDir: true,
    assetsDir: "assets",
    target: "es2020",
    // zxing-wasm loads only on the scanner tab (dynamic import); keep the wasm a separate hashed file.
    assetsInlineLimit: 0,
    chunkSizeWarningLimit: 1200,
  },
  server: {
    // `npm run dev` next to a locally running app (SERVER_PORT=8080).
    proxy: { "/api": "http://localhost:8080" },
  },
});
