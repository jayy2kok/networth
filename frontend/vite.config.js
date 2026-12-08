import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  // Emit hashed bundles into dist/static instead of dist/assets so the
  // /assets SPA route never collides with a physical directory in nginx
  // (try_files would 301 to the directory and return 403).
  build: {
    assetsDir: 'static',
  },
  server: {
    port: 5050,
    // Proxy /api/* to backend during local `npm run dev`
    proxy: {
      '/api': {
        target: 'http://localhost:6060',
        changeOrigin: true,
      },
      // Proxy OAuth endpoints so Google sign-in works in local Vite dev
      '/oauth2': {
        target: 'http://localhost:6060',
        changeOrigin: true,
      },
      '/login/oauth2': {
        target: 'http://localhost:6060',
        changeOrigin: true,
      },
    },
  },
})
