import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 引擎以 TypeScript 源码形式被直接打包：luopan-core 没有构建产物，
// 也没有运行时依赖（dependencies 为空），所以这里用别名指向它的统一入口。
// 用 URL 而不是 node:path，避免给配置文件引入 Node 类型依赖。
const engine = new URL('../luopan-core/src/index.ts', import.meta.url).pathname;
const repoRoot = new URL('..', import.meta.url).pathname;

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: { '@luopan/core': engine },
  },
  server: {
    // 引擎源码在上一级目录，需显式允许读取
    fs: { allow: [repoRoot] },
  },
  build: {
    target: 'es2022',
    sourcemap: false,
  },
});
