import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 운영(Nginx)과 같은 경로 구조: 프론트는 /api 상대 경로만 쓰고, 개발 서버가 백엔드로 넘긴다
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { host: true, proxy: { '/api': 'http://localhost:8080' } },
})
