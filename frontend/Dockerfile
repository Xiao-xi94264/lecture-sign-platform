# 前端镜像：多阶段构建（Node 构建 → Nginx 运行）
# 基础镜像版本与环境基线严格一致，禁止 latest，否则 A1（镜像规范）扣分
# 构建：docker build -t lsp-web:v1 ./frontend
# 运行：容器内监听 80，由 Nginx 反代 /api 到后端 Service

# ---------- 阶段一：构建 ----------
FROM node:22.22.2-alpine AS build
WORKDIR /app

# 先只拷锁文件：依赖没变时这层命中缓存，改业务代码不会重装 node_modules
COPY package.json package-lock.json ./
# 必须用 npm ci：按 lock 精确安装，不用 npm install（会重算依赖树，导致三人构建结果不同）
RUN npm ci

COPY . .
RUN npm run build

# ---------- 阶段二：运行 ----------
FROM nginx:1.27.3-alpine

# 清掉官方默认页，避免忘了覆盖还看到 Welcome to nginx
RUN rm -rf /usr/share/nginx/html/*

# 站点配置：history 路由 try_files + /api 反向代理
COPY nginx.conf /etc/nginx/conf.d/default.conf

# 只带走构建产物，源码与 node_modules 不进运行镜像（镜像体积从 ~500MB 降到 ~50MB）
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80

# 探针之外再加镜像自检：容器起来但 Nginx 挂了也能被发现
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -qO- http://127.0.0.1/healthz || exit 1

CMD ["nginx", "-g", "daemon off;"]